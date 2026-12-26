package cn.gson.oasys.ai.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.tool.AiToolRegistry;
import cn.gson.oasys.ai.tool.OaToolSupport;
import cn.gson.oasys.ai.tool.ToolContext;
import cn.gson.oasys.ai.tool.ToolResult;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.User;

/**
 * Evaluates configurable auto-approval rules against pending processes and
 * approves matching ones through the regular approve_process tool so all side
 * effects (attendance, advice fields, closing other pending tasks) stay consistent.
 */
@Service
public class ApprovalRuleService {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserDao userDao;

    @Autowired
    @Lazy
    private AiToolRegistry toolRegistry;

    public Map<String, Object> evaluate(Long processId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("matched", false);
        List<Map<String, Object>> processes = jdbc.queryForList(
                "SELECT process_id, process_name, type_name, status_id, procsee_days, process_user_id "
                        + "FROM aoa_process_list WHERE process_id = ?", processId);
        if (processes.isEmpty()) {
            return result;
        }
        Map<String, Object> process = processes.get(0);
        Long statusId = toLong(process.get("status_id"));
        if (statusId == null || (statusId != 23L && statusId != 24L)) {
            return result;
        }
        Double amount = null;
        try {
            amount = jdbc.queryForObject("SELECT all_money FROM aoa_bursement WHERE pro_id = ? LIMIT 1", Double.class, processId);
        } catch (Exception ignored) {
            amount = null;
        }
        List<Map<String, Object>> rules = jdbc.queryForList(
                "SELECT id, name, type_name, condition_field, operator, condition_value, advice "
                        + "FROM ai_approval_rule WHERE enabled = 1 ORDER BY id ASC");
        for (Map<String, Object> rule : rules) {
            if (!matches(rule, process, amount)) {
                continue;
            }
            List<Map<String, Object>> reviewers = jdbc.queryForList(
                    "SELECT r.user_id FROM aoa_reviewed r WHERE r.pro_id = ? AND r.status_id = 23 ORDER BY r.reviewed_id ASC LIMIT 1",
                    processId);
            if (reviewers.isEmpty()) {
                continue;
            }
            Long reviewerId = toLong(reviewers.get(0).get("user_id"));
            User reviewer = reviewerId == null ? null : userDao.findById(reviewerId).orElse(null);
            if (reviewer == null) {
                continue;
            }
            String advice = rule.get("advice") == null || String.valueOf(rule.get("advice")).trim().isEmpty()
                    ? "符合自动审批规则「" + rule.get("name") + "」，系统自动批准"
                    : String.valueOf(rule.get("advice")).trim();
            JSONObject args = new JSONObject();
            args.put("process_id", processId);
            args.put("decision", "批准");
            args.put("advice", advice);
            ToolContext context = new ToolContext(reviewerId, null, reviewer.getRealName());
            ToolResult tr = toolRegistry.invoke("approve_process", context, args);
            result.put("matched", true);
            result.put("rule", rule.get("name"));
            result.put("success", tr.isSuccess());
            result.put("summary", tr.getSummary());
            result.put("error", tr.getError());
            return result;
        }
        return result;
    }

    public Map<String, Object> runAll() {
        List<Long> ids = jdbc.queryForList(
                "SELECT process_id FROM aoa_process_list WHERE status_id IN (23, 24) ORDER BY process_id ASC", Long.class);
        int approved = 0;
        List<Map<String, Object>> details = new ArrayList<>();
        for (Long id : ids) {
            Map<String, Object> outcome = evaluate(id);
            if (Boolean.TRUE.equals(outcome.get("matched"))) {
                details.add(OaToolSupport.map(
                        "processId", id,
                        "rule", outcome.get("rule"),
                        "success", outcome.get("success"),
                        "summary", outcome.get("summary"),
                        "error", outcome.get("error")));
                if (Boolean.TRUE.equals(outcome.get("success"))) {
                    approved++;
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("checked", ids.size());
        result.put("approved", approved);
        result.put("details", details);
        result.put("message", "已检查 " + ids.size() + " 条待处理申请，自动批准 " + approved + " 条");
        return result;
    }

    private boolean matches(Map<String, Object> rule, Map<String, Object> process, Double amount) {
        String typeFilter = rule.get("type_name") == null ? "" : String.valueOf(rule.get("type_name")).trim();
        String type = process.get("type_name") == null ? "" : String.valueOf(process.get("type_name")).trim();
        if (!typeFilter.isEmpty() && !typeFilter.equals(type)) {
            return false;
        }
        String field = String.valueOf(rule.get("condition_field"));
        String op = String.valueOf(rule.get("operator"));
        String expected = String.valueOf(rule.get("condition_value")).trim();
        String actual;
        switch (field) {
            case "amount":
                actual = amount == null ? null : String.valueOf(amount);
                break;
            case "days":
                actual = process.get("procsee_days") == null ? null : String.valueOf(process.get("procsee_days"));
                break;
            case "title":
                actual = process.get("process_name") == null ? "" : String.valueOf(process.get("process_name"));
                break;
            case "type":
                actual = type;
                break;
            default:
                return false;
        }
        if (actual == null) {
            return false;
        }
        if ("contains".equals(op)) {
            return actual.contains(expected);
        }
        if ("=".equals(op)) {
            try {
                return Double.parseDouble(actual) == Double.parseDouble(expected);
            } catch (Exception e) {
                return actual.equals(expected);
            }
        }
        try {
            double a = Double.parseDouble(actual);
            double b = Double.parseDouble(expected);
            switch (op) {
                case "<=":
                    return a <= b;
                case "<":
                    return a < b;
                case ">=":
                    return a >= b;
                case ">":
                    return a > b;
                default:
                    return false;
            }
        } catch (Exception e) {
            return false;
        }
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
