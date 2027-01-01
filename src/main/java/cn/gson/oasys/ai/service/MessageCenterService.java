package cn.gson.oasys.ai.service;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.tool.OaToolSupport;
import cn.gson.oasys.ai.tool.PendingApprovalTool;
import cn.gson.oasys.ai.tool.TaskQueryTool;
import cn.gson.oasys.ai.tool.ToolContext;
import cn.gson.oasys.ai.tool.ToolResult;

/**
 * Unified message center: inbox messages, todo workbench and done archive.
 * Aggregates notices, pending approvals, tasks, schedules, meetings and
 * processed approvals into a single user-centric view.
 */
@Service
public class MessageCenterService {

    private static final Logger logger = LoggerFactory.getLogger(MessageCenterService.class);
    private static final int MAX_PAGE_SIZE = 50;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private OaToolSupport support;

    @Autowired
    private PendingApprovalTool pendingApprovalTool;

    @Autowired
    private TaskQueryTool taskQueryTool;

    // ---------- classification helpers ----------

    public static String classifyNotice(Long typeId, String title, String content) {
        String t = title == null ? "" : title.trim();
        String c = content == null ? "" : content;
        String text = t + " " + c;
        if (t.startsWith("【会议") || text.contains("会议邀请") || text.contains("会议取消")) {
            return "meeting";
        }
        if (t.startsWith("【补卡")) {
            return "attendance";
        }
        if (t.startsWith("【抄送】")) {
            return "cc";
        }
        if (t.startsWith("【AI 助理】") || t.startsWith("【AI助理】")) {
            return "system";
        }
        if (t.startsWith("【待审批】") || t.startsWith("【审批") || t.startsWith("【流程") || t.startsWith("【超时")
                || t.startsWith("【转办】") || t.startsWith("【加签】") || t.startsWith("【委托】")) {
            return "approval";
        }
        if (t.contains("任务")) {
            return "task";
        }
        if (t.contains("审批") || t.contains("流程") || t.contains("申请") || t.contains("催办") || t.contains("转办")
                || t.contains("加签") || t.contains("驳回") || t.contains("撤回") || t.contains("委托")) {
            return "approval";
        }
        if (typeId != null && typeId == 15L) {
            return "approval";
        }
        if (typeId != null && (typeId == 10L || typeId == 11L || typeId == 12L)) {
            return "notice";
        }
        return "system";
    }

    public static String categoryLabel(String category) {
        switch (category == null ? "" : category) {
            case "approval":
                return "审批";
            case "cc":
                return "抄送";
            case "task":
                return "任务";
            case "meeting":
                return "会议";
            case "attendance":
                return "补卡";
            case "notice":
                return "公告";
            case "system":
                return "系统";
            default:
                return "消息";
        }
    }

    public static String routeForCategory(String category) {
        switch (category == null ? "" : category) {
            case "approval":
            case "cc":
                return "/approvals";
            case "task":
                return "/tasks";
            case "meeting":
                return "/meetings";
            case "attendance":
                return "/attendance";
            default:
                return "/messages";
        }
    }

    public static boolean isUrgent(String urgency) {
        if (urgency == null) {
            return false;
        }
        return urgency.contains("紧急") || urgency.contains("加急") || urgency.contains("特急") || urgency.contains("重要");
    }

    public static String reviewStatusLabel(Long statusId) {
        if (statusId == null) {
            return "已处理";
        }
        if (statusId == 25L) {
            return "已批准";
        }
        if (statusId == 26L) {
            return "未通过";
        }
        if (statusId == 32L) {
            return "已关闭";
        }
        return "已处理";
    }

    public static String reviewStatusTone(Long statusId) {
        if (statusId == null) {
            return "gray";
        }
        if (statusId == 25L) {
            return "green";
        }
        if (statusId == 26L) {
            return "red";
        }
        return "gray";
    }

    public static String processStatusTone(Long statusId) {
        if (statusId == null) {
            return "gray";
        }
        if (statusId == 25L) {
            return "green";
        }
        if (statusId == 26L) {
            return "red";
        }
        if (statusId == 23L) {
            return "yellow";
        }
        if (statusId == 24L || statusId == 31L) {
            return "blue";
        }
        return "gray";
    }

    public static String normalizeFolder(String folder) {
        String value = folder == null ? "" : folder.trim().toLowerCase();
        if ("starred".equals(value) || "archived".equals(value) || "trash".equals(value)) {
            return value;
        }
        return "inbox";
    }

    public static String normalizeType(String type) {
        String value = type == null ? "" : type.trim().toLowerCase();
        if ("approval".equals(value) || "cc".equals(value) || "task".equals(value) || "meeting".equals(value)
                || "notice".equals(value) || "system".equals(value) || "attendance".equals(value)) {
            return value;
        }
        return "all";
    }

    public static String normalizeRead(String read) {
        String value = read == null ? "" : read.trim().toLowerCase();
        if ("unread".equals(value) || "read".equals(value)) {
            return value;
        }
        return "all";
    }

    public static String normalizeTodoType(String type) {
        String value = type == null ? "" : type.trim().toLowerCase();
        if ("approval".equals(value) || "task".equals(value) || "schedule".equals(value) || "meeting".equals(value)
                || "attendance".equals(value)) {
            return value;
        }
        return "all";
    }

    public static String normalizeDoneType(String type) {
        String value = type == null ? "" : type.trim().toLowerCase();
        if ("approved".equals(value) || "mine".equals(value) || "task".equals(value)) {
            return value;
        }
        return "all";
    }

    public static String normalizeAction(String action) {
        String value = action == null ? "" : action.trim().toLowerCase();
        switch (value) {
            case "read":
            case "unread":
            case "star":
            case "unstar":
            case "archive":
            case "unarchive":
            case "delete":
            case "restore":
                return value;
            default:
                return null;
        }
    }

    public static <T> List<T> slice(List<T> list, int page, int size) {
        int from = Math.max(0, (page - 1) * size);
        if (from >= list.size()) {
            return new ArrayList<>();
        }
        return new ArrayList<>(list.subList(from, Math.min(list.size(), from + size)));
    }

    public static Comparator<Map<String, Object>> todoComparator(String sort) {
        if ("time".equalsIgnoreCase(sort)) {
            return (a, b) -> str(b.get("time")).compareTo(str(a.get("time")));
        }
        return (a, b) -> {
            boolean ao = Boolean.TRUE.equals(a.get("overdue"));
            boolean bo = Boolean.TRUE.equals(b.get("overdue"));
            if (ao != bo) {
                return ao ? -1 : 1;
            }
            String ad = str(a.get("dueTime"));
            if (ad.isEmpty()) {
                ad = "9999-12-31 23:59:59";
            }
            String bd = str(b.get("dueTime"));
            if (bd.isEmpty()) {
                bd = "9999-12-31 23:59:59";
            }
            int cmp = ad.compareTo(bd);
            if (cmp != 0) {
                return cmp;
            }
            return str(b.get("time")).compareTo(str(a.get("time")));
        };
    }

    // ---------- summary ----------

    @SuppressWarnings("unchecked")
    public Map<String, Object> summary(Long userId) {
        Map<String, Object> messages = messages(userId, "inbox", "all", "all", "", "", "", 1, 1);
        Map<String, Object> todo = todo(userId, "all", "", false, "due", 1, 1);
        Map<String, Object> done = done(userId, "all", "", "", "", "", 1, 1);
        Map<String, Object> msgCounts = (Map<String, Object>) messages.get("counts");
        Map<String, Object> todoCounts = (Map<String, Object>) todo.get("counts");
        Map<String, Object> doneCounts = (Map<String, Object>) done.get("counts");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("messages", msgCounts);
        result.put("todo", todoCounts);
        result.put("done", doneCounts);
        result.put("unreadMessages", msgCounts.get("unread"));
        result.put("pendingTodo", todoCounts.get("actionable"));
        return result;
    }

    // ---------- messages ----------

    public Map<String, Object> messages(Long userId, String folder, String type, String read, String keyword, String from,
            String to, int page, int size) {
        String folderNorm = normalizeFolder(folder);
        String typeNorm = normalizeType(type);
        String readNorm = normalizeRead(read);
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(MAX_PAGE_SIZE, size));
        StringBuilder sql = new StringBuilder(
                "SELECT n.notice_id, n.title, n.content, n.modify_time, n.notice_time, n.is_top, n.type_id, n.status_id, n.user_id, "
                        + "u.is_read, su.real_name AS sender_name, COALESCE(ms.starred, 0) AS starred, "
                        + "COALESCE(ms.archived, 0) AS archived, COALESCE(ms.deleted, 0) AS deleted "
                        + "FROM aoa_notice_list n JOIN aoa_notice_user_relation u ON n.notice_id = u.relatin_notice_id AND u.relatin_user_id = ? "
                        + "LEFT JOIN aoa_user su ON su.user_id = n.user_id "
                        + "LEFT JOIN ai_message_state ms ON ms.notice_id = n.notice_id AND ms.user_id = ? WHERE 1=1 ");
        List<Object> args = new ArrayList<>();
        args.add(userId);
        args.add(userId);
        if (keyword != null && !keyword.trim().isEmpty()) {
            String like = "%" + keyword.trim() + "%";
            sql.append("AND (n.title LIKE ? OR n.content LIKE ?) ");
            args.add(like);
            args.add(like);
        }
        if (from != null && !from.trim().isEmpty()) {
            sql.append("AND COALESCE(n.modify_time, n.notice_time) >= ? ");
            args.add(from.trim() + " 00:00:00");
        }
        if (to != null && !to.trim().isEmpty()) {
            sql.append("AND COALESCE(n.modify_time, n.notice_time) <= ? ");
            args.add(to.trim() + " 23:59:59");
        }
        sql.append("ORDER BY n.is_top DESC, COALESCE(n.modify_time, n.notice_time) DESC, n.notice_id DESC");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());

        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("all", 0);
        counts.put("unread", 0);
        counts.put("approval", 0);
        counts.put("cc", 0);
        counts.put("task", 0);
        counts.put("meeting", 0);
        counts.put("attendance", 0);
        counts.put("notice", 0);
        counts.put("system", 0);
        counts.put("starred", 0);
        counts.put("archived", 0);
        counts.put("trash", 0);

        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = messageItem(row);
            boolean deleted = Boolean.TRUE.equals(item.get("deleted"));
            boolean archived = Boolean.TRUE.equals(item.get("archived"));
            boolean starred = Boolean.TRUE.equals(item.get("starred"));
            boolean isRead = Boolean.TRUE.equals(item.get("read"));
            if (deleted) {
                counts.merge("trash", 1, Integer::sum);
            } else {
                if (archived) {
                    counts.merge("archived", 1, Integer::sum);
                } else {
                    counts.merge("all", 1, Integer::sum);
                    if (!isRead) {
                        counts.merge("unread", 1, Integer::sum);
                    }
                    counts.merge(String.valueOf(item.get("type")), 1, Integer::sum);
                }
                if (starred) {
                    counts.merge("starred", 1, Integer::sum);
                }
            }
            boolean folderMatch;
            if ("trash".equals(folderNorm)) {
                folderMatch = deleted;
            } else if ("starred".equals(folderNorm)) {
                folderMatch = !deleted && starred;
            } else if ("archived".equals(folderNorm)) {
                folderMatch = !deleted && archived;
            } else {
                folderMatch = !deleted && !archived;
            }
            if (!folderMatch) {
                continue;
            }
            if (!"all".equals(typeNorm) && !typeNorm.equals(item.get("type"))) {
                continue;
            }
            if ("unread".equals(readNorm) && isRead) {
                continue;
            }
            if ("read".equals(readNorm) && !isRead) {
                continue;
            }
            filtered.add(item);
        }
        List<Map<String, Object>> pageItems = slice(filtered, safePage, safeSize);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("items", pageItems);
        result.put("total", filtered.size());
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("hasMore", safePage * safeSize < filtered.size());
        result.put("counts", counts);
        return result;
    }

    public Map<String, Object> messageDetail(Long userId, Long noticeId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT n.notice_id, n.title, n.content, n.modify_time, n.notice_time, n.is_top, n.type_id, n.status_id, n.user_id, "
                        + "u.is_read, su.real_name AS sender_name, COALESCE(ms.starred, 0) AS starred, "
                        + "COALESCE(ms.archived, 0) AS archived, COALESCE(ms.deleted, 0) AS deleted "
                        + "FROM aoa_notice_list n JOIN aoa_notice_user_relation u ON n.notice_id = u.relatin_notice_id AND u.relatin_user_id = ? "
                        + "LEFT JOIN aoa_user su ON su.user_id = n.user_id "
                        + "LEFT JOIN ai_message_state ms ON ms.notice_id = n.notice_id AND ms.user_id = ? "
                        + "WHERE n.notice_id = ?",
                userId, userId, noticeId);
        if (rows.isEmpty()) {
            return fail("消息不存在");
        }
        Map<String, Object> item = messageItem(rows.get(0));
        jdbc.update("UPDATE aoa_notice_user_relation SET is_read = 1 WHERE relatin_notice_id = ? AND relatin_user_id = ?",
                noticeId, userId);
        item.put("read", true);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("message", item);
        return result;
    }

    public Map<String, Object> markRead(Long userId, List<Long> ids) {
        List<Long> clean = cleanIds(ids);
        if (clean.isEmpty()) {
            return fail("请选择消息");
        }
        int updated = 0;
        for (Long id : clean) {
            updated += jdbc.update(
                    "UPDATE aoa_notice_user_relation SET is_read = 1 WHERE relatin_notice_id = ? AND relatin_user_id = ?",
                    id, userId);
        }
        return success("已标记 " + updated + " 条消息为已读", "updated", updated);
    }

    public Map<String, Object> markUnread(Long userId, List<Long> ids) {
        List<Long> clean = cleanIds(ids);
        if (clean.isEmpty()) {
            return fail("请选择消息");
        }
        int updated = 0;
        for (Long id : clean) {
            updated += jdbc.update(
                    "UPDATE aoa_notice_user_relation SET is_read = 0 WHERE relatin_notice_id = ? AND relatin_user_id = ?",
                    id, userId);
        }
        return success("已标记 " + updated + " 条消息为未读", "updated", updated);
    }

    public Map<String, Object> markAllRead(Long userId, String type) {
        String typeNorm = normalizeType(type);
        int updated;
        if ("all".equals(typeNorm)) {
            updated = jdbc.update(
                    "UPDATE aoa_notice_user_relation SET is_read = 1 WHERE relatin_user_id = ? AND COALESCE(is_read, 0) = 0",
                    userId);
        } else {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT n.notice_id, n.title, n.content, n.type_id FROM aoa_notice_list n "
                            + "JOIN aoa_notice_user_relation u ON n.notice_id = u.relatin_notice_id AND u.relatin_user_id = ? "
                            + "WHERE COALESCE(u.is_read, 0) = 0",
                    userId);
            updated = 0;
            for (Map<String, Object> row : rows) {
                String category = classifyNotice(toLong(row.get("type_id")), str(row.get("title")), str(row.get("content")));
                if (!typeNorm.equals(category)) {
                    continue;
                }
                updated += jdbc.update(
                        "UPDATE aoa_notice_user_relation SET is_read = 1 WHERE relatin_notice_id = ? AND relatin_user_id = ?",
                        toLong(row.get("notice_id")), userId);
            }
        }
        return success("已标记 " + updated + " 条消息为已读", "updated", updated);
    }

    public Map<String, Object> batch(Long userId, List<Long> ids, String action) {
        String act = normalizeAction(action);
        if (act == null) {
            return fail("不支持的操作");
        }
        List<Long> clean = cleanIds(ids);
        if (clean.isEmpty()) {
            return fail("请选择消息");
        }
        int updated = 0;
        for (Long id : clean) {
            switch (act) {
                case "read":
                    updated += jdbc.update(
                            "UPDATE aoa_notice_user_relation SET is_read = 1 WHERE relatin_notice_id = ? AND relatin_user_id = ?",
                            id, userId);
                    break;
                case "unread":
                    updated += jdbc.update(
                            "UPDATE aoa_notice_user_relation SET is_read = 0 WHERE relatin_notice_id = ? AND relatin_user_id = ?",
                            id, userId);
                    break;
                case "star":
                    updated += updateState(userId, id, "starred", 1);
                    break;
                case "unstar":
                    updated += updateState(userId, id, "starred", 0);
                    break;
                case "archive":
                    updated += updateState(userId, id, "archived", 1);
                    break;
                case "unarchive":
                    updated += updateState(userId, id, "archived", 0);
                    break;
                case "delete":
                    updated += updateState(userId, id, "deleted", 1);
                    break;
                case "restore":
                    updated += updateState(userId, id, "deleted", 0);
                    break;
                default:
                    break;
            }
        }
        return success("已处理 " + updated + " 条消息", "updated", updated);
    }

    public Map<String, Object> setFlag(Long userId, Long noticeId, String field, boolean value) {
        Integer exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM aoa_notice_user_relation WHERE relatin_notice_id = ? AND relatin_user_id = ?",
                Integer.class, noticeId, userId);
        if (exists == null || exists == 0) {
            return fail("消息不存在");
        }
        updateState(userId, noticeId, field, value ? 1 : 0);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("id", noticeId);
        result.put("field", field);
        result.put("value", value);
        return result;
    }

    private int updateState(Long userId, Long noticeId, String field, int value) {
        Map<String, Object> state = state(userId, noticeId);
        int starred = "starred".equals(field) ? value : toInt(state.get("starred"));
        int archived = "archived".equals(field) ? value : toInt(state.get("archived"));
        int deleted = "deleted".equals(field) ? value : toInt(state.get("deleted"));
        jdbc.update(
                "INSERT INTO ai_message_state (user_id, notice_id, starred, archived, deleted, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, NOW()) ON DUPLICATE KEY UPDATE starred = VALUES(starred), "
                        + "archived = VALUES(archived), deleted = VALUES(deleted), updated_at = NOW()",
                userId, noticeId, starred, archived, deleted);
        return 1;
    }

    private Map<String, Object> state(Long userId, Long noticeId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT starred, archived, deleted FROM ai_message_state WHERE user_id = ? AND notice_id = ?",
                userId, noticeId);
        return rows.isEmpty() ? new LinkedHashMap<>() : rows.get(0);
    }

    private Map<String, Object> messageItem(Map<String, Object> row) {
        Long id = toLong(row.get("notice_id"));
        String title = str(row.get("title"));
        String content = str(row.get("content"));
        Long typeId = toLong(row.get("type_id"));
        String category = classifyNotice(typeId, title, content);
        boolean read = toInt(row.get("is_read")) == 1;
        boolean top = toInt(row.get("is_top")) == 1;
        boolean starred = toInt(row.get("starred")) == 1;
        boolean archived = toInt(row.get("archived")) == 1;
        boolean deleted = toInt(row.get("deleted")) == 1;
        String time = fmt(row.get("modify_time") != null ? row.get("modify_time") : row.get("notice_time"));
        String sender = str(row.get("sender_name"));
        return OaToolSupport.map(
                "id", id,
                "title", title,
                "content", content,
                "time", time,
                "read", read,
                "top", top,
                "type", category,
                "typeLabel", categoryLabel(category),
                "sender", sender,
                "starred", starred,
                "archived", archived,
                "deleted", deleted,
                "route", routeForCategory(category));
    }

    // ---------- todo ----------

    @SuppressWarnings("unchecked")
    public Map<String, Object> todo(Long userId, String type, String keyword, boolean overdueOnly, String sort, int page,
            int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(MAX_PAGE_SIZE, size));
        String typeNorm = normalizeTodoType(type);
        String sortNorm = "time".equalsIgnoreCase(sort) ? "time" : "due";
        List<Map<String, Object>> all = new ArrayList<>();
        all.addAll(todoApprovals(userId));
        all.addAll(todoTasks(userId));
        all.addAll(todoSchedules(userId));
        all.addAll(todoMeetings(userId));
        all.addAll(todoAttendanceFixes(userId));

        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("all", all.size());
        counts.put("approval", 0);
        counts.put("task", 0);
        counts.put("schedule", 0);
        counts.put("meeting", 0);
        counts.put("attendance", 0);
        counts.put("overdue", 0);
        counts.put("urgent", 0);
        for (Map<String, Object> item : all) {
            counts.merge(String.valueOf(item.get("category")), 1, Integer::sum);
            if (Boolean.TRUE.equals(item.get("overdue"))) {
                counts.merge("overdue", 1, Integer::sum);
            }
            if (Boolean.TRUE.equals(item.get("urgent"))) {
                counts.merge("urgent", 1, Integer::sum);
            }
        }
        counts.put("actionable", counts.get("approval") + counts.get("task") + counts.get("attendance"));

        String q = keyword == null ? "" : keyword.trim().toLowerCase();
        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> item : all) {
            if (!"all".equals(typeNorm) && !typeNorm.equals(item.get("category"))) {
                continue;
            }
            if (overdueOnly && !Boolean.TRUE.equals(item.get("overdue"))) {
                continue;
            }
            if (!q.isEmpty()) {
                String hay = (str(item.get("title")) + " " + str(item.get("subtitle")) + " " + str(item.get("applicant"))
                        + " " + str(item.get("workflowNode")) + " " + str(item.get("description"))).toLowerCase();
                if (!hay.contains(q)) {
                    continue;
                }
            }
            filtered.add(item);
        }
        filtered.sort(todoComparator(sortNorm));
        List<Map<String, Object>> pageItems = slice(filtered, safePage, safeSize);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("items", pageItems);
        result.put("total", filtered.size());
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("hasMore", safePage * safeSize < filtered.size());
        result.put("counts", counts);
        return result;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> todoApprovals(Long userId) {
        List<Map<String, Object>> items = new ArrayList<>();
        ToolResult result = pendingApprovalTool.execute(new ToolContext(userId, null, ""), new JSONObject());
        Object data = result.getData();
        if (!(data instanceof List)) {
            return items;
        }
        Map<Long, Map<String, Object>> wfByProcess = pendingWorkflowTasks(userId);
        Date now = new Date();
        String nowText = OaToolSupport.formatDateTime(now);
        for (Object raw : (List<?>) data) {
            if (!(raw instanceof Map)) {
                continue;
            }
            Map<String, Object> row = (Map<String, Object>) raw;
            Long processId = toLong(row.get("processId"));
            if (processId == null) {
                continue;
            }
            String applyTime = str(row.get("applyTime"));
            long waited = waitedHours(applyTime, now);
            Map<String, Object> wf = wfByProcess.get(processId);
            String workflowNode = wf == null ? "" : str(wf.get("node_name"));
            String dueAt = wf == null ? "" : fmt(wf.get("due_at"));
            boolean overdue = waited > 24 || (!dueAt.isEmpty() && dueAt.compareTo(nowText) < 0);
            String urgency = str(row.get("urgency"));
            String applicant = str(row.get("applicant"));
            String type = str(row.get("type"));
            items.add(OaToolSupport.map(
                    "id", "approval:" + processId,
                    "category", "approval",
                    "categoryLabel", workflowNode.isEmpty() ? "审批" : "流程审批",
                    "title", str(row.get("title")),
                    "subtitle", type + " · 申请人 " + applicant,
                    "applicant", applicant,
                    "type", type,
                    "urgency", urgency,
                    "urgent", isUrgent(urgency),
                    "applyTime", applyTime,
                    "waitedHours", waited,
                    "overdue", overdue,
                    "dueTime", dueAt,
                    "workflowNode", workflowNode,
                    "slaLevel", wf == null ? 0 : toInt(wf.get("sla_level")),
                    "delegatedFrom", str(row.get("delegatedFrom")),
                    "reason", str(row.get("reason")),
                    "processId", processId,
                    "time", applyTime,
                    "route", "/approvals?focus=" + processId));
        }
        return items;
    }

    private Map<Long, Map<String, Object>> pendingWorkflowTasks(Long userId) {
        Map<Long, Map<String, Object>> map = new LinkedHashMap<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT t.process_id, t.node_name, t.due_at, t.sla_level FROM ai_workflow_task t "
                            + "JOIN ai_workflow_instance i ON i.id = t.instance_id "
                            + "WHERE t.assignee_id = ? AND t.status = 'pending' AND i.status = 'running' ORDER BY t.id DESC",
                    userId);
            for (Map<String, Object> row : rows) {
                Long processId = toLong(row.get("process_id"));
                if (processId != null) {
                    map.putIfAbsent(processId, row);
                }
            }
        } catch (Exception e) {
            logger.warn("Failed to load pending workflow tasks: {}", e.getMessage());
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> todoTasks(Long userId) {
        List<Map<String, Object>> items = new ArrayList<>();
        JSONObject args = new JSONObject();
        args.put("limit", 50);
        ToolResult result = taskQueryTool.execute(new ToolContext(userId, null, ""), args);
        Object data = result.getData();
        if (!(data instanceof Map)) {
            return items;
        }
        Object tasks = ((Map<String, Object>) data).get("tasks");
        if (!(tasks instanceof List)) {
            return items;
        }
        for (Object raw : (List<?>) tasks) {
            if (!(raw instanceof Map)) {
                continue;
            }
            Map<String, Object> row = (Map<String, Object>) raw;
            String status = str(row.get("status"));
            if ("已完成".equals(status) || "已取消".equals(status)) {
                continue;
            }
            Long taskId = toLong(row.get("taskId"));
            if (taskId == null) {
                continue;
            }
            String publisher = str(row.get("publisher"));
            String type = str(row.get("type"));
            String endTime = str(row.get("endTime"));
            String startTime = str(row.get("startTime"));
            items.add(OaToolSupport.map(
                    "id", "task:" + taskId,
                    "category", "task",
                    "categoryLabel", "任务",
                    "title", str(row.get("title")),
                    "subtitle", "发布人 " + publisher + (type.isEmpty() ? "" : " · " + type),
                    "status", status,
                    "publisher", publisher,
                    "assignees", str(row.get("assignees")),
                    "overdue", Boolean.TRUE.equals(row.get("overdue")),
                    "dueTime", endTime,
                    "time", startTime.isEmpty() ? endTime : startTime,
                    "description", str(row.get("description")),
                    "taskId", taskId,
                    "route", "/tasks?focus=" + taskId));
        }
        return items;
    }

    private List<Map<String, Object>> todoSchedules(Long userId) {
        List<Map<String, Object>> items = new ArrayList<>();
        Date now = new Date();
        String nowText = OaToolSupport.formatDateTime(now);
        try {
            Timestamp start = Timestamp.valueOf(OaToolSupport.startOfToday().toInstant()
                    .atZone(OaToolSupport.ZONE).toLocalDateTime());
            Timestamp end = Timestamp.valueOf(OaToolSupport.endOfToday().toInstant()
                    .atZone(OaToolSupport.ZONE).toLocalDateTime());
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT DISTINCT s.rc_id, s.title, s.start_time, s.end_time, s.filedescribe, s.status_id "
                            + "FROM aoa_schedule_list s LEFT JOIN aoa_schedule_user su ON su.rcid = s.rc_id "
                            + "WHERE (s.user_id = ? OR su.user_id = ?) AND s.start_time >= ? AND s.start_time <= ? "
                            + "ORDER BY s.start_time",
                    userId, userId, start, end);
            for (Map<String, Object> row : rows) {
                Long rcId = toLong(row.get("rc_id"));
                String startText = fmt(row.get("start_time"));
                String endText = fmt(row.get("end_time"));
                String desc = str(row.get("filedescribe"));
                String range = endText.isEmpty() ? startText : startText + " ~ " + endText.substring(Math.min(11, endText.length()));
                items.add(OaToolSupport.map(
                        "id", "schedule:" + rcId,
                        "category", "schedule",
                        "categoryLabel", "日程",
                        "title", str(row.get("title")),
                        "subtitle", range + (desc.isEmpty() ? "" : " · " + desc),
                        "startTime", startText,
                        "endTime", endText,
                        "overdue", !endText.isEmpty() && endText.compareTo(nowText) < 0,
                        "time", startText,
                        "dueTime", startText,
                        "route", "/schedule"));
            }
        } catch (Exception e) {
            logger.warn("Failed to load today's schedules: {}", e.getMessage());
        }
        return items;
    }

    private List<Map<String, Object>> todoMeetings(Long userId) {
        List<Map<String, Object>> items = new ArrayList<>();
        String realName = support.userName(userId);
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT m.id, m.title, m.start_time, m.end_time, m.attendees, m.agenda, m.status, "
                            + "r.name AS room_name, u.real_name AS organizer_name "
                            + "FROM ai_meeting m LEFT JOIN ai_meeting_room r ON r.id = m.room_id "
                            + "LEFT JOIN aoa_user u ON u.user_id = m.organizer_id "
                            + "WHERE m.status = 'scheduled' AND m.end_time >= NOW() AND m.start_time <= DATE_ADD(NOW(), INTERVAL 7 DAY) "
                            + "AND (m.organizer_id = ? OR m.attendees LIKE ?) ORDER BY m.start_time",
                    userId, "%" + realName + "%");
            for (Map<String, Object> row : rows) {
                Long meetingId = toLong(row.get("id"));
                String startText = fmt(row.get("start_time"));
                String endText = fmt(row.get("end_time"));
                String room = str(row.get("room_name"));
                String organizer = str(row.get("organizer_name"));
                String range = endText.isEmpty() ? startText : startText + " ~ " + endText.substring(Math.min(11, endText.length()));
                items.add(OaToolSupport.map(
                        "id", "meeting:" + meetingId,
                        "category", "meeting",
                        "categoryLabel", "会议",
                        "title", str(row.get("title")),
                        "subtitle", range + (room.isEmpty() ? "" : " · " + room) + (organizer.isEmpty() ? "" : " · 组织者 " + organizer),
                        "startTime", startText,
                        "endTime", endText,
                        "room", room,
                        "organizer", organizer,
                        "overdue", false,
                        "time", startText,
                        "dueTime", startText,
                        "route", "/meetings"));
            }
        } catch (Exception e) {
            logger.warn("Failed to load upcoming meetings: {}", e.getMessage());
        }
        return items;
    }

    List<Map<String, Object>> todoAttendanceFixes(Long userId) {
        List<Map<String, Object>> items = new ArrayList<>();
        if (!isAdmin(userId)) {
            return items;
        }
        Date now = new Date();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT f.id, f.fix_date, f.fix_time, f.fix_type, f.reason, f.created_at, "
                            + "COALESCE(u.real_name, '') AS applicant, COALESCE(d.dept_name, '') AS dept "
                            + "FROM ai_attendance_fix f LEFT JOIN aoa_user u ON u.user_id = f.user_id "
                            + "LEFT JOIN aoa_dept d ON d.dept_id = u.dept_id "
                            + "WHERE f.status = 'pending' AND f.user_id <> ? ORDER BY f.created_at ASC, f.id ASC LIMIT 100",
                    userId);
            for (Map<String, Object> row : rows) {
                Long fixId = toLong(row.get("id"));
                if (fixId == null) {
                    continue;
                }
                String applicant = str(row.get("applicant"));
                String dept = str(row.get("dept"));
                String dateText = fmt(row.get("fix_date"));
                if (dateText.length() > 10) {
                    dateText = dateText.substring(0, 10);
                }
                String fixTime = str(row.get("fix_time"));
                String fixType = str(row.get("fix_type"));
                String reason = str(row.get("reason"));
                String applyTime = fmt(row.get("created_at"));
                long waited = waitedHours(applyTime, now);
                items.add(OaToolSupport.map(
                        "id", "attendance:" + fixId,
                        "category", "attendance",
                        "categoryLabel", "补卡审批",
                        "title", "补卡申请 · " + (applicant.isEmpty() ? "员工" : applicant),
                        "subtitle", dateText + " " + fixTime + " " + fixType + (dept.isEmpty() ? "" : " · " + dept),
                        "applicant", applicant,
                        "dept", dept,
                        "fixId", fixId,
                        "fixDate", dateText,
                        "fixTime", fixTime,
                        "fixType", fixType,
                        "reason", reason,
                        "urgent", false,
                        "applyTime", applyTime,
                        "waitedHours", waited,
                        "overdue", waited > 24,
                        "dueTime", "",
                        "time", applyTime,
                        "route", "/attendance"));
            }
        } catch (Exception e) {
            logger.warn("Failed to load pending attendance fixes: {}", e.getMessage());
        }
        return items;
    }

    private boolean isAdmin(Long userId) {
        if (userId == null) {
            return false;
        }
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

    // ---------- done ----------

    @SuppressWarnings("unchecked")
    public Map<String, Object> done(Long userId, String type, String status, String keyword, String from, String to, int page,
            int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(MAX_PAGE_SIZE, size));
        String typeNorm = normalizeDoneType(type);
        List<Map<String, Object>> all = new ArrayList<>();
        all.addAll(doneApproved(userId));
        all.addAll(doneMine(userId));
        all.addAll(doneTasks(userId));

        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("all", all.size());
        counts.put("approved", 0);
        counts.put("mine", 0);
        counts.put("task", 0);
        for (Map<String, Object> item : all) {
            counts.merge(String.valueOf(item.get("category")), 1, Integer::sum);
        }

        String statusNorm = status == null ? "" : status.trim();
        String q = keyword == null ? "" : keyword.trim().toLowerCase();
        String fromNorm = from == null ? "" : from.trim();
        String toNorm = to == null ? "" : to.trim();
        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> item : all) {
            if (!"all".equals(typeNorm) && !typeNorm.equals(item.get("category"))) {
                continue;
            }
            if (!statusNorm.isEmpty() && !"全部".equals(statusNorm) && !statusNorm.equals(item.get("status"))) {
                continue;
            }
            if (!q.isEmpty()) {
                String hay = (str(item.get("title")) + " " + str(item.get("subtitle")) + " " + str(item.get("advice"))
                        + " " + str(item.get("reason")) + " " + str(item.get("applicant"))).toLowerCase();
                if (!hay.contains(q)) {
                    continue;
                }
            }
            String time = str(item.get("time"));
            String day = time.length() >= 10 ? time.substring(0, 10) : time;
            if (!fromNorm.isEmpty() && !day.isEmpty() && day.compareTo(fromNorm) < 0) {
                continue;
            }
            if (!toNorm.isEmpty() && !day.isEmpty() && day.compareTo(toNorm) > 0) {
                continue;
            }
            filtered.add(item);
        }
        filtered.sort((a, b) -> str(b.get("time")).compareTo(str(a.get("time"))));
        List<Map<String, Object>> pageItems = slice(filtered, safePage, safeSize);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("items", pageItems);
        result.put("total", filtered.size());
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("hasMore", safePage * safeSize < filtered.size());
        result.put("counts", counts);
        return result;
    }

    private List<Map<String, Object>> doneApproved(Long userId) {
        List<Map<String, Object>> items = new ArrayList<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT r.reviewed_id, r.pro_id, r.status_id AS review_status, r.advice, r.reviewed_time, "
                            + "p.process_name, p.type_name, p.process_des, p.apply_time, u.real_name AS applicant, "
                            + "t.node_name AS workflow_node "
                            + "FROM aoa_reviewed r JOIN aoa_process_list p ON p.process_id = r.pro_id "
                            + "LEFT JOIN aoa_user u ON u.user_id = p.process_user_id "
                            + "LEFT JOIN ai_workflow_task t ON t.reviewed_id = r.reviewed_id "
                            + "WHERE r.user_id = ? AND r.status_id IN (25, 26) AND COALESCE(r.del, 0) = 0 "
                            + "ORDER BY r.reviewed_time DESC",
                    userId);
            for (Map<String, Object> row : rows) {
                Long reviewedId = toLong(row.get("reviewed_id"));
                Long processId = toLong(row.get("pro_id"));
                Long reviewStatus = toLong(row.get("review_status"));
                String applicant = str(row.get("applicant"));
                String type = str(row.get("type_name"));
                String workflowNode = str(row.get("workflow_node"));
                String subtitle = type + (applicant.isEmpty() ? "" : " · 申请人 " + applicant)
                        + (workflowNode.isEmpty() ? "" : " · 节点 " + workflowNode);
                items.add(OaToolSupport.map(
                        "id", "approved:" + reviewedId,
                        "category", "approved",
                        "categoryLabel", "我审批的",
                        "title", str(row.get("process_name")),
                        "subtitle", subtitle,
                        "status", reviewStatusLabel(reviewStatus),
                        "statusTone", reviewStatusTone(reviewStatus),
                        "advice", str(row.get("advice")),
                        "reason", str(row.get("process_des")),
                        "time", fmt(row.get("reviewed_time")),
                        "processId", processId,
                        "type", type,
                        "applicant", applicant,
                        "route", "/approvals?focus=" + processId));
            }
        } catch (Exception e) {
            logger.warn("Failed to load processed approvals: {}", e.getMessage());
        }
        return items;
    }

    private List<Map<String, Object>> doneMine(Long userId) {
        List<Map<String, Object>> items = new ArrayList<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT p.process_id, p.process_name, p.type_name, p.status_id, p.apply_time, p.end_time, p.shenuser, "
                            + "p.process_des FROM aoa_process_list p WHERE p.process_user_id = ? ORDER BY p.apply_time DESC",
                    userId);
            for (Map<String, Object> row : rows) {
                Long processId = toLong(row.get("process_id"));
                Long statusId = toLong(row.get("status_id"));
                String type = str(row.get("type_name"));
                String approver = str(row.get("shenuser"));
                items.add(OaToolSupport.map(
                        "id", "mine:" + processId,
                        "category", "mine",
                        "categoryLabel", "我发起的",
                        "title", str(row.get("process_name")),
                        "subtitle", type + (approver.isEmpty() ? "" : " · 审批人 " + approver),
                        "status", support.statusName(statusId),
                        "statusTone", processStatusTone(statusId),
                        "time", fmt(row.get("apply_time")),
                        "endTime", fmt(row.get("end_time")),
                        "processId", processId,
                        "type", type,
                        "reason", str(row.get("process_describe")),
                        "route", "/approvals?focus=" + processId));
            }
        } catch (Exception e) {
            logger.warn("Failed to load my processes: {}", e.getMessage());
        }
        return items;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> doneTasks(Long userId) {
        List<Map<String, Object>> items = new ArrayList<>();
        JSONObject args = new JSONObject();
        args.put("limit", 50);
        ToolResult result = taskQueryTool.execute(new ToolContext(userId, null, ""), args);
        Object data = result.getData();
        if (!(data instanceof Map)) {
            return items;
        }
        Object tasks = ((Map<String, Object>) data).get("tasks");
        if (!(tasks instanceof List)) {
            return items;
        }
        for (Object raw : (List<?>) tasks) {
            if (!(raw instanceof Map)) {
                continue;
            }
            Map<String, Object> row = (Map<String, Object>) raw;
            if (!"已完成".equals(str(row.get("status")))) {
                continue;
            }
            Long taskId = toLong(row.get("taskId"));
            if (taskId == null) {
                continue;
            }
            String publisher = str(row.get("publisher"));
            String type = str(row.get("type"));
            items.add(OaToolSupport.map(
                    "id", "task:" + taskId,
                    "category", "task",
                    "categoryLabel", "已完成任务",
                    "title", str(row.get("title")),
                    "subtitle", "发布人 " + publisher + (type.isEmpty() ? "" : " · " + type),
                    "status", "已完成",
                    "statusTone", "green",
                    "time", str(row.get("endTime")),
                    "taskId", taskId,
                    "publisher", publisher,
                    "route", "/tasks?focus=" + taskId));
        }
        return items;
    }

    // ---------- task actions ----------

    public Map<String, Object> acceptTask(Long userId, Long taskId) {
        return updateTaskStatus(userId, taskId, 4L, "已接收任务");
    }

    public Map<String, Object> completeTask(Long userId, Long taskId) {
        return updateTaskStatus(userId, taskId, 7L, "已完成任务");
    }

    /** Moves a task to any workflow column of the kanban board (3..7) with an audit log entry. */
    public Map<String, Object> changeTaskStatus(Long userId, Long taskId, Object status) {
        Long statusId = null;
        if (status instanceof Number) {
            statusId = ((Number) status).longValue();
        } else {
            String text = status == null ? "" : String.valueOf(status).trim();
            if ("新任务".equals(text)) {
                statusId = 3L;
            } else if ("已接收".equals(text)) {
                statusId = 4L;
            } else if ("进行中".equals(text)) {
                statusId = 5L;
            } else if ("已提交".equals(text)) {
                statusId = 6L;
            } else if ("已完成".equals(text)) {
                statusId = 7L;
            }
        }
        if (statusId == null || statusId < 3L || statusId > 7L) {
            return fail("不支持的任务状态，可选：新任务 / 已接收 / 进行中 / 已提交 / 已完成");
        }
        String statusName = support.statusName(statusId);
        if (statusName == null || statusName.isEmpty()) {
            statusName = "新任务";
        }
        Map<String, Object> result = updateTaskStatus(userId, taskId, statusId, "状态变更为「" + statusName + "」");
        if (Boolean.TRUE.equals(result.get("success"))) {
            result.put("statusId", statusId);
            result.put("status", statusName);
            result.put("message", "任务状态已更新为「" + statusName + "」");
        }
        return result;
    }

    private Map<String, Object> updateTaskStatus(Long userId, Long taskId, long statusId, String logText) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT task_id, title, status_id, task_push_user_id FROM aoa_task_list WHERE task_id = ?", taskId);
        if (rows.isEmpty()) {
            return fail("任务不存在");
        }
        Map<String, Object> task = rows.get(0);
        Long publisherId = toLong(task.get("task_push_user_id"));
        Integer relation = jdbc.queryForObject(
                "SELECT COUNT(*) FROM aoa_task_user WHERE task_id = ? AND task_recive_user_id = ?", Integer.class, taskId,
                userId);
        boolean related = (relation != null && relation > 0) || (publisherId != null && publisherId.equals(userId));
        if (!related) {
            return fail("无权操作该任务");
        }
        Long currentStatus = toLong(task.get("status_id"));
        if (currentStatus != null && currentStatus == 7L && statusId != 7L) {
            return fail("任务已完成");
        }
        jdbc.update("UPDATE aoa_task_list SET status_id = ?, modify_time = NOW() WHERE task_id = ?", statusId, taskId);
        jdbc.update("UPDATE aoa_task_user SET status_id = ? WHERE task_id = ? AND task_recive_user_id = ?", statusId, taskId,
                userId);
        String userName = support.userName(userId);
        try {
            jdbc.update(
                    "INSERT INTO aoa_task_logger (create_time, logger_ticking, task_id, username, logger_statusid) VALUES (NOW(), ?, ?, ?, ?)",
                    logText, taskId, userName, statusId);
        } catch (Exception ignored) {
            // task log is best effort
        }
        if (statusId == 7L && publisherId != null && !publisherId.equals(userId)) {
            try {
                String title = "【任务完成】" + str(task.get("title"));
                String content = userName + " 已完成任务「" + str(task.get("title")) + "」";
                jdbc.update(
                        "INSERT INTO aoa_notice_list (title, content, notice_time, modify_time, user_id, status_id, type_id, is_top) "
                                + "VALUES (?, ?, NOW(), NOW(), ?, 1, 15, 0)",
                        title, content, userId);
                Long noticeId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
                jdbc.update(
                        "INSERT INTO aoa_notice_user_relation (relatin_notice_id, relatin_user_id, is_read) VALUES (?, ?, 0)",
                        noticeId, publisherId);
            } catch (Exception ignored) {
                // notification is best effort
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("message", statusId == 7L ? "任务已完成" : "已接收任务");
        result.put("statusId", statusId);
        return result;
    }

    // ---------- small helpers ----------

    private static long waitedHours(String applyTime, Date now) {
        if (applyTime == null || applyTime.trim().isEmpty()) {
            return 0;
        }
        try {
            Date date = OaToolSupport.parseDateTime(applyTime, false);
            if (date == null) {
                return 0;
            }
            return Math.max(0, (now.getTime() - date.getTime()) / 3600000L);
        } catch (Exception e) {
            return 0;
        }
    }

    private static List<Long> cleanIds(List<Long> ids) {
        List<Long> clean = new ArrayList<>();
        if (ids == null) {
            return clean;
        }
        for (Long id : ids) {
            if (id != null && !clean.contains(id)) {
                clean.add(id);
            }
        }
        return clean;
    }

    private static Map<String, Object> success(String message, String key, Object value) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("message", message);
        result.put(key, value);
        return result;
    }

    private static Map<String, Object> fail(String message) {
        Map<String, Object> result = new LinkedHashMap<>();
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

    private static int toInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof Boolean) {
            return ((Boolean) value) ? 1 : 0;
        }
        return 0;
    }

    private static Date toDate(Object value) {
        if (value instanceof Timestamp) {
            return new Date(((Timestamp) value).getTime());
        }
        if (value instanceof Date) {
            return (Date) value;
        }
        if (value instanceof java.time.LocalDateTime) {
            return Date.from(((java.time.LocalDateTime) value).atZone(OaToolSupport.ZONE).toInstant());
        }
        if (value instanceof java.time.LocalDate) {
            return Date.from(((java.time.LocalDate) value).atStartOfDay(OaToolSupport.ZONE).toInstant());
        }
        if (value instanceof java.time.OffsetDateTime) {
            return Date.from(((java.time.OffsetDateTime) value).toInstant());
        }
        return null;
    }

    private static String fmt(Object value) {
        Date date = toDate(value);
        return date == null ? "" : OaToolSupport.formatDateTime(date);
    }
}
