package cn.gson.oasys.ai.service;

import java.sql.Timestamp;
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

/**
 * Company announcements: managers publish notices to everyone, selected
 * departments or selected colleagues; recipients see them in the announcement
 * page and message center (pushed to open browsers through SSE), and the
 * publisher can review read/unread statistics.
 */
@Service
public class AnnouncementService {

    private static final Logger logger = LoggerFactory.getLogger(AnnouncementService.class);
    public static final int MAX_TITLE_LENGTH = 100;
    public static final int MAX_CONTENT_LENGTH = 2000;
    private static final long NOTICE_TYPE_ANNOUNCEMENT = 10L;
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired(required = false)
    private OperationLogService operationLogService;

    public Map<String, Object> targets(Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限发布公告");
            return result;
        }
        List<Map<String, Object>> depts = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT d.dept_id, d.dept_name, "
                        + "(SELECT COUNT(*) FROM aoa_user u WHERE u.dept_id = d.dept_id AND (u.is_lock IS NULL OR u.is_lock = 0)) AS user_count "
                        + "FROM aoa_dept d ORDER BY d.dept_id")) {
            Map<String, Object> dept = new LinkedHashMap<>();
            dept.put("id", toLong(row.get("dept_id")));
            dept.put("name", str(row.get("dept_name")));
            dept.put("userCount", toLong(row.get("user_count")));
            depts.add(dept);
        }
        List<Map<String, Object>> users = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT u.user_id, u.real_name, COALESCE(d.dept_name, '') AS dept_name, COALESCE(p.name, '') AS position_name "
                        + "FROM aoa_user u LEFT JOIN aoa_dept d ON d.dept_id = u.dept_id "
                        + "LEFT JOIN aoa_position p ON p.position_id = u.position_id "
                        + "WHERE u.is_lock IS NULL OR u.is_lock = 0 ORDER BY u.dept_id, u.user_id")) {
            Map<String, Object> user = new LinkedHashMap<>();
            user.put("id", toLong(row.get("user_id")));
            user.put("name", str(row.get("real_name")));
            user.put("dept", str(row.get("dept_name")));
            user.put("position", str(row.get("position_name")));
            users.add(user);
        }
        result.put("success", true);
        result.put("depts", depts);
        result.put("users", users);
        return result;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> publish(Long userId, Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限发布公告");
            return result;
        }
        Map<String, Object> payload = body == null ? new LinkedHashMap<>() : body;
        String title = str(payload.get("title")).trim();
        String content = str(payload.get("content")).trim();
        if (title.isEmpty()) {
            result.put("success", false);
            result.put("message", "请填写公告标题");
            return result;
        }
        if (title.length() > MAX_TITLE_LENGTH) {
            result.put("success", false);
            result.put("message", "公告标题不能超过 " + MAX_TITLE_LENGTH + " 个字");
            return result;
        }
        if (content.isEmpty()) {
            result.put("success", false);
            result.put("message", "请填写公告正文");
            return result;
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            result.put("success", false);
            result.put("message", "公告正文不能超过 " + MAX_CONTENT_LENGTH + " 个字");
            return result;
        }
        String priority = normalizePriority(payload.get("priority"));
        String targetType = normalizeTargetType(payload.get("targetType"));
        boolean top = Boolean.TRUE.equals(payload.get("top")) || "true".equalsIgnoreCase(str(payload.get("top")));

        List<Long> targetIds = new ArrayList<>();
        Object rawIds = payload.get("targetIds");
        if (rawIds instanceof List) {
            for (Object item : (List<?>) rawIds) {
                Long id = toLong(item);
                if (id != null) {
                    targetIds.add(id);
                }
            }
        }
        List<Long> recipients = new ArrayList<>();
        String targetDesc;
        if ("all".equals(targetType)) {
            targetDesc = "全员";
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT user_id FROM aoa_user WHERE is_lock IS NULL OR is_lock = 0")) {
                Long id = toLong(row.get("user_id"));
                if (id != null) {
                    recipients.add(id);
                }
            }
        } else if ("dept".equals(targetType)) {
            if (targetIds.isEmpty()) {
                result.put("success", false);
                result.put("message", "请选择要推送的部门");
                return result;
            }
            List<String> deptNames = new ArrayList<>();
            for (Long deptId : targetIds) {
                List<Map<String, Object>> rows = jdbc.queryForList(
                        "SELECT dept_name FROM aoa_dept WHERE dept_id = ?", deptId);
                if (rows.isEmpty()) {
                    continue;
                }
                deptNames.add(str(rows.get(0).get("dept_name")));
                for (Map<String, Object> row : jdbc.queryForList(
                        "SELECT user_id FROM aoa_user WHERE dept_id = ? AND (is_lock IS NULL OR is_lock = 0)", deptId)) {
                    Long id = toLong(row.get("user_id"));
                    if (id != null) {
                        recipients.add(id);
                    }
                }
            }
            if (deptNames.isEmpty()) {
                result.put("success", false);
                result.put("message", "所选部门不存在");
                return result;
            }
            targetDesc = "部门：" + String.join("、", deptNames);
        } else {
            if (targetIds.isEmpty()) {
                result.put("success", false);
                result.put("message", "请选择要推送的成员");
                return result;
            }
            List<String> names = new ArrayList<>();
            for (Long targetId : targetIds) {
                List<Map<String, Object>> rows = jdbc.queryForList(
                        "SELECT real_name FROM aoa_user WHERE user_id = ? AND (is_lock IS NULL OR is_lock = 0)", targetId);
                if (rows.isEmpty()) {
                    continue;
                }
                names.add(str(rows.get(0).get("real_name")));
                recipients.add(targetId);
            }
            if (recipients.isEmpty()) {
                result.put("success", false);
                result.put("message", "所选成员不存在或已冻结");
                return result;
            }
            targetDesc = names.size() <= 3 ? "成员：" + String.join("、", names) : "指定成员 " + names.size() + " 人";
        }
        Set<Long> unique = new LinkedHashSet<>(recipients);
        recipients = new ArrayList<>(unique);
        if (recipients.isEmpty()) {
            result.put("success", false);
            result.put("message", "没有符合条件的接收人");
            return result;
        }
        long statusId = "urgent".equals(priority) ? 16L : ("important".equals(priority) ? 15L : 14L);
        jdbc.update("INSERT INTO aoa_notice_list (title, content, notice_time, modify_time, user_id, status_id, type_id, is_top) "
                + "VALUES (?, ?, NOW(), NOW(), ?, ?, ?, ?)",
                title, content, userId, statusId, NOTICE_TYPE_ANNOUNCEMENT, top ? 1 : 0);
        Long noticeId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        for (Long recipientId : recipients) {
            jdbc.update("INSERT INTO aoa_notice_user_relation (relatin_notice_id, relatin_user_id, is_read) VALUES (?, ?, 0)",
                    noticeId, recipientId);
        }
        jdbc.update("INSERT INTO ai_announcement (notice_id, publisher_id, target_type, target_desc, priority, created_at) "
                + "VALUES (?, ?, ?, ?, ?, NOW())",
                noticeId, userId, targetType, truncate(targetDesc, 250), priority);
        Long announcementId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        if (operationLogService != null) {
            operationLogService.record(userId, "通知公告", "发布公告", title,
                    "推送 " + recipients.size() + " 人 · " + priorityLabel(priority) + " · " + targetDesc);
        }
        result.put("success", true);
        result.put("id", announcementId);
        result.put("noticeId", noticeId);
        result.put("recipients", recipients.size());
        result.put("targetDesc", targetDesc);
        result.put("message", "公告已发布，已推送给 " + recipients.size() + " 人");
        return result;
    }

    public Map<String, Object> list(Long userId, String keyword) {
        Map<String, Object> result = new LinkedHashMap<>();
        boolean manager = isManager(userId);
        String kw = keyword == null ? "" : keyword.trim();
        String like = "%" + kw + "%";
        List<Map<String, Object>> rows;
        if (manager) {
            rows = jdbc.queryForList(
                    "SELECT a.id, a.notice_id, a.publisher_id, a.target_type, a.target_desc, a.priority, a.created_at, "
                            + "n.title, n.content, n.is_top, n.notice_time, COALESCE(u.real_name, '') AS publisher_name, "
                            + "COALESCE(r.is_read, 0) AS is_read, r.relatin_id AS relatin_id, "
                            + "(SELECT COUNT(*) FROM aoa_notice_user_relation x WHERE x.relatin_notice_id = a.notice_id) AS target_count, "
                            + "(SELECT COUNT(*) FROM aoa_notice_user_relation x WHERE x.relatin_notice_id = a.notice_id AND x.is_read = 1) AS read_count "
                            + "FROM ai_announcement a JOIN aoa_notice_list n ON n.notice_id = a.notice_id "
                            + "LEFT JOIN aoa_user u ON u.user_id = a.publisher_id "
                            + "LEFT JOIN aoa_notice_user_relation r ON r.relatin_notice_id = a.notice_id AND r.relatin_user_id = ? "
                            + "WHERE (? = '' OR n.title LIKE ? OR n.content LIKE ?) "
                            + "ORDER BY n.is_top DESC, n.notice_time DESC, a.id DESC LIMIT 100",
                    userId, kw, like, like);
        } else {
            rows = jdbc.queryForList(
                    "SELECT a.id, a.notice_id, a.publisher_id, a.target_type, a.target_desc, a.priority, a.created_at, "
                            + "n.title, n.content, n.is_top, n.notice_time, COALESCE(u.real_name, '') AS publisher_name, "
                            + "r.is_read AS is_read, r.relatin_id AS relatin_id "
                            + "FROM ai_announcement a JOIN aoa_notice_list n ON n.notice_id = a.notice_id "
                            + "JOIN aoa_notice_user_relation r ON r.relatin_notice_id = a.notice_id AND r.relatin_user_id = ? "
                            + "LEFT JOIN aoa_user u ON u.user_id = a.publisher_id "
                            + "WHERE (? = '' OR n.title LIKE ? OR n.content LIKE ?) "
                            + "ORDER BY n.is_top DESC, n.notice_time DESC, a.id DESC LIMIT 100",
                    userId, kw, like, like);
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            items.add(mapItem(row, manager, userId));
        }
        result.put("success", true);
        result.put("items", items);
        result.put("total", items.size());
        result.put("canPublish", manager);
        return result;
    }

    public Map<String, Object> detail(Long userId, Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT a.id, a.notice_id, a.publisher_id, a.target_type, a.target_desc, a.priority, a.created_at, "
                        + "n.title, n.content, n.is_top, n.notice_time, COALESCE(u.real_name, '') AS publisher_name "
                        + "FROM ai_announcement a JOIN aoa_notice_list n ON n.notice_id = a.notice_id "
                        + "LEFT JOIN aoa_user u ON u.user_id = a.publisher_id WHERE a.id = ?",
                id);
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "公告不存在或已删除");
            return result;
        }
        Map<String, Object> row = rows.get(0);
        Long publisherId = toLong(row.get("publisher_id"));
        if (!isManager(userId) && (publisherId == null || !publisherId.equals(userId))) {
            result.put("success", false);
            result.put("message", "仅公告发布人或管理员可以查看已读统计");
            return result;
        }
        Map<String, Object> announcement = mapItem(row, true, userId);
        Long noticeId = toLong(row.get("notice_id"));
        List<Map<String, Object>> readers = new ArrayList<>();
        List<Map<String, Object>> unreaders = new ArrayList<>();
        for (Map<String, Object> rel : jdbc.queryForList(
                "SELECT r.relatin_user_id, COALESCE(u.real_name, '') AS real_name, COALESCE(d.dept_name, '') AS dept_name, r.is_read "
                        + "FROM aoa_notice_user_relation r LEFT JOIN aoa_user u ON u.user_id = r.relatin_user_id "
                        + "LEFT JOIN aoa_dept d ON d.dept_id = u.dept_id "
                        + "WHERE r.relatin_notice_id = ? ORDER BY r.is_read ASC, u.real_name ASC",
                noticeId)) {
            Map<String, Object> person = new LinkedHashMap<>();
            person.put("userId", toLong(rel.get("relatin_user_id")));
            person.put("name", str(rel.get("real_name")));
            person.put("dept", str(rel.get("dept_name")));
            person.put("read", toLong(rel.get("is_read")) == 1L);
            if (Boolean.TRUE.equals(person.get("read"))) {
                readers.add(person);
            } else {
                unreaders.add(person);
            }
        }
        int total = readers.size() + unreaders.size();
        result.put("success", true);
        result.put("announcement", announcement);
        result.put("readers", readers);
        result.put("unreaders", unreaders);
        result.put("readCount", readers.size());
        result.put("targetCount", total);
        result.put("readRate", total > 0 ? (int) Math.round(readers.size() * 100.0 / total) : 0);
        return result;
    }

    public Map<String, Object> delete(Long userId, Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT a.id, a.notice_id, a.publisher_id, n.title FROM ai_announcement a "
                        + "JOIN aoa_notice_list n ON n.notice_id = a.notice_id WHERE a.id = ?",
                id);
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "公告不存在或已删除");
            return result;
        }
        Map<String, Object> row = rows.get(0);
        Long publisherId = toLong(row.get("publisher_id"));
        if (!isManager(userId) && (publisherId == null || !publisherId.equals(userId))) {
            result.put("success", false);
            result.put("message", "仅公告发布人或管理员可以删除公告");
            return result;
        }
        Long noticeId = toLong(row.get("notice_id"));
        jdbc.update("DELETE FROM aoa_notice_user_relation WHERE relatin_notice_id = ?", noticeId);
        jdbc.update("DELETE FROM ai_announcement WHERE id = ?", id);
        jdbc.update("DELETE FROM aoa_notice_list WHERE notice_id = ?", noticeId);
        if (operationLogService != null) {
            operationLogService.record(userId, "通知公告", "删除公告", str(row.get("title")), "公告 #" + id);
        }
        result.put("success", true);
        result.put("message", "公告已删除");
        return result;
    }

    private Map<String, Object> mapItem(Map<String, Object> row, boolean manager, Long userId) {
        Map<String, Object> item = new LinkedHashMap<>();
        Long publisherId = toLong(row.get("publisher_id"));
        Long noticeId = toLong(row.get("notice_id"));
        String priority = str(row.get("priority"));
        item.put("id", toLong(row.get("id")));
        item.put("noticeId", noticeId);
        item.put("title", str(row.get("title")));
        item.put("content", str(row.get("content")));
        item.put("publisherId", publisherId);
        item.put("publisher", str(row.get("publisher_name")));
        item.put("targetType", str(row.get("target_type")));
        item.put("targetDesc", str(row.get("target_desc")));
        item.put("priority", priority);
        item.put("priorityLabel", priorityLabel(priority));
        Long top = toLong(row.get("is_top"));
        Long isRead = toLong(row.get("is_read"));
        item.put("top", top != null && top == 1L);
        item.put("noticeTime", fmt(row.get("notice_time")));
        item.put("createdAt", fmt(row.get("created_at")));
        item.put("read", isRead != null && isRead == 1L);
        item.put("recipient", row.get("relatin_id") != null);
        item.put("canManage", manager || (publisherId != null && publisherId.equals(userId)));
        if (manager) {
            Long targetValue = toLong(row.get("target_count"));
            Long readValue = toLong(row.get("read_count"));
            long targetCount = targetValue == null ? 0 : targetValue;
            long readCount = readValue == null ? 0 : readValue;
            item.put("targetCount", targetCount);
            item.put("readCount", readCount);
            item.put("readRate", targetCount > 0 ? (int) Math.round(readCount * 100.0 / targetCount) : 0);
        }
        return item;
    }

    private boolean isManager(Long userId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT role_id FROM aoa_user WHERE user_id = ?", userId);
            if (rows.isEmpty()) {
                return false;
            }
            Long roleId = toLong(rows.get(0).get("role_id"));
            return roleId != null && roleId <= 4L;
        } catch (Exception e) {
            logger.debug("Failed to check manager role for user {}: {}", userId, e.getMessage());
            return false;
        }
    }

    private String normalizePriority(Object value) {
        String text = str(value).trim().toLowerCase();
        if ("urgent".equals(text) || "紧急".equals(text)) {
            return "urgent";
        }
        if ("important".equals(text) || "重要".equals(text)) {
            return "important";
        }
        return "normal";
    }

    private String normalizeTargetType(Object value) {
        String text = str(value).trim().toLowerCase();
        if ("dept".equals(text) || "users".equals(text)) {
            return text;
        }
        return "all";
    }

    private String priorityLabel(String priority) {
        if ("urgent".equals(priority)) {
            return "紧急";
        }
        if ("important".equals(priority)) {
            return "重要";
        }
        return "一般";
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() > max ? value.substring(0, max) : value;
    }

    private String fmt(Object value) {
        LocalDateTime time = null;
        if (value instanceof LocalDateTime) {
            time = (LocalDateTime) value;
        } else if (value instanceof Timestamp) {
            time = ((Timestamp) value).toLocalDateTime();
        } else if (value instanceof java.util.Date) {
            time = new Timestamp(((java.util.Date) value).getTime()).toLocalDateTime();
        }
        return time == null ? "" : time.format(DT);
    }

    private Long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value instanceof Boolean) {
            return ((Boolean) value) ? 1L : 0L;
        }
        try {
            return value == null ? null : Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
