package cn.gson.oasys.ai.tool;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.ApprovalActionService;

@Component
public class TransferProcessTool implements AiTool {

    @Autowired
    private ApprovalActionService approvalActionService;

    @Override
    public String name() {
        return "transfer_process";
    }

    @Override
    public String label() {
        return "转办流程申请";
    }

    @Override
    public String description() {
        return "把当前用户待审批的流程申请转办给其他同事审批，可附转办说明。可传 process_id，或用 title 提供申请标题关键词自动匹配唯一待审批申请；接收人用 to_user 传姓名或账号。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("to_user", "!string", "process_id", "integer", "title", "string", "advice", "string");
        OaToolSupport.prop(schema, "to_user", "string", "接收人姓名或账号");
        OaToolSupport.prop(schema, "process_id", "integer", "流程申请 ID，已知 ID 时直接传");
        OaToolSupport.prop(schema, "title", "string", "申请标题关键词，未传 process_id 时按标题匹配唯一待审批申请");
        OaToolSupport.prop(schema, "advice", "string", "转办说明，可选");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Long processId = null;
        Object rawId = arguments.get("process_id");
        if (rawId != null && !String.valueOf(rawId).trim().isEmpty()) {
            try {
                processId = Long.parseLong(String.valueOf(rawId).trim());
            } catch (Exception e) {
                return ToolResult.error("流程 ID 格式不正确");
            }
        }
        String title = OaToolSupport.optString(arguments, "title", "");
        if (processId == null && title.isEmpty()) {
            return ToolResult.error("请提供流程 ID 或申请标题关键词");
        }
        String toUser = OaToolSupport.optString(arguments, "to_user", "");
        if (toUser.isEmpty()) {
            return ToolResult.error("缺少必填参数: to_user");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("toUserName", toUser);
        body.put("advice", OaToolSupport.optString(arguments, "advice", ""));
        Map<String, Object> result = approvalActionService.transfer(context.getUserId(), processId, title, body);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        return ToolResult.success(String.valueOf(result.get("message")), result);
    }
}
