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

import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * Approval discussion: comments under an approval process, visible to the
 * applicant, reviewers, workflow assignees and administrators. New comments
 * notify the other participants through the notice center.
 */
@Service
public class ProcessCommentService {

    private static final Logger logger = LoggerFactory.getLogger(ProcessCommentService.class);
    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int MAX_COMMENT_LENGTH = 500;

    @Autowired
    private JdbcTemplate jdbc;

    public Map<String, Object> list(Long userId, Long processId) {
        Map<String, Object> process = loadProcess(processId);
        if (process == null) {
            return error("流程不存在");
        }
        if (!canAccess(userId, processId, process)) {
            return error("无权查看该流程讨论");
        }
        return commentResult(processId, null, userId);
    }

    public Map<String, Object> add(Long userId, Long processId, String content) {
        Map<String, Object> process = loadProcess(processId);
        if (process == null) {
            return error("流程不存在");
        }
        if (!canAccess(userId, processId, process)) {
            return error("无权评论该流程");
        }
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            return error("请填写评论内容");
        }
        if (text.length() > MAX_COMMENT_LENGTH) {
            return error("评论不能超过 " + MAX_COMMENT_LENGTH + " 个字");
        }
        try {
            jdbc.update("INSERT INTO ai_process_comment (process_id, user_id, content, created_at) VALUES (?, ?, ?, NOW())",
                    processId, userId, text);
        } catch (Exception e) {
            logger.warn("Failed to add process comment: {}", e.getMessage());
            return error("发布评论失败");
        }
        notifyParticipants(userId, processId, process, text);
        return commentResult(processId, "评论已发布", userId);
    }

    public Map<String, Object> delete(Long userId, Long processId, Long commentId) {
        Map<String, Object> process = loadProcess(processId);
        if (process == null) {
            return error("流程不存在");
        }
        if (!canAccess(userId, processId, process)) {
            return error("无权操作该流程");
        }
        Map<String, Object> comment = loadComment(processId, commentId);
        if (comment == null) {
            return error("评论不存在");
        }
        Long authorId = toLong(comment.get("user_id"));
        if ((authorId == null || !authorId.equals(userId)) && !isAdmin(userId)) {
            return error("只能删除自己的评论");
        }
        try {
            jdbc.update("DELETE FROM ai_process_comment WHERE id = ? AND process_id = ?", commentId, processId);
        } catch (Exception e) {
            logger.warn("Failed to delete process comment: {}", e.getMessage());
            return error("删除评论失败");
        }
        return commentResult(processId, "评论已删除", userId);
    }

    // ---------- data access ----------

    private Map<String, Object> loadProcess(Long processId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT process_id, process_name, process_user_id, status_id FROM aoa_process_list WHERE process_id = ?",
                    processId);
            return rows.isEmpty() ? null : rows.get(0);
        } catch (Exception e) {
            logger.warn("Failed to load process {}: {}", processId, e.getMessage());
            return null;
        }
    }

    private boolean canAccess(Long userId, Long processId, Map<String, Object> process) {
        Long applicantId = toLong(process.get("process_user_id"));
        if (applicantId != null && applicantId.equals(userId)) {
            return true;
        }
        if (isAdmin(userId)) {
            return true;
        }
        try {
            Integer reviewer = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM aoa_reviewed WHERE pro_id = ? AND user_id = ? AND COALESCE(del, 0) = 0", Integer.class,
                    processId, userId);
            if (reviewer != null && reviewer > 0) {
                return true;
            }
        } catch (Exception e) {
            logger.warn("Failed to check process reviewer: {}", e.getMessage());
        }
        try {
            Integer assignee = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ai_workflow_task WHERE process_id = ? AND assignee_id = ?", Integer.class, processId,
                    userId);
            return assignee != null && assignee > 0;
        } catch (Exception e) {
            logger.warn("Failed to check workflow assignee: {}", e.getMessage());
            return false;
        }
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

    private List<Map<String, Object>> listComments(Long processId) {
        List<Map<String, Object>> items = new ArrayList<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT c.id, c.user_id, c.content, c.created_at, COALESCE(u.real_name, '') AS author "
                            + "FROM ai_process_comment c LEFT JOIN aoa_user u ON u.user_id = c.user_id "
                            + "WHERE c.process_id = ? ORDER BY c.id ASC LIMIT 200",
                    processId);
            for (Map<String, Object> row : rows) {
                items.add(OaToolSupport.map(
                        "id", toLong(row.get("id")),
                        "userId", toLong(row.get("user_id")),
                        "author", str(row.get("author")),
                        "content", str(row.get("content")),
                        "createdAt", fmtDateTime(row.get("created_at"))));
            }
        } catch (Exception e) {
            logger.warn("Failed to load process comments: {}", e.getMessage());
        }
        return items;
    }

    private Map<String, Object> loadComment(Long processId, Long commentId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id, process_id, user_id, content FROM ai_process_comment WHERE id = ? AND process_id = ?", commentId,
                    processId);
            return rows.isEmpty() ? null : rows.get(0);
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, Object> commentResult(Long processId, String message, Long userId) {
        List<Map<String, Object>> comments = listComments(processId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        if (message != null) {
            result.put("message", message);
        }
        result.put("comments", comments);
        result.put("total", comments.size());
        result.put("canManage", isAdmin(userId));
        return result;
    }

    private void notifyParticipants(Long userId, Long processId, Map<String, Object> process, String content) {
        try {
            Set<Long> recipients = new LinkedHashSet<>();
            Long applicantId = toLong(process.get("process_user_id"));
            if (applicantId != null && !applicantId.equals(userId)) {
                recipients.add(applicantId);
            }
            List<Map<String, Object>> reviewers = jdbc.queryForList(
                    "SELECT DISTINCT user_id FROM aoa_reviewed WHERE pro_id = ? AND COALESCE(del, 0) = 0", processId);
            for (Map<String, Object> row : reviewers) {
                Long reviewerId = toLong(row.get("user_id"));
                if (reviewerId != null && !reviewerId.equals(userId)) {
                    recipients.add(reviewerId);
                }
            }
            if (recipients.isEmpty()) {
                return;
            }
            String processName = str(process.get("process_name"));
            String commenter = userName(userId);
            String snippet = content.length() > 80 ? content.substring(0, 80) + "…" : content;
            String title = "【审批讨论】" + processName;
            String noticeContent = commenter + " 在「" + processName + "」下评论：" + snippet;
            jdbc.update(
                    "INSERT INTO aoa_notice_list (title, content, notice_time, modify_time, user_id, status_id, type_id, is_top) "
                            + "VALUES (?, ?, NOW(), NOW(), ?, 1, 15, 0)",
                    title, noticeContent, userId);
            Long noticeId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            if (noticeId == null) {
                return;
            }
            for (Long recipient : recipients) {
                jdbc.update(
                        "INSERT INTO aoa_notice_user_relation (relatin_notice_id, relatin_user_id, is_read) VALUES (?, ?, 0)",
                        noticeId, recipient);
            }
        } catch (Exception e) {
            logger.warn("Failed to notify process comment participants: {}", e.getMessage());
        }
    }

    private String userName(Long userId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT real_name FROM aoa_user WHERE user_id = ?", userId);
            if (!rows.isEmpty()) {
                return str(rows.get(0).get("real_name"));
            }
        } catch (Exception e) {
            logger.warn("Failed to resolve user name: {}", e.getMessage());
        }
        return "";
    }

    // ---------- shared helpers ----------

    private Map<String, Object> error(String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", false);
        result.put("message", message);
        return result;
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
        String text = String.valueOf(value).trim();
        return text.length() > 16 ? text.substring(0, 16) : text;
    }
}
