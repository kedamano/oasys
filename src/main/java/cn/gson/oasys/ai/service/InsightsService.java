package cn.gson.oasys.ai.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSON;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;
import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * Natural-language data insights over OA data: deterministic SQL aggregations
 * with an optional LLM narrative layer.
 */
@Service
public class InsightsService {

    private static final Logger logger = LoggerFactory.getLogger(InsightsService.class);

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private PromptService promptService;

    public Map<String, Object> overview(Long userId) {
        Map<String, Object> kpis = new LinkedHashMap<>();
        kpis.put("totalProcesses", queryInt("SELECT COUNT(*) FROM aoa_process_list"));
        kpis.put("pendingProcesses", queryInt("SELECT COUNT(*) FROM aoa_process_list WHERE status_id = 23"));
        kpis.put("approvedProcesses", queryInt("SELECT COUNT(*) FROM aoa_process_list WHERE status_id = 25"));
        kpis.put("rejectedProcesses", queryInt("SELECT COUNT(*) FROM aoa_process_list WHERE status_id = 26"));
        kpis.put("totalExpense", queryDouble("SELECT COALESCE(SUM(all_money), 0) FROM aoa_bursement"));
        kpis.put("totalTasks", queryInt("SELECT COUNT(*) FROM aoa_task_list"));
        kpis.put("completedTasks", queryInt("SELECT COUNT(*) FROM aoa_task_list WHERE status_id = 7"));
        kpis.put("overdueTasks", queryInt(
                "SELECT COUNT(*) FROM aoa_task_list WHERE status_id NOT IN (7, 19) AND end_time IS NOT NULL AND end_time < NOW()"));
        kpis.put("attendanceRecords", queryInt("SELECT COUNT(*) FROM aoa_attends_list"));
        kpis.put("unreadNotices", queryInt("SELECT COUNT(*) FROM aoa_notice_user_relation WHERE is_read = 0"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("kpis", kpis);
        result.put("charts", OaToolSupport.map(
                "processByType", chart("流程类型分布", "条", rows(
                        "SELECT type_name AS label, COUNT(*) AS value FROM aoa_process_list GROUP BY type_name ORDER BY value DESC")),
                "processByStatus", chart("流程状态分布", "条", rows(
                        "SELECT s.status_name AS label, COUNT(*) AS value FROM aoa_process_list p "
                                + "JOIN aoa_status_list s ON p.status_id = s.status_id GROUP BY s.status_name ORDER BY value DESC")),
                "expenseByDept", chart("各部门报销金额", "元", rows(
                        "SELECT d.dept_name AS label, ROUND(SUM(b.all_money), 2) AS value FROM aoa_bursement b "
                                + "JOIN aoa_process_list p ON b.pro_id = p.process_id "
                                + "JOIN aoa_user u ON p.process_user_id = u.user_id "
                                + "JOIN aoa_dept d ON u.dept_id = d.dept_id GROUP BY d.dept_name ORDER BY value DESC")),
                "expenseByMonth", chart("每月报销金额", "元", rows(
                        "SELECT DATE_FORMAT(burse_time, '%Y-%m') AS label, ROUND(SUM(all_money), 2) AS value "
                                + "FROM aoa_bursement WHERE burse_time IS NOT NULL GROUP BY label ORDER BY label")),
                "taskByStatus", chart("任务状态分布", "条", rows(
                        "SELECT s.status_name AS label, COUNT(*) AS value FROM aoa_task_list t "
                                + "JOIN aoa_status_list s ON t.status_id = s.status_id GROUP BY s.status_name ORDER BY value DESC")),
                "attendanceByStatus", chart("考勤状态分布", "次", rows(
                        "SELECT s.status_name AS label, COUNT(*) AS value FROM aoa_attends_list a "
                                + "JOIN aoa_status_list s ON a.status_id = s.status_id GROUP BY s.status_name ORDER BY value DESC")),
                "usersByDept", chart("各部门人数", "人", rows(
                        "SELECT d.dept_name AS label, COUNT(*) AS value FROM aoa_user u "
                                + "JOIN aoa_dept d ON u.dept_id = d.dept_id GROUP BY d.dept_name ORDER BY value DESC"))));
        result.put("recentProcesses", rawRows(
                "SELECT p.process_id AS processId, p.process_name AS title, p.type_name AS type, "
                        + "s.status_name AS status, u.real_name AS applicant, "
                        + "DATE_FORMAT(p.apply_time, '%Y-%m-%d %H:%i') AS applyTime "
                        + "FROM aoa_process_list p LEFT JOIN aoa_status_list s ON p.status_id = s.status_id "
                        + "LEFT JOIN aoa_user u ON p.process_user_id = u.user_id "
                        + "ORDER BY p.apply_time DESC LIMIT 6"));
        return result;
    }

    public Map<String, Object> ask(Long userId, String question) {
        String q = question == null ? "" : question.trim();
        String intent = detectIntent(q);
        Map<String, Object> overview = overview(userId);
        Map<String, Object> charts = castMap(overview.get("charts"));
        Map<String, Object> kpis = castMap(overview.get("kpis"));

        String title;
        Map<String, Object> chart;
        switch (intent) {
            case "expense":
                if (q.contains("趋势") || q.contains("每月") || q.contains("按月")) {
                    title = "每月报销金额";
                    chart = castMap(charts.get("expenseByMonth"));
                } else {
                    title = "各部门报销金额";
                    chart = castMap(charts.get("expenseByDept"));
                }
                break;
            case "process":
                if (q.contains("类型") || q.contains("种类")) {
                    title = "流程类型分布";
                    chart = castMap(charts.get("processByType"));
                } else {
                    title = "流程状态分布";
                    chart = castMap(charts.get("processByStatus"));
                }
                break;
            case "task":
                title = "任务状态分布";
                chart = castMap(charts.get("taskByStatus"));
                break;
            case "attendance":
                title = "考勤状态分布";
                chart = castMap(charts.get("attendanceByStatus"));
                break;
            case "dept":
                title = "各部门人数";
                chart = castMap(charts.get("usersByDept"));
                break;
            default:
                title = "流程类型分布";
                chart = castMap(charts.get("processByType"));
                break;
        }

        String ruleSummary = ruleSummary(intent, title, chart, kpis);
        String summary = ruleSummary;
        String generatedBy = "rule";
        PromptService.Choice promptChoice = null;
        if (llmClient.isConfigured()) {
            try {
                List<Map<String, Object>> messages = new ArrayList<>();
                String defaultPrompt = "你是 OASYS 的数据分析助手。请根据提供的统计数据，用简体中文回答用户的问题。"
                        + "要求：1) 先给出一句话结论；2) 用 2-4 个要点列出关键数字；3) 只能使用数据中出现的数字，不要编造；"
                        + "4) 不要输出 JSON 或表格代码，使用简洁的 Markdown。";
                promptChoice = promptService == null ? null : promptService.choose("insights", defaultPrompt);
                messages.add(message("system", promptChoice == null ? defaultPrompt : promptChoice.getContent()));
                messages.add(message("user", "用户问题：" + q + "\n统计数据：" + JSON.toJSONString(OaToolSupport.map(
                        "kpis", kpis, "chartTitle", title, "chart", chart))));
                LlmResponse response = llmClient.chat(messages, null, null);
                if (response.getContent() != null && !response.getContent().trim().isEmpty()) {
                    summary = response.getContent().trim();
                    generatedBy = "ai";
                }
            } catch (Exception e) {
                logger.warn("AI insight summary failed, falling back to rule summary: {}", e.getMessage());
            }
        }
        if (promptChoice != null && promptService != null) {
            promptService.record("insights", promptChoice.getVersion(), userId, "ai".equals(generatedBy));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("question", q);
        result.put("intent", intent);
        result.put("title", title);
        result.put("summary", summary);
        result.put("generatedBy", generatedBy);
        result.put("chart", chart);
        result.put("kpis", kpis);
        return result;
    }

    private String detectIntent(String q) {
        if (q.contains("报销") || q.contains("费用") || q.contains("金额") || q.contains("花费") || q.contains("支出")) {
            return "expense";
        }
        if (q.contains("任务") || q.contains("待办") || q.contains("完成率")) {
            return "task";
        }
        if (q.contains("考勤") || q.contains("打卡") || q.contains("迟到") || q.contains("早退") || q.contains("旷工")) {
            return "attendance";
        }
        if (q.contains("部门") || q.contains("人数") || q.contains("人员") || q.contains("同事")) {
            return "dept";
        }
        if (q.contains("审批") || q.contains("流程") || q.contains("申请")) {
            return "process";
        }
        return "overview";
    }

    private String ruleSummary(String intent, String title, Map<String, Object> chart, Map<String, Object> kpis) {
        List<Map<String, Object>> items = castList(chart.get("items"));
        StringBuilder sb = new StringBuilder();
        if (items.isEmpty()) {
            sb.append("目前还没有足够的数据来生成分析。");
            return sb.toString();
        }
        Map<String, Object> top = items.get(0);
        sb.append("**").append(title).append("** 中，").append(top.get("label")).append(" 最高，为 ")
                .append(formatValue(top.get("value"))).append(" ").append(chart.get("unit")).append("。");
        if (items.size() > 1) {
            Map<String, Object> second = items.get(1);
            sb.append("其次是 ").append(second.get("label")).append("（").append(formatValue(second.get("value")))
                    .append(" ").append(chart.get("unit")).append("）。");
        }
        sb.append("\n\n");
        switch (intent) {
            case "expense":
                sb.append("- 累计报销金额：¥").append(formatValue(kpis.get("totalExpense"))).append("\n");
                sb.append("- 待处理流程：").append(kpis.get("pendingProcesses")).append(" 条，已批准 ")
                        .append(kpis.get("approvedProcesses")).append(" 条\n");
                break;
            case "process":
                sb.append("- 流程总数：").append(kpis.get("totalProcesses")).append(" 条\n");
                sb.append("- 待处理：").append(kpis.get("pendingProcesses")).append(" 条，已批准 ")
                        .append(kpis.get("approvedProcesses")).append(" 条，未通过 ").append(kpis.get("rejectedProcesses"))
                        .append(" 条\n");
                break;
            case "task":
                sb.append("- 任务总数：").append(kpis.get("totalTasks")).append(" 条，已完成 ")
                        .append(kpis.get("completedTasks")).append(" 条，逾期 ").append(kpis.get("overdueTasks"))
                        .append(" 条\n");
                break;
            case "attendance":
                sb.append("- 考勤记录总数：").append(kpis.get("attendanceRecords")).append(" 条\n");
                break;
            case "dept":
                sb.append("- 统计范围：全公司各部门\n");
                break;
            default:
                sb.append("- 流程总数：").append(kpis.get("totalProcesses")).append(" 条，待处理 ")
                        .append(kpis.get("pendingProcesses")).append(" 条\n");
                sb.append("- 累计报销金额：¥").append(formatValue(kpis.get("totalExpense"))).append("\n");
                break;
        }
        return sb.toString().trim();
    }

    private Map<String, Object> chart(String title, String unit, List<Map<String, Object>> items) {
        return OaToolSupport.map("title", title, "unit", unit, "items", items);
    }

    private List<Map<String, Object>> rows(String sql) {
        List<Map<String, Object>> result = new ArrayList<>();
        try {
            for (Map<String, Object> row : jdbcTemplate.queryForList(sql)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("label", row.get("label") == null ? "未知" : String.valueOf(row.get("label")));
                Object value = row.get("value");
                item.put("value", value instanceof Number ? ((Number) value).doubleValue() : 0);
                result.add(item);
            }
        } catch (Exception e) {
            logger.warn("Insights query failed: {} ({})", sql, e.getMessage());
        }
        return result;
    }

    private List<Map<String, Object>> rawRows(String sql) {
        try {
            return jdbcTemplate.queryForList(sql);
        } catch (Exception e) {
            logger.warn("Insights query failed: {} ({})", sql, e.getMessage());
            return new ArrayList<>();
        }
    }

    private int queryInt(String sql) {
        try {
            Number value = jdbcTemplate.queryForObject(sql, Number.class);
            return value == null ? 0 : value.intValue();
        } catch (Exception e) {
            logger.warn("Insights count query failed: {} ({})", sql, e.getMessage());
            return 0;
        }
    }

    private double queryDouble(String sql) {
        try {
            Number value = jdbcTemplate.queryForObject(sql, Number.class);
            return value == null ? 0 : value.doubleValue();
        } catch (Exception e) {
            logger.warn("Insights sum query failed: {} ({})", sql, e.getMessage());
            return 0;
        }
    }

    private String formatValue(Object value) {
        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            if (d == Math.rint(d)) {
                return String.valueOf((long) d);
            }
            return String.format("%.2f", d);
        }
        return String.valueOf(value);
    }

    private Map<String, Object> message(String role, String content) {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("role", role);
        msg.put("content", content);
        return msg;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> castList(Object value) {
        return value instanceof List ? (List<Map<String, Object>>) value : new ArrayList<>();
    }
}
