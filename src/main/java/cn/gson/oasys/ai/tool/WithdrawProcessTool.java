package cn.gson.oasys.ai.tool;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.ApprovalActionService;

@Component
public class WithdrawProcessTool implements AiTool {

    @Autowired
    private ApprovalActionService approvalActionService;

    @Override
    public String name() {
        return "withdraw_process";
    }

    @Override
    public String label() {
        return "撤回流程申请";
    }

    @Override
    public String description() {
        return "撤回当前用户发起且尚未处理的流程申请（请假、费用报销、出差等）。可传 process_id，或用 title 提供申请标题关键词自动匹配唯一待处理申请；已处理或已撤回的申请不能撤回。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("process_id", "integer", "title", "string");
        OaToolSupport.prop(schema, "process_id", "integer", "流程申请 ID，已知 ID 时直接传");
        OaToolSupport.prop(schema, "title", "string", "申请标题关键词，未传 process_id 时按标题匹配唯一待处理申请");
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
        Map<String, Object> result = approvalActionService.withdraw(context.getUserId(), processId, title);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        return ToolResult.success(String.valueOf(result.get("message")), result);
    }
}
