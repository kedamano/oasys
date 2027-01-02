package cn.gson.oasys.ai.tool;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.ApprovalActionService;

@Component
public class DelegateApprovalTool implements AiTool {

    @Autowired
    private ApprovalActionService approvalActionService;

    @Override
    public String name() {
        return "delegate_approval";
    }

    @Override
    public String label() {
        return "设置审批委托";
    }

    @Override
    public String description() {
        return "设置审批委托（代理）：在指定时间段内由代理人代为审批当前用户的待办申请，可限定流程类型（如请假申请、费用报销）。需要代理人（delegate_user，姓名或账号）、开始时间（start_time）与结束时间（end_time，格式 yyyy-MM-dd 或 yyyy-MM-dd HH:mm）；时间段内不可与已有委托重叠。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("delegate_user", "!string", "start_time", "!string", "end_time", "!string", "type_name", "string");
        OaToolSupport.prop(schema, "delegate_user", "string", "代理人姓名或账号");
        OaToolSupport.prop(schema, "start_time", "string", "委托开始时间，格式 yyyy-MM-dd 或 yyyy-MM-dd HH:mm");
        OaToolSupport.prop(schema, "end_time", "string", "委托结束时间，格式 yyyy-MM-dd 或 yyyy-MM-dd HH:mm");
        OaToolSupport.prop(schema, "type_name", "string", "限定流程类型，例如 请假申请、费用报销；不传表示全部类型");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        String delegateUser = OaToolSupport.optString(arguments, "delegate_user", "");
        String startTime = OaToolSupport.optString(arguments, "start_time", "");
        String endTime = OaToolSupport.optString(arguments, "end_time", "");
        if (delegateUser.isEmpty()) {
            return ToolResult.error("缺少必填参数: delegate_user");
        }
        if (startTime.isEmpty() || endTime.isEmpty()) {
            return ToolResult.error("请填写委托开始和结束时间");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("delegateUserName", delegateUser);
        body.put("startTime", startTime);
        body.put("endTime", endTime);
        body.put("typeName", OaToolSupport.optString(arguments, "type_name", ""));
        Map<String, Object> result = approvalActionService.createDelegation(context.getUserId(), body);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        return ToolResult.success(String.valueOf(result.get("message")), result);
    }
}
