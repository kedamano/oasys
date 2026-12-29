package cn.gson.oasys.ai.tool;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.MemoryService;

@Component
public class ListMemoriesTool implements AiTool {

    @Autowired
    private MemoryService memoryService;

    @Override
    public String name() {
        return "list_my_memories";
    }

    @Override
    public String label() {
        return "查看长期记忆";
    }

    @Override
    public String description() {
        return "查看用户的长期记忆：用户在个人中心保存或经确认后保存的偏好、习惯与背景信息（例如审批关注点、常用报销类型、汇报关系）。当回答需要贴合用户个人偏好或背景时先调用。";
    }

    @Override
    public JSONObject parameters() {
        return OaToolSupport.schema();
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Map<String, Object> data = memoryService.list(context.getUserId());
        Object total = data.get("total");
        return ToolResult.success("共 " + (total == null ? 0 : total) + " 条长期记忆", data);
    }
}
