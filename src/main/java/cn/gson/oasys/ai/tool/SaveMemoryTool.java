package cn.gson.oasys.ai.tool;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.MemoryService;

@Component
public class SaveMemoryTool implements AiTool {

    @Autowired
    private MemoryService memoryService;

    @Override
    public String name() {
        return "save_memory";
    }

    @Override
    public String label() {
        return "保存长期记忆";
    }

    @Override
    public String description() {
        return "当用户明确要求「记住」某条偏好、习惯或背景信息时，保存为长期记忆，之后的每次对话都会自动参考。只保存用户明确表达且长期有效的信息（如「我报销时关注发票抬头」「我习惯用简洁的列表回复」），不要保存一次性的任务内容或敏感信息（密码、证件号、银行卡号）。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("content", "!string");
        OaToolSupport.prop(schema, "content", "string", "要记住的内容，用一句简洁的话概括，不超过 200 字");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        String content = arguments == null ? null : arguments.getString("content");
        Map<String, Object> result = memoryService.add(context.getUserId(), content, "assistant");
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        return ToolResult.success(String.valueOf(result.get("message")), result);
    }
}
