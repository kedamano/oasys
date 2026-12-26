package cn.gson.oasys.ai.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;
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

    private static final Logger logger = LoggerFactory.getLogger(ApprovalRuleService.class);

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired(required = false)
    private LlmClient llmClient;

    @Autowired(required = false)
    private PromptService promptService;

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

    public Map<String, Object> suggestRule(String text) {
        Map<String, Object> result = new LinkedHashMap<>();
        String input = text == null ? "" : text.trim();
        if (input.isEmpty()) {
            result.put("success", false);
            result.put("message", "请描述规则内容，例如：500 元以下的费用报销自动批准");
            return result;
        }
        Map<String, Object> rule = null;
        String generatedBy = "rule";
        PromptService.Choice promptChoice = null;
        if (llmClient != null && llmClient.isConfigured()) {
            try {
                String defaultPrompt = "你是 OASYS 的流程规则助手。请把用户的一句话需求转换为自动审批规则，严格输出 JSON（不要 markdown 代码块），字段："
                        + "name（规则名称，20 字以内）、typeName（流程类型，可选：费用报销/请假申请/出差申请/加班申请/转正申请/离职申请，留空表示全部）、"
                        + "conditionField（只能是 amount/days/title/type）、operator（只能是 <=、<、>=、>、=、contains）、"
                        + "conditionValue（条件值，数字或文本）、advice（自动审批意见，30 字以内）。"
                        + "说明：当前系统只支持命中规则后自动批准，不支持加签或转办。";
                promptChoice = promptService == null ? null : promptService.choose("rule_gen", defaultPrompt);
                List<Map<String, Object>> messages = new ArrayList<>();
                Map<String, Object> system = new LinkedHashMap<>();
                system.put("role", "system");
                system.put("content", promptChoice == null ? defaultPrompt : promptChoice.getContent());
                messages.add(system);
                Map<String, Object> user = new LinkedHashMap<>();
                user.put("role", "user");
                user.put("content", input);
                messages.add(user);
                LlmResponse response = llmClient.chat(messages, null, null);
                JSONObject parsed = parseJsonObject(response.getContent());
                if (parsed != null) {
                    rule = normalizeRule(parsed.getString("name"), parsed.getString("typeName"),
                            parsed.getString("conditionField"), parsed.getString("operator"),
                            parsed.getString("conditionValue"), parsed.getString("advice"), input);
                    if (rule != null) {
                        generatedBy = "ai";
                    }
                }
            } catch (Exception e) {
                logger.warn("Rule suggestion LLM call failed, falling back to rules: {}", e.getMessage());
            }
        }
        if (promptChoice != null && promptService != null) {
            promptService.record("rule_gen", promptChoice.getVersion(), null, rule != null);
        }
        if (rule == null) {
            rule = ruleBasedRule(input);
        }
        result.put("success", rule != null);
        result.put("rule", rule);
        result.put("generatedBy", generatedBy);
        if (rule == null) {
            result.put("message", "无法从描述中识别条件，请补充金额、天数或标题等条件");
        }
        return result;
    }

    private Map<String, Object> ruleBasedRule(String input) {
        String typeName = "";
        if (input.contains("报销") || input.contains("费用")) {
            typeName = "费用报销";
        } else if (input.contains("请假") || input.contains("休假")) {
            typeName = "请假申请";
        } else if (input.contains("出差")) {
            typeName = "出差申请";
        } else if (input.contains("加班")) {
            typeName = "加班申请";
        } else if (input.contains("转正")) {
            typeName = "转正申请";
        } else if (input.contains("离职")) {
            typeName = "离职申请";
        }
        String field = null;
        String operator = null;
        String value = null;
        java.util.regex.Matcher num = java.util.regex.Pattern.compile("(\\d+(?:\\.\\d+)?)").matcher(input);
        String number = num.find() ? num.group(1) : null;
        if (number != null) {
            if (input.contains("天")) {
                field = "days";
            } else if (input.contains("标题") || input.contains("主题") || input.contains("包含")) {
                field = "title";
            } else {
                field = "amount";
            }
            value = number.endsWith(".0") ? number.substring(0, number.length() - 2) : number;
            if (input.contains("以下") || input.contains("以内") || input.contains("不超过") || input.contains("不高于")
                    || input.contains("小于等于") || input.contains("<=") || input.contains("最多")) {
                operator = "<=";
            } else if (input.contains("以上") || input.contains("超过") || input.contains("大于") || input.contains("高于")
                    || input.contains(">=")) {
                operator = ">=";
            } else if (input.contains("低于") || input.contains("小于") || input.contains("<")) {
                operator = "<";
            } else if (input.contains("大于") || input.contains(">")) {
                operator = ">";
            } else if (input.contains("等于") || input.contains("=")) {
                operator = "=";
            } else {
                operator = "<=";
            }
        } else if (input.contains("包含")) {
            field = "title";
            operator = "contains";
            String tail = input.substring(input.indexOf("包含") + 2).trim();
            tail = tail.replaceAll("^[「『\"']|[」』\"']$", "");
            if (!tail.isEmpty()) {
                value = tail.length() > 20 ? tail.substring(0, 20) : tail;
            }
        }
        if (field == null || operator == null || value == null || value.isEmpty()) {
            return null;
        }
        String name = input.length() > 40 ? input.substring(0, 40) : input;
        String advice = "符合自动审批规则「" + name + "」，系统自动批准";
        return normalizeRule(name, typeName, field, operator, value, advice, input);
    }

    private Map<String, Object> normalizeRule(String name, String typeName, String field, String operator,
            String value, String advice, String fallbackName) {
        String f = field == null ? "" : field.trim();
        if (!"amount".equals(f) && !"days".equals(f) && !"title".equals(f) && !"type".equals(f)) {
            return null;
        }
        String op = operator == null ? "" : operator.trim();
        if (!"<=".equals(op) && !"<".equals(op) && !">=".equals(op) && !">".equals(op) && !"=".equals(op) && !"contains".equals(op)) {
            return null;
        }
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) {
            return null;
        }
        String n = name == null || name.trim().isEmpty() ? (fallbackName.length() > 40 ? fallbackName.substring(0, 40) : fallbackName) : name.trim();
        if (n.length() > 60) {
            n = n.substring(0, 60);
        }
        String t = typeName == null ? "" : typeName.trim();
        String a = advice == null || advice.trim().isEmpty() ? "符合自动审批规则「" + n + "」，系统自动批准" : advice.trim();
        if (a.length() > 200) {
            a = a.substring(0, 200);
        }
        Map<String, Object> rule = new LinkedHashMap<>();
        rule.put("name", n);
        rule.put("typeName", t);
        rule.put("conditionField", f);
        rule.put("operator", op);
        rule.put("conditionValue", v);
        rule.put("advice", a);
        return rule;
    }

    private JSONObject parseJsonObject(String content) {
        if (content == null) {
            return null;
        }
        String raw = content.trim();
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            return JSON.parseObject(raw.substring(start, end + 1));
        } catch (Exception e) {
            return null;
        }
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
