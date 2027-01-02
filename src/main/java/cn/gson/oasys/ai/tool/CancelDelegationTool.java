package cn.gson.oasys.ai.tool;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.ApprovalActionService;

@Component
public class CancelDelegationTool implements AiTool {

    @Autowired
    private ApprovalActionService approvalActionService;

    @Override
    public String name() {
        return "cancel_delegation";
    }

    @Override
    public String label() {
        return "取消审批委托";
    }

    @Override
    public String description() {
        return "取消当前用户已设置的审批委托，需要委托 ID（delegation_id）；不确定 ID 时可先查询我的审批委托。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("delegation_id", "!integer");
        OaToolSupport.prop(schema, "delegation_id", "integer", "审批委托 ID");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Object rawId = arguments.get("delegation_id");
        if (rawId == null || String.valueOf(rawId).trim().isEmpty()) {
            return ToolResult.error("缺少必填参数: delegation_id");
        }
        Long delegationId;
        try {
            delegationId = Long.parseLong(String.valueOf(rawId).trim());
        } catch (Exception e) {
            return ToolResult.error("委托 ID 格式不正确");
        }
        Map<String, Object> result = approvalActionService.deleteDelegation(context.getUserId(), delegationId);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        return ToolResult.success(String.valueOf(result.get("message")), result);
    }
}
