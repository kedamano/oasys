package cn.gson.oasys.ai.tool;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.FileService;

@Component
public class ReadFileTool implements AiTool {

    @Autowired
    private FileService fileService;

    @Override
    public String name() {
        return "read_file";
    }

    @Override
    public String label() {
        return "读取文件内容";
    }

    @Override
    public String description() {
        return "读取当前用户个人云盘中某个文件的预览内容：文本类文件（txt/md/csv/json 等）返回文本内容（最多前 100KB，超出会截断）；图片与其他类型只返回文件信息。需先调用 search_files 获取文件 ID。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("file_id", "!integer");
        OaToolSupport.prop(schema, "file_id", "integer", "文件 ID（来自 search_files 的结果）");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Long fileId = arguments.getLong("file_id");
        if (fileId == null) {
            return ToolResult.error("请提供文件 ID（file_id）");
        }
        Map<String, Object> result = fileService.preview(context.getUserId(), fileId);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        String name = str(result.get("name"));
        String kind = str(result.get("kind"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", result.get("id"));
        data.put("name", name);
        data.put("size", result.get("size"));
        data.put("suffix", result.get("suffix"));
        data.put("kind", kind);
        if ("text".equals(kind)) {
            String content = str(result.get("content"));
            boolean truncated = Boolean.TRUE.equals(result.get("truncated"));
            data.put("content", content);
            data.put("truncated", truncated);
            String summary = "已读取文件「" + name + "」（共 " + content.length() + " 字"
                    + (truncated ? "，内容过长仅返回前 100KB" : "") + "）";
            return ToolResult.success(summary, data);
        }
        if ("image".equals(kind)) {
            long size = result.get("size") instanceof Number ? ((Number) result.get("size")).longValue() : 0L;
            String summary = "文件「" + name + "」是图片（" + formatSize(size) + "），无法读取文本内容，可到文件页在线预览";
            return ToolResult.success(summary, data);
        }
        return ToolResult.error("文件「" + name + "」类型暂不支持读取内容，请下载查看");
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
