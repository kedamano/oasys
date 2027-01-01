package cn.gson.oasys.ai.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;
import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * Task collaboration: subtask checklist, comments and activity timeline shown
 * in the task detail drawer, plus AI subtask breakdown from the task title and
 * description.
 */
@Service
public class TaskCollabService {

    private static final Logger logger = LoggerFactory.getLogger(TaskCollabService.class);
    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int MAX_SUBTASKS = 20;
    private static final int MAX_COMMENT_LENGTH = 500;
    private static final String DEFAULT_BREAKDOWN_PROMPT = "你是 OASYS 的任务规划助手。请把用户的任务拆解为 3–5 个可执行的子任务，每条不超过 30 字、动词开头、具体可验收。"
            + "严格输出 JSON 字符串数组（不要 markdown 代码块、不要解释），例如 [\"确认需求范围\",\"收集相关数据\",\"产出初稿并评审\"]。";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private PromptService promptService;

    // ---------- detail ----------

    public Map<String, Object> detail(Long userId, Long taskId) {
        Map<String, Object> task = loadTask(taskId);
        if (task == null) {
            return error("任务不存在");
        }
        if (!canAccess(userId, task)) {
            return error("无权查看该任务");
        }
        List<Map<String, Object>> subtasks = listSubtasks(taskId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("task", OaToolSupport.map(
                "taskId", toLong(task.get("task_id")),
                "title", str(task.get("title")),
                "status", str(task.get("status_name")),
                "type", str(task.get("type_name")),
                "publisher", str(task.get("publisher")),
                "assignees", str(task.get("assignees")),
                "description", str(task.get("description")),
                "startTime", fmtDateTime(task.get("star_time")),
                "endTime", fmtDateTime(task.get("end_time")),
                "publishTime", fmtDateTime(task.get("publish_time"))));
        result.put("subtasks", subtasks);
        result.put("progress", progress(subtasks));
        result.put("comments", listComments(taskId));
        result.put("logs", listLogs(taskId));
        result.put("isAdmin", isAdmin(userId));
        return result;
    }

    // ---------- subtasks ----------

    public Map<String, Object> addSubtask(Long userId, Long taskId, String title) {
        Map<String, Object> task = loadTask(taskId);
        if (task == null) {
            return error("任务不存在");
        }
        if (!canAccess(userId, task)) {
            return error("无权操作该任务");
        }
        String text = title == null ? "" : title.trim();
        if (text.isEmpty()) {
            return error("请填写子任务标题");
        }
        if (text.length() > 100) {
            return error("子任务标题不能超过 100 个字");
        }
        int existing = countSubtasks(taskId);
        if (existing >= MAX_SUBTASKS) {
            return error("子任务数量已达上限（" + MAX_SUBTASKS + " 个）");
        }
        try {
            int nextOrder = nextSortOrder(taskId);
            jdbc.update("INSERT INTO ai_task_subtask (task_id, title, done, sort_order, created_by, created_at) VALUES (?, ?, 0, ?, ?, NOW())",
                    taskId, text, nextOrder, userId);
        } catch (Exception e) {
            logger.warn("Failed to add subtask: {}", e.getMessage());
            return error("添加子任务失败");
        }
        return subtaskResult(taskId, "子任务已添加", null);
    }

    public Map<String, Object> toggleSubtask(Long userId, Long taskId, Long subtaskId, Boolean done) {
        Map<String, Object> task = loadTask(taskId);
        if (task == null) {
            return error("任务不存在");
        }
        if (!canAccess(userId, task)) {
            return error("无权操作该任务");
        }
        Map<String, Object> subtask = loadSubtask(taskId, subtaskId);
        if (subtask == null) {
            return error("子任务不存在");
        }
        boolean target = done == null ? !toBool(subtask.get("done")) : done;
        try {
            jdbc.update("UPDATE ai_task_subtask SET done = ?, done_at = ? WHERE id = ? AND task_id = ?", target ? 1 : 0,
                    target ? Timestamp.valueOf(LocalDateTime.now(OaToolSupport.ZONE)) : null, subtaskId, taskId);
        } catch (Exception e) {
            logger.warn("Failed to toggle subtask: {}", e.getMessage());
            return error("更新子任务失败");
        }
        return subtaskResult(taskId, target ? "子任务已完成" : "子任务已恢复为未完成", null);
    }

    public Map<String, Object> deleteSubtask(Long userId, Long taskId, Long subtaskId) {
        Map<String, Object> task = loadTask(taskId);
        if (task == null) {
            return error("任务不存在");
        }
        if (!canAccess(userId, task)) {
            return error("无权操作该任务");
        }
        try {
            int updated = jdbc.update("DELETE FROM ai_task_subtask WHERE id = ? AND task_id = ?", subtaskId, taskId);
            if (updated == 0) {
                return error("子任务不存在");
            }
        } catch (Exception e) {
            logger.warn("Failed to delete subtask: {}", e.getMessage());
            return error("删除子任务失败");
        }
        return subtaskResult(taskId, "子任务已删除", null);
    }

    public Map<String, Object> breakdown(Long userId, Long taskId) {
        Map<String, Object> task = loadTask(taskId);
        if (task == null) {
            return error("任务不存在");
        }
        if (!canAccess(userId, task)) {
            return error("无权操作该任务");
        }
        int existing = countSubtasks(taskId);
        if (existing >= MAX_SUBTASKS) {
            return error("子任务数量已达上限（" + MAX_SUBTASKS + " 个）");
        }
        String title = str(task.get("title"));
        String description = str(task.get("description"));
        List<String> generated = null;
        String generatedBy = "rule";
        PromptService.Choice choice = null;
        if (llmClient != null && llmClient.isConfigured()) {
            try {
                choice = promptService == null ? null : promptService.choose("task_breakdown", DEFAULT_BREAKDOWN_PROMPT);
                String systemPrompt = choice == null || choice.getContent().trim().isEmpty() ? DEFAULT_BREAKDOWN_PROMPT : choice.getContent();
                List<Map<String, Object>> messages = new ArrayList<>();
                messages.add(message("system", systemPrompt));
                StringBuilder user = new StringBuilder();
                user.append("任务标题：").append(title).append("\n");
                if (!description.isEmpty()) {
                    user.append("任务描述：").append(description).append("\n");
                }
                String endTime = fmtDateTime(task.get("end_time"));
                if (!endTime.isEmpty()) {
                    user.append("截止时间：").append(endTime).append("\n");
                }
                user.append("请输出子任务 JSON 数组。");
                messages.add(message("user", user.toString()));
                LlmResponse response = llmClient.chat(messages, null, null);
                String raw = response == null || response.getContent() == null ? "" : response.getContent().trim();
                List<String> parsed = parseSubtaskArray(raw);
                if (!parsed.isEmpty()) {
                    generated = parsed;
                    generatedBy = "ai";
                }
            } catch (Exception e) {
                logger.warn("Task breakdown LLM call failed, falling back to rules: {}", e.getMessage());
            }
        }
        if (choice != null && promptService != null) {
            promptService.record("task_breakdown", choice.getVersion(), userId, generated != null);
        }
        if (generated == null) {
            generated = ruleBreakdown(title, description);
        }
        Set<String> existingTitles = new LinkedHashSet<>();
        for (Map<String, Object> row : listSubtasks(taskId)) {
            existingTitles.add(str(row.get("title")));
        }
        int order = nextSortOrder(taskId);
        int added = 0;
        for (String item : generated) {
            String text = item.length() > 100 ? item.substring(0, 100) : item;
            if (existingTitles.contains(text)) {
                continue;
            }
            if (existing + added >= MAX_SUBTASKS) {
                break;
            }
            try {
                jdbc.update("INSERT INTO ai_task_subtask (task_id, title, done, sort_order, created_by, created_at) VALUES (?, ?, 0, ?, ?, NOW())",
                        taskId, text, order++, userId);
                existingTitles.add(text);
                added++;
            } catch (Exception e) {
                logger.warn("Failed to persist broken-down subtask: {}", e.getMessage());
            }
        }
        if (added == 0) {
            return error("没有新的子任务可添加，请先完善任务描述");
        }
        return subtaskResult(taskId, "已拆解 " + added + " 个子任务", generatedBy);
    }

    // ---------- comments ----------

    public Map<String, Object> addComment(Long userId, Long taskId, String content) {
        Map<String, Object> task = loadTask(taskId);
        if (task == null) {
            return error("任务不存在");
        }
        if (!canAccess(userId, task)) {
            return error("无权评论该任务");
        }
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            return error("请填写评论内容");
        }
        if (text.length() > MAX_COMMENT_LENGTH) {
            return error("评论不能超过 " + MAX_COMMENT_LENGTH + " 个字");
        }
        try {
            jdbc.update("INSERT INTO ai_task_comment (task_id, user_id, content, created_at) VALUES (?, ?, ?, NOW())", taskId,
                    userId, text);
        } catch (Exception e) {
            logger.warn("Failed to add task comment: {}", e.getMessage());
            return error("发布评论失败");
        }
        return commentResult(taskId, "评论已发布");
    }

    public Map<String, Object> deleteComment(Long userId, Long taskId, Long commentId) {
        Map<String, Object> task = loadTask(taskId);
        if (task == null) {
            return error("任务不存在");
        }
        if (!canAccess(userId, task)) {
            return error("无权操作该任务");
        }
        Map<String, Object> comment = loadComment(taskId, commentId);
        if (comment == null) {
            return error("评论不存在");
        }
        Long authorId = toLong(comment.get("user_id"));
        if (authorId != null && authorId.equals(userId)) {
            // own comment can always be removed
        } else if (!isAdmin(userId)) {
            return error("只能删除自己的评论");
        }
        try {
            jdbc.update("DELETE FROM ai_task_comment WHERE id = ? AND task_id = ?", commentId, taskId);
        } catch (Exception e) {
            logger.warn("Failed to delete task comment: {}", e.getMessage());
            return error("删除评论失败");
        }
        return commentResult(taskId, "评论已删除");
    }

    // ---------- data access ----------

    private Map<String, Object> loadTask(Long taskId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT t.task_id, t.title, t.status_id, COALESCE(s.status_name, '') AS status_name, "
                            + "COALESCE(ty.type_name, '') AS type_name, COALESCE(u.real_name, '') AS publisher, "
                            + "COALESCE(t.reciverlist, '') AS assignees, COALESCE(t.task_describe, '') AS description, "
                            + "t.star_time, t.end_time, t.publish_time, t.task_push_user_id "
                            + "FROM aoa_task_list t "
                            + "LEFT JOIN aoa_status_list s ON s.status_id = t.status_id "
                            + "LEFT JOIN aoa_type_list ty ON ty.type_id = t.type_id "
                            + "LEFT JOIN aoa_user u ON u.user_id = t.task_push_user_id "
                            + "WHERE t.task_id = ?",
                    taskId);
            return rows.isEmpty() ? null : rows.get(0);
        } catch (Exception e) {
            logger.warn("Failed to load task {}: {}", taskId, e.getMessage());
            return null;
        }
    }

    private boolean canAccess(Long userId, Map<String, Object> task) {
        Long publisherId = toLong(task.get("task_push_user_id"));
        if (publisherId != null && publisherId.equals(userId)) {
            return true;
        }
        try {
            Integer receivers = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM aoa_task_user WHERE task_id = ? AND task_recive_user_id = ?", Integer.class,
                    toLong(task.get("task_id")), userId);
            if (receivers != null && receivers > 0) {
                return true;
            }
        } catch (Exception e) {
            logger.warn("Failed to check task receiver: {}", e.getMessage());
        }
        return isAdmin(userId);
    }

    private boolean isAdmin(Long userId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT role_id FROM aoa_user WHERE user_id = ?", userId);
            if (rows.isEmpty()) {
                return false;
            }
            Long roleId = toLong(rows.get(0).get("role_id"));
            return roleId != null && roleId <= 4L;
        } catch (Exception e) {
            logger.warn("Failed to resolve user role: {}", e.getMessage());
            return false;
        }
    }

    private List<Map<String, Object>> listSubtasks(Long taskId) {
        List<Map<String, Object>> items = new ArrayList<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT st.id, st.title, st.done, st.sort_order, st.created_at, st.done_at, COALESCE(u.real_name, '') AS creator "
                            + "FROM ai_task_subtask st LEFT JOIN aoa_user u ON u.user_id = st.created_by "
                            + "WHERE st.task_id = ? ORDER BY st.sort_order ASC, st.id ASC",
                    taskId);
            for (Map<String, Object> row : rows) {
                items.add(OaToolSupport.map(
                        "id", toLong(row.get("id")),
                        "title", str(row.get("title")),
                        "done", toBool(row.get("done")),
                        "sortOrder", toInt(row.get("sort_order")),
                        "creator", str(row.get("creator")),
                        "createdAt", fmtDateTime(row.get("created_at")),
                        "doneAt", fmtDateTime(row.get("done_at"))));
            }
        } catch (Exception e) {
            logger.warn("Failed to load subtasks: {}", e.getMessage());
        }
        return items;
    }

    private int countSubtasks(Long taskId) {
        try {
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM ai_task_subtask WHERE task_id = ?", Integer.class, taskId);
            return count == null ? 0 : count;
        } catch (Exception e) {
            return 0;
        }
    }

    private int nextSortOrder(Long taskId) {
        try {
            Long max = jdbc.queryForObject("SELECT COALESCE(MAX(sort_order), 0) FROM ai_task_subtask WHERE task_id = ?", Long.class,
                    taskId);
            return max == null ? 1 : max.intValue() + 1;
        } catch (Exception e) {
            return 1;
        }
    }

    private Map<String, Object> loadSubtask(Long taskId, Long subtaskId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id, task_id, title, done FROM ai_task_subtask WHERE id = ? AND task_id = ?", subtaskId, taskId);
            return rows.isEmpty() ? null : rows.get(0);
        } catch (Exception e) {
            return null;
        }
    }

    private List<Map<String, Object>> listComments(Long taskId) {
        List<Map<String, Object>> items = new ArrayList<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT c.id, c.user_id, c.content, c.created_at, COALESCE(u.real_name, '') AS author "
                            + "FROM ai_task_comment c LEFT JOIN aoa_user u ON u.user_id = c.user_id "
                            + "WHERE c.task_id = ? ORDER BY c.id ASC LIMIT 100",
                    taskId);
            for (Map<String, Object> row : rows) {
                items.add(OaToolSupport.map(
                        "id", toLong(row.get("id")),
                        "userId", toLong(row.get("user_id")),
                        "author", str(row.get("author")),
                        "content", str(row.get("content")),
                        "createdAt", fmtDateTime(row.get("created_at"))));
            }
        } catch (Exception e) {
            logger.warn("Failed to load task comments: {}", e.getMessage());
        }
        return items;
    }

    private Map<String, Object> loadComment(Long taskId, Long commentId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id, task_id, user_id, content FROM ai_task_comment WHERE id = ? AND task_id = ?", commentId, taskId);
            return rows.isEmpty() ? null : rows.get(0);
        } catch (Exception e) {
            return null;
        }
    }

    private List<Map<String, Object>> listLogs(Long taskId) {
        List<Map<String, Object>> items = new ArrayList<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT logger_id, create_time, logger_ticking, username, logger_statusid FROM aoa_task_logger "
                            + "WHERE task_id = ? ORDER BY logger_id DESC LIMIT 30",
                    taskId);
            for (Map<String, Object> row : rows) {
                items.add(OaToolSupport.map(
                        "id", toLong(row.get("logger_id")),
                        "time", fmtDateTime(row.get("create_time")),
                        "action", str(row.get("logger_ticking")),
                        "username", str(row.get("username"))));
            }
        } catch (Exception e) {
            logger.warn("Failed to load task logs: {}", e.getMessage());
        }
        return items;
    }

    private Map<String, Object> progress(List<Map<String, Object>> subtasks) {
        int done = 0;
        for (Map<String, Object> subtask : subtasks) {
            if (Boolean.TRUE.equals(subtask.get("done"))) {
                done++;
            }
        }
        return OaToolSupport.map("total", subtasks.size(), "done", done);
    }

    private Map<String, Object> subtaskResult(Long taskId, String message, String generatedBy) {
        List<Map<String, Object>> subtasks = listSubtasks(taskId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("message", message);
        result.put("subtasks", subtasks);
        result.put("progress", progress(subtasks));
        if (generatedBy != null) {
            result.put("generatedBy", generatedBy);
        }
        return result;
    }

    private Map<String, Object> commentResult(Long taskId, String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("message", message);
        result.put("comments", listComments(taskId));
        return result;
    }

    // ---------- breakdown helpers ----------

    private List<String> parseSubtaskArray(String raw) {
        List<String> items = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return items;
        }
        int start = raw.indexOf('[');
        int end = raw.lastIndexOf(']');
        if (start < 0 || end <= start) {
            return items;
        }
        try {
            JSONArray array = JSON.parseArray(raw.substring(start, end + 1));
            if (array == null) {
                return items;
            }
            Set<String> seen = new LinkedHashSet<>();
            for (int i = 0; i < array.size() && items.size() < 5; i++) {
                Object value = array.get(i);
                String text = value == null ? "" : String.valueOf(value).trim();
                if (text.length() >= 2 && text.length() <= 100 && seen.add(text)) {
                    items.add(text);
                }
            }
        } catch (Exception e) {
            logger.warn("Failed to parse breakdown JSON: {}", e.getMessage());
        }
        return items;
    }

    private List<String> ruleBreakdown(String title, String description) {
        List<String> items = new ArrayList<>();
        String source = description == null ? "" : description.trim();
        if (!source.isEmpty()) {
            String[] parts = source.split("[\\n；;。]+");
            for (String part : parts) {
                String text = part.trim();
                if (text.length() >= 2 && text.length() <= 60) {
                    items.add(text);
                }
                if (items.size() >= 4) {
                    break;
                }
            }
        }
        if (items.isEmpty()) {
            String subject = title == null || title.trim().isEmpty() ? "任务" : title.trim();
            items.add("梳理「" + subject + "」的需求与交付标准");
            items.add("收集所需资料与数据");
            items.add("执行并产出初稿");
            items.add("自查后提交成果");
        }
        return items;
    }

    // ---------- shared helpers ----------

    private Map<String, Object> error(String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", false);
        result.put("message", message);
        return result;
    }

    private Map<String, Object> message(String role, String content) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", role);
        message.put("content", content);
        return message;
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (Exception e) {
            return null;
        }
    }

    private int toInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private boolean toBool(Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue() != 0;
        }
        if (value instanceof String) {
            String text = ((String) value).trim();
            return "1".equals(text) || "true".equalsIgnoreCase(text);
        }
        return false;
    }

    private String fmtDateTime(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime().format(DATETIME);
        }
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).format(DATETIME);
        }
        if (value instanceof java.sql.Date) {
            return ((java.sql.Date) value).toLocalDate().atStartOfDay().format(DATETIME);
        }
        if (value instanceof java.util.Date) {
            return Instant.ofEpochMilli(((java.util.Date) value).getTime()).atZone(OaToolSupport.ZONE).toLocalDateTime()
                    .format(DATETIME);
        }
        String s = String.valueOf(value).trim();
        return s.length() > 16 ? s.substring(0, 16) : s;
    }
}
