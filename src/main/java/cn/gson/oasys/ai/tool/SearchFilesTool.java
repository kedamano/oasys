package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.FileService;

@Component
public class SearchFilesTool implements AiTool {

    @Autowired
    private FileService fileService;

    @Override
    public String name() {
        return "search_files";
    }

    @Override
    public String label() {
        return "搜索文件";
    }

    @Override
    public String description() {
        return "按文件名关键词搜索当前用户个人云盘中的文件（跨全部文件夹），返回文件 ID、名称、所在文件夹、大小、类型与上传时间。用户问「找一下……文件」时使用；拿到文件 ID 后可继续调用 read_file 读取文本内容。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("keyword", "!string", "limit", "integer");
        OaToolSupport.prop(schema, "keyword", "string", "文件名关键词");
        OaToolSupport.prop(schema, "limit", "integer", "最多返回条数，默认 8，最大 20");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        String keyword = OaToolSupport.requireString(arguments, "keyword");
        int limit = Math.max(1, Math.min(20, OaToolSupport.optInt(arguments, "limit", 8)));
        Map<String, Object> result = fileService.search(context.getUserId(), keyword);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        List<Map<String, Object>> items = new ArrayList<>();
        if (result.get("items") instanceof List) {
            for (Object item : (List<?>) result.get("items")) {
                if (items.size() >= limit) {
                    break;
                }
                if (item instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> row = (Map<String, Object>) item;
                    items.add(row);
                }
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("keyword", keyword);
        data.put("items", items);
        data.put("total", items.size());
        String summary = items.isEmpty()
                ? "没有找到名称包含「" + keyword + "」的文件"
                : "找到 " + items.size() + " 个与「" + keyword + "」相关的文件";
        return ToolResult.success(summary, data);
    }
}
