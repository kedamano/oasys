package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

@Component
public class SearchNotesTool implements AiTool {

    private static final Logger logger = LoggerFactory.getLogger(SearchNotesTool.class);

    @Autowired
    private JdbcTemplate jdbc;

    @Override
    public String name() {
        return "search_notes";
    }

    @Override
    public String label() {
        return "搜索便签";
    }

    @Override
    public String description() {
        return "按标题或内容关键词搜索当前用户的便签，返回便签 ID、标题、内容摘要、分类、重要程度与创建时间；不传关键词时返回最近的便签。用户问「我之前记的便签」「找一下关于……的便签」时使用。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("keyword", "string", "limit", "integer");
        OaToolSupport.prop(schema, "keyword", "string", "关键词，匹配便签标题或正文，可留空");
        OaToolSupport.prop(schema, "limit", "integer", "最多返回条数，默认 8，最大 20");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        String keyword = OaToolSupport.optString(arguments, "keyword", "");
        int limit = Math.max(1, Math.min(20, OaToolSupport.optInt(arguments, "limit", 8)));
        List<Map<String, Object>> items = new ArrayList<>();
        try {
            String like = "%" + keyword + "%";
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT n.note_id AS id, n.title, n.content, c.catalog_name AS catalogName, "
                            + "s.status_name AS statusName, n.create_time AS time FROM aoa_note_list n "
                            + "LEFT JOIN aoa_catalog c ON c.catalog_id = n.catalog_id "
                            + "LEFT JOIN aoa_status_list s ON s.status_id = n.status_id "
                            + "WHERE n.createman_id = ? AND (? = '' OR n.title LIKE ? OR n.content LIKE ?) "
                            + "ORDER BY n.create_time DESC LIMIT ?",
                    context.getUserId(), keyword, like, like, limit)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", toLong(row.get("id")));
                item.put("title", str(row.get("title")));
                String content = str(row.get("content"));
                item.put("preview", content.length() > 100 ? content.substring(0, 100) + "..." : content);
                item.put("catalog", str(row.get("catalogName")));
                item.put("status", str(row.get("statusName")));
                item.put("time", OaToolSupport.formatDateTime(toDate(row.get("time"))));
                items.add(item);
            }
        } catch (Exception e) {
            logger.warn("Failed to search notes: {}", e.getMessage());
            return ToolResult.error("搜索便签失败");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("keyword", keyword);
        data.put("items", items);
        data.put("total", items.size());
        String summary = keyword.isEmpty()
                ? "返回 " + items.size() + " 条最近便签"
                : "找到 " + items.size() + " 条与「" + keyword + "」相关的便签";
        return ToolResult.success(summary, data);
    }

    private static java.util.Date toDate(Object value) {
        if (value instanceof java.util.Date) {
            return (java.util.Date) value;
        }
        if (value instanceof java.time.LocalDateTime) {
            return java.util.Date.from(((java.time.LocalDateTime) value).atZone(OaToolSupport.ZONE).toInstant());
        }
        if (value instanceof java.sql.Timestamp) {
            return new java.util.Date(((java.sql.Timestamp) value).getTime());
        }
        return null;
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static Long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
