package cn.gson.oasys.ai.service;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Per-user long-term memory for the AI assistant. Users can save preferences
 * and background facts manually in the profile page, or confirm a
 * {@code save_memory} tool call; every conversation injects the saved memories
 * into the system prompt.
 */
@Service
public class MemoryService {

    private static final Logger logger = LoggerFactory.getLogger(MemoryService.class);
    public static final int MAX_MEMORIES = 50;
    public static final int MAX_CONTENT_LENGTH = 200;
    private static final int PROMPT_LIMIT = 10;
    private static final int PROMPT_MAX_CHARS = 1000;
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private JdbcTemplate jdbc;

    public Map<String, Object> list(Long userId) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT id, content, source, created_at, updated_at FROM ai_user_memory WHERE user_id = ? "
                        + "ORDER BY updated_at DESC, id DESC",
                userId)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("content", str(row.get("content")));
            String source = str(row.get("source"));
            item.put("source", source);
            item.put("sourceLabel", "assistant".equals(source) ? "AI 助理" : "手动添加");
            item.put("createdAt", fmt(row.get("created_at")));
            item.put("updatedAt", fmt(row.get("updated_at")));
            items.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("memories", items);
        result.put("total", items.size());
        result.put("limit", MAX_MEMORIES);
        return result;
    }

    public Map<String, Object> add(Long userId, String content, String source) {
        Map<String, Object> result = new LinkedHashMap<>();
        String text = normalize(content);
        if (text.isEmpty()) {
            result.put("success", false);
            result.put("message", "记忆内容不能为空");
            return result;
        }
        if (text.length() > MAX_CONTENT_LENGTH) {
            result.put("success", false);
            result.put("message", "记忆内容不能超过 " + MAX_CONTENT_LENGTH + " 个字");
            return result;
        }
        String src = "assistant".equals(source) ? "assistant" : "manual";
        List<Map<String, Object>> existing = jdbc.queryForList(
                "SELECT id FROM ai_user_memory WHERE user_id = ? AND content = ?", userId, text);
        if (!existing.isEmpty()) {
            Long id = toLong(existing.get(0).get("id"));
            jdbc.update("UPDATE ai_user_memory SET updated_at = NOW() WHERE id = ? AND user_id = ?", id, userId);
            result.put("success", true);
            result.put("id", id);
            result.put("duplicate", true);
            result.put("message", "这条记忆已经存在，已更新记录时间");
            return result;
        }
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM ai_user_memory WHERE user_id = ?", Integer.class, userId);
        if (count != null && count >= MAX_MEMORIES) {
            result.put("success", false);
            result.put("message", "最多保存 " + MAX_MEMORIES + " 条记忆，请先删除不常用的记忆");
            return result;
        }
        jdbc.update("INSERT INTO ai_user_memory (user_id, content, source, created_at, updated_at) VALUES (?, ?, ?, NOW(), NOW())",
                userId, text, src);
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        result.put("success", true);
        result.put("id", id);
        result.put("duplicate", false);
        result.put("message", "已记住：" + text);
        return result;
    }

    public Map<String, Object> remove(Long userId, Long id) {
        int updated = jdbc.update("DELETE FROM ai_user_memory WHERE id = ? AND user_id = ?", id, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", updated > 0);
        result.put("message", updated > 0 ? "已删除该记忆" : "记忆不存在或已删除");
        return result;
    }

    public Map<String, Object> clear(Long userId) {
        int removed = jdbc.update("DELETE FROM ai_user_memory WHERE user_id = ?", userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("removed", removed);
        result.put("message", removed > 0 ? "已清空 " + removed + " 条记忆" : "没有可清空的记忆");
        return result;
    }

    /** Prompt block injected into the agent system prompt; empty when no memory exists. */
    public String promptBlock(Long userId) {
        List<String> lines = new ArrayList<>();
        int chars = 0;
        try {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT content FROM ai_user_memory WHERE user_id = ? ORDER BY updated_at DESC, id DESC LIMIT " + PROMPT_LIMIT,
                    userId)) {
                String text = normalize(str(row.get("content")));
                if (text.isEmpty()) {
                    continue;
                }
                if (chars + text.length() > PROMPT_MAX_CHARS) {
                    break;
                }
                lines.add("- " + text);
                chars += text.length();
            }
        } catch (Exception e) {
            logger.debug("Failed to load memories for user {}: {}", userId, e.getMessage());
            return "";
        }
        if (lines.isEmpty()) {
            return "";
        }
        return "用户长期记忆（用户手动保存或经用户确认后由助理保存的偏好与背景信息，回答时请自然参考；不要编造记忆中没有的信息）：\n"
                + String.join("\n", lines);
    }

    private String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().replaceAll("\\s+", " ");
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String fmt(Object value) {
        LocalDateTime time = null;
        if (value instanceof LocalDateTime) {
            time = (LocalDateTime) value;
        } else if (value instanceof Timestamp) {
            time = ((Timestamp) value).toLocalDateTime();
        } else if (value instanceof Date) {
            time = new Timestamp(((Date) value).getTime()).toLocalDateTime();
        }
        return time == null ? "" : time.format(DT);
    }

    private Long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return value == null ? null : Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
