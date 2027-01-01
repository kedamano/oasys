package cn.gson.oasys.ai.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Note creation shared by the workspace notes page and the AI assistant:
 * validates the title, resolves an optional personal catalog by name or id and
 * stores the note for the current user.
 */
@Service
public class WorkspaceNoteService {

    private static final Logger logger = LoggerFactory.getLogger(WorkspaceNoteService.class);
    private static final int MAX_TITLE_LENGTH = 100;

    @Autowired
    private JdbcTemplate jdbc;

    public Map<String, Object> create(Long userId, Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (body == null) {
            return fail(result, "请求参数不正确");
        }
        String title = str(body.get("title"));
        String content = str(body.get("content"));
        if (title.isEmpty()) {
            return fail(result, "请填写便签标题");
        }
        if (title.length() > MAX_TITLE_LENGTH) {
            return fail(result, "便签标题不能超过 " + MAX_TITLE_LENGTH + " 个字");
        }
        Long catalogId = toLong(body.get("catalogId"));
        String catalogName = "";
        String catalogKey = str(body.get("catalog"));
        try {
            if (!catalogKey.isEmpty()) {
                List<Map<String, Object>> rows = jdbc.queryForList(
                        "SELECT catalog_id, catalog_name FROM aoa_catalog WHERE cata_user_id = ? AND catalog_name = ? LIMIT 1",
                        userId, catalogKey);
                if (rows.isEmpty()) {
                    return fail(result, "便签分类不存在：" + catalogKey);
                }
                catalogId = toLong(rows.get(0).get("catalog_id"));
                catalogName = str(rows.get(0).get("catalog_name"));
            } else if (catalogId != null) {
                List<Map<String, Object>> rows = jdbc.queryForList(
                        "SELECT catalog_id, catalog_name FROM aoa_catalog WHERE cata_user_id = ? AND catalog_id = ? LIMIT 1",
                        userId, catalogId);
                if (rows.isEmpty()) {
                    return fail(result, "便签分类不存在");
                }
                catalogName = str(rows.get(0).get("catalog_name"));
            }
        } catch (Exception e) {
            logger.warn("Failed to resolve note catalog: {}", e.getMessage());
            return fail(result, "加载便签分类失败");
        }
        Long statusId = toLong(body.get("statusId"));
        if (statusId == null) {
            statusId = 8L;
        }
        Long id;
        try {
            jdbc.update(
                    "INSERT INTO aoa_note_list (title, content, create_time, status_id, catalog_id, createman_id, is_collected) "
                            + "VALUES (?, ?, NOW(), ?, ?, ?, 0)",
                    title, content, statusId, catalogId, userId);
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } catch (Exception e) {
            logger.warn("Failed to create note: {}", e.getMessage());
            return fail(result, "保存便签失败");
        }
        result.put("success", true);
        result.put("id", id);
        result.put("title", title);
        result.put("catalogId", catalogId);
        result.put("catalogName", catalogName);
        result.put("statusId", statusId);
        result.put("message", "便签已保存");
        return result;
    }

    private static Map<String, Object> fail(Map<String, Object> result, String message) {
        result.put("success", false);
        result.put("message", message);
        return result;
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
