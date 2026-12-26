package cn.gson.oasys.ai.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Invoice recognition (text parsing with pluggable external OCR) and expense
 * control: policy limits, duplicate/sequential/round-amount invoice checks,
 * invoice ledger and monthly spend statistics.
 */
@Service
public class ExpenseControlService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    @Autowired
    private JdbcTemplate jdbc;

    public Map<String, Object> parseInvoiceText(String text) {
        Map<String, Object> result = new LinkedHashMap<>();
        String src = text == null ? "" : text.replace("\r", "\n");
        String invoiceNo = firstGroup(src, "(?:发票号码|票据号码|发票号|号码|Invoice\\s*No\\.?)[：:\\s]*([0-9A-Za-z]{6,24})");
        String invoiceCode = firstGroup(src, "(?:发票代码|票据代码|代码)[：:\\s]*([0-9]{8,14})");
        String amountText = firstGroup(src, "(?:价税合计|合计金额|小写金额|金额合计|合计|金额)[（(]?小写?[)）]?[：:\\s]*[¥￥]?\\s*([0-9]+(?:\\.[0-9]{1,2})?)");
        if (amountText == null) {
            amountText = firstGroup(src, "[¥￥]\\s*([0-9]+(?:\\.[0-9]{1,2})?)");
        }
        String date = firstGroup(src, "(?:开票日期|日期)[：:\\s]*(\\d{4}[-年/.]\\d{1,2}[-月/.]\\d{1,2}日?)");
        if (date != null) {
            date = date.replace("年", "-").replace("月", "-").replace("日", "").replace("/", "-").replace(".", "-");
        }
        String seller = firstGroup(src, "(?:销售方名称|销方名称|销售方|销售单位|收款单位)[：:\\s]*([^\\s\\n]{2,40})");
        String buyer = firstGroup(src, "(?:购买方名称|购方名称|购买方|购买单位|付款单位)[：:\\s]*([^\\s\\n]{2,40})");
        String category = firstGroup(src, "(?:货物或应税劳务名称|项目名称|费用类别|类别|项目)[：:\\s]*([^\\s\\n]{2,30})");
        result.put("success", true);
        result.put("invoiceNo", invoiceNo == null ? "" : invoiceNo);
        result.put("invoiceCode", invoiceCode == null ? "" : invoiceCode);
        result.put("amount", amountText == null ? 0.0 : Double.parseDouble(amountText));
        result.put("invoiceDate", date == null ? LocalDate.now().format(DAY) : date);
        result.put("seller", seller == null ? "" : seller);
        result.put("buyer", buyer == null ? "" : buyer);
        result.put("category", category == null ? "其他" : category);
        result.put("source", "text");
        return result;
    }

    public Map<String, Object> checkProcessExpense(Long userId, Long processId, Double amount) {
        List<String> nos = new ArrayList<>();
        String category = "";
        try {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT invoice_no, category FROM ai_invoice WHERE process_id = ?", processId)) {
                if (row.get("invoice_no") != null) {
                    nos.add(String.valueOf(row.get("invoice_no")));
                }
                if (category.isEmpty() && row.get("category") != null) {
                    category = String.valueOf(row.get("category"));
                }
            }
        } catch (Exception ignored) {
            // no invoices recorded for this process
        }
        return checkExpense(userId, amount, category, nos, processId);
    }

    public Map<String, Object> checkExpense(Long userId, Double amount, String category, List<String> invoiceNos, Long processId) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> violations = new ArrayList<>();
        double amt = amount == null ? 0.0 : amount;
        String cat = category == null ? "" : category.trim();
        List<Map<String, Object>> policies = jdbc.queryForList(
                "SELECT id, name, category, limit_amount, period FROM ai_expense_policy WHERE enabled = 1 ORDER BY id");
        for (Map<String, Object> policy : policies) {
            String policyCat = policy.get("category") == null ? "" : String.valueOf(policy.get("category")).trim();
            double limit = toDouble(policy.get("limit_amount"));
            String period = String.valueOf(policy.get("period"));
            if ("single".equals(period)) {
                if (!policyCat.isEmpty() && !policyCat.equals(cat)) {
                    continue;
                }
                if (amt > limit) {
                    violations.add(violation("高", String.valueOf(policy.get("name")),
                            "报销金额 ¥" + fmtMoney(amt) + " 超过「" + policy.get("name") + "」上限 ¥" + fmtMoney(limit)));
                }
            } else if ("monthly".equals(period)) {
                double spent = deptMonthSpend(userId, null);
                if (spent + amt > limit) {
                    violations.add(violation("高", String.valueOf(policy.get("name")),
                            "本月部门累计报销 ¥" + fmtMoney(spent) + "，加上本笔将达 ¥" + fmtMoney(spent + amt)
                                    + "，超过「" + policy.get("name") + "」¥" + fmtMoney(limit)));
                }
            }
        }
        List<String> nos = new ArrayList<>();
        if (invoiceNos != null) {
            for (String no : invoiceNos) {
                if (no != null && !no.trim().isEmpty()) {
                    nos.add(no.trim());
                }
            }
        }
        for (String no : nos) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id, process_id FROM ai_invoice WHERE invoice_no = ? ORDER BY id DESC LIMIT 1", no);
            if (!rows.isEmpty()) {
                Long existingProcess = toLong(rows.get(0).get("process_id"));
                if (processId == null || !processId.equals(existingProcess)) {
                    violations.add(violation("高", "重复发票", "发票号 " + no + " 已在台账中登记（记录 #" + rows.get(0).get("id") + "），疑似重复报销"));
                }
            }
        }
        if (nos.size() >= 2) {
            List<Long> numeric = new ArrayList<>();
            for (String no : nos) {
                if (no.matches("\\d{6,20}")) {
                    numeric.add(Long.parseLong(no));
                }
            }
            if (numeric.size() >= 2) {
                long min = numeric.stream().mapToLong(Long::longValue).min().orElse(0);
                long max = numeric.stream().mapToLong(Long::longValue).max().orElse(0);
                if (max - min == numeric.size() - 1) {
                    violations.add(violation("中", "连号发票", "提交的 " + numeric.size() + " 张发票号码连续（" + min + " ~ " + max + "），请核实业务真实性"));
                }
            }
        }
        if (amt >= 1000 && amt % 1000 == 0) {
            violations.add(violation("低", "大额整数发票", "报销金额 ¥" + fmtMoney(amt) + " 为整数，建议附费用明细清单"));
        }
        String level = "通过";
        for (Map<String, Object> v : violations) {
            String lv = String.valueOf(v.get("level"));
            if ("高".equals(lv)) {
                level = "高风险";
                break;
            }
            if ("中".equals(lv)) {
                level = "中风险";
            } else if ("低".equals(lv) && "通过".equals(level)) {
                level = "低风险";
            }
        }
        result.put("success", true);
        result.put("level", level);
        result.put("passed", violations.isEmpty());
        result.put("violations", violations);
        return result;
    }

    public Map<String, Object> recordInvoices(Long userId, Long processId, List<Map<String, Object>> invoices, String source) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Long> ids = new ArrayList<>();
        int saved = 0;
        if (invoices != null) {
            for (Map<String, Object> inv : invoices) {
                String no = str(inv.get("invoiceNo"));
                if (no.isEmpty()) {
                    continue;
                }
                double amount = toDouble(inv.get("amount"));
                String code = str(inv.get("invoiceCode"));
                String date = str(inv.get("invoiceDate"));
                String seller = str(inv.get("seller"));
                String buyer = str(inv.get("buyer"));
                String category = str(inv.get("category"));
                if (category.isEmpty()) {
                    category = "其他";
                }
                String src = source == null || source.isEmpty() ? str(inv.get("source")) : source;
                if (src.isEmpty()) {
                    src = "manual";
                }
                jdbc.update("INSERT INTO ai_invoice (invoice_no, invoice_code, amount, invoice_date, seller, buyer, category, user_id, process_id, source, created_at) "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW())",
                        no, code, amount, date, seller, buyer, category, userId, processId, src);
                Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
                ids.add(id);
                saved++;
            }
        }
        result.put("success", true);
        result.put("saved", saved);
        result.put("ids", ids);
        return result;
    }

    public List<Map<String, Object>> invoices(String keyword) {
        String kw = keyword == null ? "" : keyword.trim();
        String like = "%" + kw + "%";
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT i.id, i.invoice_no, i.invoice_code, i.amount, i.invoice_date, i.seller, i.buyer, i.category, i.user_id, i.process_id, i.source, i.created_at, u.real_name AS user_name "
                        + "FROM ai_invoice i LEFT JOIN aoa_user u ON u.user_id = i.user_id "
                        + "WHERE (? = '' OR i.invoice_no LIKE ? OR i.seller LIKE ? OR i.category LIKE ? OR i.invoice_code LIKE ?) "
                        + "ORDER BY i.id DESC LIMIT 200", kw, like, like, like, like);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("invoiceNo", row.get("invoice_no"));
            item.put("invoiceCode", row.get("invoice_code") == null ? "" : row.get("invoice_code"));
            item.put("amount", toDouble(row.get("amount")));
            item.put("invoiceDate", row.get("invoice_date") == null ? "" : row.get("invoice_date"));
            item.put("seller", row.get("seller") == null ? "" : row.get("seller"));
            item.put("buyer", row.get("buyer") == null ? "" : row.get("buyer"));
            item.put("category", row.get("category") == null ? "其他" : row.get("category"));
            item.put("userId", toLong(row.get("user_id")));
            item.put("userName", row.get("user_name") == null ? "" : row.get("user_name"));
            item.put("processId", toLong(row.get("process_id")));
            item.put("source", row.get("source") == null ? "manual" : row.get("source"));
            item.put("createdAt", fmt(row.get("created_at")));
            list.add(item);
        }
        return list;
    }

    public List<Map<String, Object>> policies() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, name, category, limit_amount, period, enabled, created_at FROM ai_expense_policy ORDER BY id");
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("category", row.get("category") == null ? "" : row.get("category"));
            item.put("limitAmount", toDouble(row.get("limit_amount")));
            item.put("period", row.get("period"));
            item.put("enabled", toInt(row.get("enabled")) == 1);
            item.put("createdAt", fmt(row.get("created_at")));
            list.add(item);
        }
        return list;
    }

    public Map<String, Object> savePolicy(String name, String category, Double limitAmount, String period) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (name == null || name.trim().isEmpty() || limitAmount == null || limitAmount <= 0) {
            result.put("success", false);
            result.put("message", "请填写规则名称与大于 0 的限额");
            return result;
        }
        String p = "monthly".equals(period) ? "monthly" : "single";
        String cat = category == null || category.trim().isEmpty() ? null : category.trim();
        jdbc.update("INSERT INTO ai_expense_policy (name, category, limit_amount, period, enabled, created_at) VALUES (?, ?, ?, ?, 1, NOW())",
                name.trim(), cat, limitAmount, p);
        result.put("success", true);
        result.put("policies", policies());
        return result;
    }

    public Map<String, Object> deletePolicy(Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        jdbc.update("DELETE FROM ai_expense_policy WHERE id = ?", id);
        result.put("success", true);
        result.put("policies", policies());
        return result;
    }

    public Map<String, Object> stats(Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        LocalDate today = LocalDate.now();
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();
        LocalDateTime nextMonth = today.withDayOfMonth(1).plusMonths(1).atStartOfDay();
        double monthSpend = 0.0;
        try {
            Double v = jdbc.queryForObject(
                    "SELECT COALESCE(SUM(all_money), 0) FROM aoa_bursement WHERE burse_time >= ? AND burse_time < ?",
                    Double.class, monthStart, nextMonth);
            monthSpend = v == null ? 0.0 : v;
        } catch (Exception ignored) {
            // no data
        }
        double invoiceMonth = 0.0;
        int invoiceCount = 0;
        try {
            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT COALESCE(SUM(amount), 0) AS total, COUNT(*) AS cnt FROM ai_invoice WHERE created_at >= ? AND created_at < ?",
                    monthStart, nextMonth);
            invoiceMonth = toDouble(row.get("total"));
            invoiceCount = toInt(row.get("cnt"));
        } catch (Exception ignored) {
            // no data
        }
        double budgetLimit = 0.0;
        try {
            Double v = jdbc.queryForObject(
                    "SELECT COALESCE(MAX(limit_amount), 0) FROM ai_expense_policy WHERE enabled = 1 AND period = 'monthly'", Double.class);
            budgetLimit = v == null ? 0.0 : v;
        } catch (Exception ignored) {
            // no policy
        }
        List<Map<String, Object>> byCategory = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT COALESCE(category, '其他') AS name, COALESCE(SUM(amount), 0) AS total, COUNT(*) AS cnt FROM ai_invoice "
                        + "WHERE created_at >= ? AND created_at < ? GROUP BY COALESCE(category, '其他') ORDER BY total DESC",
                monthStart, nextMonth)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", row.get("name"));
            item.put("total", toDouble(row.get("total")));
            item.put("count", toInt(row.get("cnt")));
            byCategory.add(item);
        }
        List<Map<String, Object>> byDept = new ArrayList<>();
        try {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT COALESCE(d.dept_name, '未分配') AS name, COALESCE(SUM(b.all_money), 0) AS total, COUNT(*) AS cnt "
                            + "FROM aoa_bursement b LEFT JOIN aoa_user u ON u.user_id = b.user_name LEFT JOIN aoa_dept d ON d.dept_id = u.dept_id "
                            + "WHERE b.burse_time >= ? AND b.burse_time < ? GROUP BY COALESCE(d.dept_name, '未分配') ORDER BY total DESC",
                    monthStart, nextMonth)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", row.get("name"));
                item.put("total", toDouble(row.get("total")));
                item.put("count", toInt(row.get("cnt")));
                byDept.add(item);
            }
        } catch (Exception ignored) {
            // no data
        }
        int riskCount = 0;
        try {
            Integer v = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ai_invoice WHERE created_at >= ? AND created_at < ? AND amount >= 1000 AND MOD(amount, 1000) = 0",
                    Integer.class, monthStart, nextMonth);
            riskCount = v == null ? 0 : v;
        } catch (Exception ignored) {
            // no data
        }
        int duplicateCount = 0;
        try {
            Integer v = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM (SELECT invoice_no FROM ai_invoice GROUP BY invoice_no HAVING COUNT(*) > 1) t", Integer.class);
            duplicateCount = v == null ? 0 : v;
        } catch (Exception ignored) {
            // no data
        }
        result.put("success", true);
        result.put("month", today.format(DateTimeFormatter.ofPattern("yyyy-MM")));
        result.put("monthSpend", monthSpend);
        result.put("invoiceMonth", invoiceMonth);
        result.put("invoiceCount", invoiceCount);
        result.put("budgetLimit", budgetLimit);
        result.put("budgetUsage", budgetLimit > 0 ? Math.round(monthSpend / budgetLimit * 1000.0) / 10.0 : 0.0);
        result.put("riskCount", riskCount);
        result.put("duplicateCount", duplicateCount);
        result.put("byCategory", byCategory);
        result.put("byDept", byDept);
        List<Map<String, Object>> recent = invoices("");
        result.put("recentInvoices", recent.subList(0, Math.min(8, recent.size())));
        return result;
    }

    private double deptMonthSpend(Long userId, Long deptId) {
        Long dept = deptId;
        if (dept == null && userId != null) {
            try {
                dept = jdbc.queryForObject("SELECT dept_id FROM aoa_user WHERE user_id = ?", Long.class, userId);
            } catch (Exception ignored) {
                dept = null;
            }
        }
        LocalDate today = LocalDate.now();
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();
        LocalDateTime nextMonth = today.withDayOfMonth(1).plusMonths(1).atStartOfDay();
        try {
            Double v;
            if (dept == null) {
                v = jdbc.queryForObject(
                        "SELECT COALESCE(SUM(b.all_money), 0) FROM aoa_bursement b LEFT JOIN aoa_process p ON p.process_id = b.pro_id "
                                + "WHERE b.burse_time >= ? AND b.burse_time < ? AND (p.status_id IS NULL OR p.status_id NOT IN (26, 30, 32))",
                        Double.class, monthStart, nextMonth);
            } else {
                v = jdbc.queryForObject(
                        "SELECT COALESCE(SUM(b.all_money), 0) FROM aoa_bursement b LEFT JOIN aoa_process p ON p.process_id = b.pro_id "
                                + "LEFT JOIN aoa_user u ON u.user_id = b.user_name "
                                + "WHERE u.dept_id = ? AND b.burse_time >= ? AND b.burse_time < ? AND (p.status_id IS NULL OR p.status_id NOT IN (26, 30, 32))",
                        Double.class, dept, monthStart, nextMonth);
            }
            return v == null ? 0.0 : v;
        } catch (Exception e) {
            return 0.0;
        }
    }

    private static Map<String, Object> violation(String level, String rule, String message) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("level", level);
        v.put("rule", rule);
        v.put("message", message);
        return v;
    }

    private static String firstGroup(String text, String regex) {
        try {
            Matcher m = Pattern.compile(regex).matcher(text);
            if (m.find()) {
                String g = m.group(1);
                return g == null ? null : g.trim();
            }
        } catch (Exception ignored) {
            // bad pattern
        }
        return null;
    }

    private static String fmtMoney(double value) {
        if (value == Math.floor(value)) {
            return String.format("%.0f", value);
        }
        return String.format("%.2f", value);
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String fmt(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) value).toLocalDateTime().format(DT);
        }
        if (value instanceof java.time.LocalDateTime) {
            return ((java.time.LocalDateTime) value).format(DT);
        }
        if (value instanceof java.util.Date) {
            return new java.sql.Timestamp(((java.util.Date) value).getTime()).toLocalDateTime().format(DT);
        }
        return String.valueOf(value);
    }

    private static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }

    private static int toInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception e) {
            return 0;
        }
    }

    private static double toDouble(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (Exception e) {
            return 0.0;
        }
    }
}
