package cn.gson.oasys.ai.tool;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

@Component
public class CreateApprovalRuleTool implements AiTool {

    @Autowired
    private JdbcTemplate jdbc;

    @Override
    public String name() {
        return "create_approval_rule";
    }

    @Override
    public String label() {
        return "创建自动审批规则";
    }

    @Override
    public String description() {
        return "创建一条自动审批规则：当流程类型与条件（金额/天数/标题/类型）满足时，系统自动批准该申请。需要规则名称、条件字段、运算符、条件值；可选流程类型与自动审批意见。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema(
                "name", "!string", "condition_field", "!string", "operator", "!string", "condition_value", "!string",
                "type_name", "string", "advice", "string");
        OaToolSupport.prop(schema, "name", "string", "规则名称，例如「500元以下报销自动批准」");
        OaToolSupport.enumProp(schema, "condition_field", "string", "条件字段", "amount", "days", "title", "type");
        OaToolSupport.enumProp(schema, "operator", "string", "条件运算符", "<=", "<", ">=", ">", "=", "contains");
        OaToolSupport.prop(schema, "condition_value", "string", "条件值，例如 500 或 1");
        OaToolSupport.prop(schema, "type_name", "string", "流程类型，例如 费用报销、请假申请；留空表示全部类型");
        OaToolSupport.prop(schema, "advice", "string", "自动审批意见，默认「符合自动审批规则「名称」，系统自动批准」");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        String name = OaToolSupport.requireString(arguments, "name");
        String field = OaToolSupport.requireString(arguments, "condition_field");
        String operator = OaToolSupport.requireString(arguments, "operator");
        String value = OaToolSupport.requireString(arguments, "condition_value");
        String typeName = OaToolSupport.optString(arguments, "type_name", "");
        String advice = OaToolSupport.optString(arguments, "advice", "");
        if (!"amount".equals(field) && !"days".equals(field) && !"title".equals(field) && !"type".equals(field)) {
            return ToolResult.error("条件字段只能是 amount / days / title / type");
        }
        if (!"<=".equals(operator) && !"<".equals(operator) && !">=".equals(operator) && !">".equals(operator)
                && !"=".equals(operator) && !"contains".equals(operator)) {
            return ToolResult.error("条件运算符不支持");
        }
        if (value.trim().isEmpty()) {
            return ToolResult.error("条件值不能为空");
        }
        if (advice.trim().isEmpty()) {
            advice = "符合自动审批规则「" + name + "」，系统自动批准";
        }
        jdbc.update("INSERT INTO ai_approval_rule (name, type_name, condition_field, operator, condition_value, action, advice, enabled, created_at) "
                + "VALUES (?, ?, ?, ?, ?, 'auto_approve', ?, 1, NOW())",
                name, typeName, field, operator, value, advice);
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        String fieldLabel = "amount".equals(field) ? "金额" : "days".equals(field) ? "天数" : "title".equals(field) ? "标题" : "类型";
        String summary = "已创建自动审批规则「" + name + "」：" + (typeName.isEmpty() ? "全部流程" : typeName)
                + " " + fieldLabel + " " + operator + " " + value + " 时自动批准";
        Map<String, Object> data = OaToolSupport.map(
                "ruleId", id,
                "name", name,
                "typeName", typeName,
                "conditionField", field,
                "operator", operator,
                "conditionValue", value,
                "advice", advice);
        return ToolResult.success(summary, data);
    }
}
