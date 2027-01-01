package cn.gson.oasys.ai.tool;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.WorkspaceNoteService;

@Component
public class CreateNoteTool implements AiTool {

    @Autowired
    private WorkspaceNoteService noteService;

    @Override
    public String name() {
        return "create_note";
    }

    @Override
    public String label() {
        return "新建便签";
    }

    @Override
    public String description() {
        return "为当前用户新建一条便签（随手记）：需要标题，可选正文、便签分类名称（分类不存在会提示）与是否标记为重要。用户说「帮我记个便签：……」时使用。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("title", "!string", "content", "string", "catalog", "string", "important", "boolean");
        OaToolSupport.prop(schema, "title", "string", "便签标题，最多 100 字");
        OaToolSupport.prop(schema, "content", "string", "便签正文内容");
        OaToolSupport.prop(schema, "catalog", "string", "便签分类名称，需为当前用户已有的分类");
        OaToolSupport.prop(schema, "important", "boolean", "是否标记为重要，默认 false（一般）");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", OaToolSupport.optString(arguments, "title", ""));
        body.put("content", OaToolSupport.optString(arguments, "content", ""));
        body.put("catalog", OaToolSupport.optString(arguments, "catalog", ""));
        body.put("statusId", Boolean.TRUE.equals(arguments.getBoolean("important")) ? 9L : 8L);
        Map<String, Object> result = noteService.create(context.getUserId(), body);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        String title = str(result.get("title"));
        String catalog = str(result.get("catalogName"));
        String summary = "已新建便签「" + title + "」" + (catalog.isEmpty() ? "" : "（分类：" + catalog + "）");
        return ToolResult.success(summary, result);
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
