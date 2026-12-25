package cn.gson.oasys.ai.tool;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

@Component
public class NoticeSearchTool implements AiTool {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Override
    public String name() {
        return "search_notices";
    }

    @Override
    public String label() {
        return "查询通知公告";
    }

    @Override
    public String description() {
        return "查询发给当前用户的通知公告，可按关键词筛选，返回标题、内容摘要、发布时间和是否已读。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("keyword", "string", "limit", "integer");
        OaToolSupport.prop(schema, "keyword", "string", "可选关键词，匹配标题或内容");
        OaToolSupport.prop(schema, "limit", "integer", "最多返回条数，默认 5");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        String keyword = OaToolSupport.optString(arguments, "keyword", "");
        int limit = Math.max(1, Math.min(20, OaToolSupport.optInt(arguments, "limit", 5)));
        String sql = "SELECT n.notice_id, n.title, n.content, n.modify_time, n.is_top, u.is_read "
                + "FROM aoa_notice_list n JOIN aoa_notice_user_relation u ON n.notice_id = u.relatin_notice_id "
                + "WHERE u.relatin_user_id = ? ORDER BY n.is_top DESC, u.is_read ASC, n.modify_time DESC";
        List<Map<String, Object>> all = jdbcTemplate.queryForList(sql, context.getUserId());

        List<Map<String, Object>> rows = new ArrayList<>();
        int unread = 0;
        for (Map<String, Object> row : all) {
            boolean read = toInt(row.get("is_read")) == 1;
            if (!read) {
                unread++;
            }
            String title = String.valueOf(row.getOrDefault("title", ""));
            String content = String.valueOf(row.getOrDefault("content", ""));
            if (!keyword.isEmpty() && !title.contains(keyword) && !content.contains(keyword)) {
                continue;
            }
            if (rows.size() >= limit) {
                continue;
            }
            Object time = row.get("modify_time");
            Date date = time instanceof Timestamp ? new Date(((Timestamp) time).getTime()) : null;
            rows.add(OaToolSupport.map(
                    "noticeId", row.get("notice_id"),
                    "title", title,
                    "content", content.length() > 300 ? content.substring(0, 300) + "..." : content,
                    "time", OaToolSupport.formatDateTime(date),
                    "read", read,
                    "top", toInt(row.get("is_top")) == 1));
        }
        Map<String, Object> data = OaToolSupport.map("total", all.size(), "unread", unread, "notices", rows);
        return ToolResult.success("共 " + all.size() + " 条通知，其中未读 " + unread + " 条，返回 " + rows.size() + " 条", data);
    }

    private int toInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof Boolean) {
            return ((Boolean) value) ? 1 : 0;
        }
        return 0;
    }
}
