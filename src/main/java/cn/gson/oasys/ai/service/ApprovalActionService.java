package cn.gson.oasys.ai.service;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.User;

/**
 * Approval lifecycle actions shared by the admin/workspace controller and the
 * AI agent tools: withdraw, transfer, add approver, urge and delegation
 * management. All actions enforce ownership / pending-review checks.
 */
@Service
public class ApprovalActionService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserDao userDao;

    @Autowired
    private EvidenceService evidenceService;

    @Autowired
    private WorkflowService workflowService;

    public Map<String, Object> withdraw(Long userId, Long processId, String title) {
        Map<String, Object> result = new LinkedHashMap<>();
        ProcessLookup lookup = lookup(userId, processId, title, true);
        if (lookup.error != null) {
            return fail(result, lookup.error);
        }
        Map<String, Object> process = lookup.process;
        Long resolvedId = toLong(process.get("process_id"));
        Long applicantId = toLong(process.get("process_user_id"));
        if (applicantId == null || !applicantId.equals(userId)) {
            return fail(result, "只能撤回自己发起的申请");
        }
        Long statusId = toLong(process.get("status_id"));
        Integer runningWorkflow = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_workflow_instance WHERE process_id = ? AND status = 'running'", Integer.class, resolvedId);
        boolean workflowRunning = runningWorkflow != null && runningWorkflow > 0;
        if (statusId == null || (statusId != 23L && !(statusId == 24L && workflowRunning))) {
            return fail(result, "当前状态不可撤回，仅未处理的申请可撤回");
        }
        jdbc.update("UPDATE aoa_process_list SET status_id = 30 WHERE process_id = ?", resolvedId);
        if (workflowRunning) {
            workflowService.cancel(resolvedId, userId);
        }
        jdbc.update("UPDATE aoa_reviewed SET status_id = 32, advice = '申请人已撤回申请', reviewed_time = NOW() "
                + "WHERE pro_id = ? AND status_id = 23", resolvedId);
        jdbc.update("INSERT INTO aoa_reviewed (pro_id, user_id, status_id, advice, reviewed_time, del) "
                + "VALUES (?, ?, 30, '申请人撤回申请', NOW(), 0)", resolvedId, userId);
        try {
            String payload = "process|" + resolvedId + "|" + process.get("type_name") + "|" + process.get("process_name")
                    + "|撤回|" + userId + "|" + System.currentTimeMillis();
            evidenceService.record("process", resolvedId, String.valueOf(process.get("process_name")), payload, userId);
        } catch (Exception ignored) {
            // evidence chain must never block withdrawal
        }
        result.put("success", true);
        result.put("processId", resolvedId);
        result.put("title", process.get("process_name"));
        result.put("message", "已撤回申请「" + process.get("process_name") + "」");
        return result;
    }

    public Map<String, Object> transfer(Long userId, Long processId, String title, Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        ProcessLookup lookup = lookup(userId, processId, title, false);
        if (lookup.error != null) {
            return fail(result, lookup.error);
        }
        Map<String, Object> process = lookup.process;
        Long resolvedId = toLong(process.get("process_id"));
        Long statusId = toLong(process.get("status_id"));
        if (statusId == null || (statusId != 23L && statusId != 24L)) {
            return fail(result, "该申请已处理或已撤回，无法转办");
        }
        Map<String, Object> review = pendingReviewFor(resolvedId, userId);
        if (review == null) {
            return fail(result, "该申请不在你的待审批列表中");
        }
        User target = resolveTarget(body);
        if (target == null) {
            return fail(result, "未找到转办对象，请填写正确的账号或姓名");
        }
        if (target.getUserId().equals(userId)) {
            return fail(result, "不能转办给自己");
        }
        Integer exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM aoa_reviewed WHERE pro_id = ? AND user_id = ? AND status_id = 23",
                Integer.class, resolvedId, target.getUserId());
        if (exists != null && exists > 0) {
            return fail(result, target.getRealName() + " 已经是该申请的待审批人");
        }
        User me = user(userId);
        String advice = optString(body, "advice");
        String note = "转办给 " + target.getRealName() + (advice.isEmpty() ? "" : "：" + advice);
        jdbc.update("UPDATE aoa_reviewed SET status_id = 31, advice = ?, reviewed_time = NOW() WHERE reviewed_id = ?",
                note, toLong(review.get("reviewed_id")));
        jdbc.update("INSERT INTO aoa_reviewed (pro_id, user_id, status_id, del) VALUES (?, ?, 23, 0)",
                resolvedId, target.getUserId());
        jdbc.update("UPDATE ai_workflow_task SET assignee_id = ? WHERE process_id = ? AND assignee_id = ? AND status = 'pending'",
                target.getUserId(), resolvedId, userId);
        replaceShenuser(resolvedId, me == null ? null : me.getRealName(), me == null ? null : me.getUserName(), target.getRealName());
        result.put("success", true);
        result.put("processId", resolvedId);
        result.put("title", process.get("process_name"));
        result.put("targetName", target.getRealName());
        result.put("message", "已转办给 " + target.getRealName());
        return result;
    }

    public Map<String, Object> addApprover(Long userId, Long processId, String title, Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        ProcessLookup lookup = lookup(userId, processId, title, false);
        if (lookup.error != null) {
            return fail(result, lookup.error);
        }
        Map<String, Object> process = lookup.process;
        Long resolvedId = toLong(process.get("process_id"));
        Long statusId = toLong(process.get("status_id"));
        if (statusId == null || (statusId != 23L && statusId != 24L)) {
            return fail(result, "该申请已处理或已撤回，无法加签");
        }
        if (pendingReviewFor(resolvedId, userId) == null) {
            return fail(result, "只有当前审批人可以加签");
        }
        User target = resolveTarget(body);
        if (target == null) {
            return fail(result, "未找到加签对象，请填写正确的账号或姓名");
        }
        if (target.getUserId().equals(userId)) {
            return fail(result, "不能加签给自己");
        }
        Integer exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM aoa_reviewed WHERE pro_id = ? AND user_id = ? AND status_id = 23",
                Integer.class, resolvedId, target.getUserId());
        if (exists != null && exists > 0) {
            return fail(result, target.getRealName() + " 已经是该申请的待审批人");
        }
        jdbc.update("INSERT INTO aoa_reviewed (pro_id, user_id, status_id, del) VALUES (?, ?, 23, 0)",
                resolvedId, target.getUserId());
        List<Map<String, Object>> running = jdbc.queryForList(
                "SELECT id, current_node_ids FROM ai_workflow_instance WHERE process_id = ? AND status = 'running' ORDER BY id DESC LIMIT 1", resolvedId);
        if (!running.isEmpty() && running.get(0).get("current_node_ids") != null) {
            Long instanceId = toLong(running.get(0).get("id"));
            String nodeId = String.valueOf(running.get(0).get("current_node_ids"));
            List<Map<String, Object>> nodeTask = jdbc.queryForList(
                    "SELECT node_name, node_type FROM ai_workflow_task WHERE instance_id = ? AND node_id = ? ORDER BY id LIMIT 1",
                    instanceId, nodeId);
            if (!nodeTask.isEmpty()) {
                jdbc.update("INSERT INTO ai_workflow_task (instance_id, process_id, node_id, node_name, node_type, assignee_id, status, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 'pending', NOW())",
                        instanceId, resolvedId, nodeId, nodeTask.get(0).get("node_name"), nodeTask.get(0).get("node_type"), target.getUserId());
            }
        }
        appendShenuser(resolvedId, target.getRealName());
        result.put("success", true);
        result.put("processId", resolvedId);
        result.put("title", process.get("process_name"));
        result.put("targetName", target.getRealName());
        result.put("message", "已加签 " + target.getRealName() + " 协办审批");
        return result;
    }

    public Map<String, Object> urge(Long userId, Long processId, String title) {
        Map<String, Object> result = new LinkedHashMap<>();
        ProcessLookup lookup = lookup(userId, processId, title, true);
        if (lookup.error != null) {
            return fail(result, lookup.error);
        }
        Map<String, Object> process = lookup.process;
        Long resolvedId = toLong(process.get("process_id"));
        Long applicantId = toLong(process.get("process_user_id"));
        if (applicantId == null || !applicantId.equals(userId)) {
            return fail(result, "只能催办自己发起的申请");
        }
        Long statusId = toLong(process.get("status_id"));
        if (statusId == null || (statusId != 23L && statusId != 24L)) {
            return fail(result, "该申请已处理或已撤回，无需催办");
        }
        Integer recent = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_approval_urge WHERE process_id = ? AND user_id = ? "
                        + "AND created_at > DATE_SUB(NOW(), INTERVAL 1 HOUR)",
                Integer.class, resolvedId, userId);
        if (recent != null && recent > 0) {
            return fail(result, "1 小时内已催办过该申请，请稍后再试");
        }
        List<Map<String, Object>> reviewers = jdbc.queryForList(
                "SELECT r.user_id, u.real_name FROM aoa_reviewed r LEFT JOIN aoa_user u ON u.user_id = r.user_id "
                        + "WHERE r.pro_id = ? AND r.status_id = 23", resolvedId);
        if (reviewers.isEmpty()) {
            return fail(result, "当前没有待处理的审批人");
        }
        User me = user(userId);
        String meName = me == null ? "申请人" : me.getRealName();
        String noticeTitle = "【催办】" + meName + " 催办「" + process.get("process_name") + "」";
        String content = meName + " 提醒你尽快处理「" + process.get("type_name") + "」申请「"
                + process.get("process_name") + "」，该申请已等待 " + waitedHours(process.get("apply_time")) + " 小时。";
        int urged = 0;
        for (Map<String, Object> reviewer : reviewers) {
            Long reviewerId = toLong(reviewer.get("user_id"));
            if (reviewerId == null) {
                continue;
            }
            jdbc.update("INSERT INTO aoa_notice_list (title, content, notice_time, modify_time, user_id, status_id, type_id, is_top) "
                    + "VALUES (?, ?, NOW(), NOW(), ?, 1, 15, 0)", noticeTitle, content, userId);
            Long noticeId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            jdbc.update("INSERT INTO aoa_notice_user_relation (relatin_notice_id, relatin_user_id, is_read) VALUES (?, ?, 0)",
                    noticeId, reviewerId);
            urged++;
        }
        jdbc.update("INSERT INTO ai_approval_urge (process_id, user_id, created_at) VALUES (?, ?, NOW())", resolvedId, userId);
        result.put("success", true);
        result.put("processId", resolvedId);
        result.put("title", process.get("process_name"));
        result.put("urged", urged);
        result.put("message", "已催办 " + urged + " 位审批人");
        return result;
    }

    public Map<String, Object> createDelegation(Long userId, Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        User target = resolveTarget(body);
        if (target == null) {
            return fail(result, "请选择代理人");
        }
        if (target.getUserId().equals(userId)) {
            return fail(result, "不能委托给自己");
        }
        LocalDateTime start = parseDateTime(body == null ? null : first(body, "startTime", "start_time"), false);
        LocalDateTime end = parseDateTime(body == null ? null : first(body, "endTime", "end_time"), true);
        if (start == null || end == null) {
            return fail(result, "请填写委托开始和结束时间");
        }
        if (!end.isAfter(start)) {
            return fail(result, "结束时间必须晚于开始时间");
        }
        Integer overlap = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_approval_delegation WHERE user_id = ? AND enabled = 1 "
                        + "AND start_time < ? AND end_time > ?",
                Integer.class, userId, Timestamp.valueOf(end), Timestamp.valueOf(start));
        if (overlap != null && overlap > 0) {
            return fail(result, "该时间段已有生效的审批委托，请先删除或调整时间");
        }
        String typeName = optString(body, "typeName");
        if (typeName.isEmpty()) {
            typeName = optString(body, "type_name");
        }
        jdbc.update("INSERT INTO ai_approval_delegation (user_id, delegate_user_id, start_time, end_time, type_name, enabled, created_at) "
                + "VALUES (?, ?, ?, ?, ?, 1, NOW())",
                userId, target.getUserId(), Timestamp.valueOf(start), Timestamp.valueOf(end),
                typeName.isEmpty() ? null : typeName);
        Long delegationId = null;
        try {
            delegationId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } catch (Exception ignored) {
            // optional id for follow-up operations
        }
        result.put("success", true);
        if (delegationId != null) {
            result.put("delegationId", delegationId);
        }
        result.put("targetName", target.getRealName());
        result.put("startTime", start.format(DT));
        result.put("endTime", end.format(DT));
        result.put("message", "已委托 " + target.getRealName() + " 在 " + start.format(DT) + " ~ " + end.format(DT) + " 代为审批");
        return result;
    }

    public Map<String, Object> delegations(Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> mine = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT d.id, d.delegate_user_id, d.start_time, d.end_time, d.type_name, d.enabled, d.created_at, "
                        + "u.real_name AS delegate_name, u.user_name AS delegate_username "
                        + "FROM ai_approval_delegation d LEFT JOIN aoa_user u ON u.user_id = d.delegate_user_id "
                        + "WHERE d.user_id = ? ORDER BY d.id DESC", userId)) {
            mine.add(delegationItem(row, "delegate_name", "delegate_username"));
        }
        List<Map<String, Object>> toMe = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT d.id, d.user_id AS delegator_id, d.start_time, d.end_time, d.type_name, d.enabled, d.created_at, "
                        + "u.real_name AS delegator_name, u.user_name AS delegator_username "
                        + "FROM ai_approval_delegation d LEFT JOIN aoa_user u ON u.user_id = d.user_id "
                        + "WHERE d.delegate_user_id = ? ORDER BY d.id DESC", userId)) {
            toMe.add(delegationItem(row, "delegator_name", "delegator_username"));
        }
        result.put("success", true);
        result.put("delegations", mine);
        result.put("toMe", toMe);
        return result;
    }

    private Map<String, Object> delegationItem(Map<String, Object> row, String nameKey, String usernameKey) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", toLong(row.get("id")));
        item.put("userId", toLong(row.get("delegate_user_id") != null ? row.get("delegate_user_id") : row.get("delegator_id")));
        item.put("name", row.get(nameKey));
        item.put("username", row.get(usernameKey));
        item.put("startTime", fmt(row.get("start_time")));
        item.put("endTime", fmt(row.get("end_time")));
        item.put("typeName", row.get("type_name") == null ? "" : row.get("type_name"));
        item.put("enabled", toLong(row.get("enabled")) != null && toLong(row.get("enabled")) == 1L);
        item.put("active", toLong(row.get("enabled")) != null && toLong(row.get("enabled")) == 1L
                && isActive(row.get("start_time"), row.get("end_time")));
        item.put("createdAt", fmt(row.get("created_at")));
        return item;
    }

    private boolean isActive(Object start, Object end) {
        try {
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime s = toLocalDateTime(start);
            LocalDateTime e = toLocalDateTime(end);
            return s != null && e != null && !now.isBefore(s) && !now.isAfter(e);
        } catch (Exception e) {
            return false;
        }
    }

    private String fmt(Object value) {
        LocalDateTime time = toLocalDateTime(value);
        return time == null ? "" : time.format(DT);
    }

    public Map<String, Object> deleteDelegation(Long userId, Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (id == null) {
            return fail(result, "缺少委托 ID");
        }
        int deleted = jdbc.update("DELETE FROM ai_approval_delegation WHERE id = ? AND user_id = ?", id, userId);
        result.put("success", deleted > 0);
        result.put("message", deleted > 0 ? "已取消委托" : "委托不存在");
        return result;
    }

    private ProcessLookup lookup(Long userId, Long processId, String keyword, boolean own) {
        if (processId != null) {
            Map<String, Object> process = processRow(processId);
            return process == null ? ProcessLookup.error("流程申请不存在: " + processId) : ProcessLookup.ok(process);
        }
        String key = keyword == null ? "" : keyword.trim();
        if (key.isEmpty()) {
            return ProcessLookup.error("请提供流程申请 ID 或标题关键词");
        }
        String like = "%" + key + "%";
        String sql;
        if (own) {
            sql = "SELECT p.process_id, p.process_name, p.type_name, p.status_id, p.process_user_id, p.shenuser, p.apply_time "
                    + "FROM aoa_process_list p WHERE p.process_user_id = ? AND p.status_id IN (23, 24) "
                    + "AND p.process_name LIKE ? ORDER BY p.process_id DESC LIMIT 5";
        } else {
            sql = "SELECT p.process_id, p.process_name, p.type_name, p.status_id, p.process_user_id, p.shenuser, p.apply_time "
                    + "FROM aoa_process_list p JOIN aoa_reviewed r ON r.pro_id = p.process_id "
                    + "WHERE r.user_id = ? AND r.status_id = 23 AND p.status_id IN (23, 24) "
                    + "AND p.process_name LIKE ? ORDER BY p.process_id DESC LIMIT 5";
        }
        List<Map<String, Object>> rows = jdbc.queryForList(sql, userId, like);
        if (rows.isEmpty()) {
            return ProcessLookup.error(own ? "没有找到匹配的待处理申请，请先查看我的申请确认标题或 ID"
                    : "没有找到匹配的待我审批申请，请确认标题或 ID");
        }
        if (rows.size() > 1) {
            StringBuilder titles = new StringBuilder();
            for (Map<String, Object> row : rows) {
                if (titles.length() > 0) {
                    titles.append("、");
                }
                titles.append("「").append(row.get("process_name")).append("」");
            }
            return ProcessLookup.error("找到多个匹配的申请，请提供更精确的标题或 process_id：" + titles);
        }
        return ProcessLookup.ok(rows.get(0));
    }

    private Map<String, Object> processRow(Long processId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT process_id, process_name, type_name, status_id, process_user_id, shenuser, apply_time "
                        + "FROM aoa_process_list WHERE process_id = ?", processId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Map<String, Object> pendingReviewFor(Long processId, Long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT reviewed_id, user_id FROM aoa_reviewed WHERE pro_id = ? AND user_id = ? AND status_id = 23 "
                        + "ORDER BY reviewed_id DESC LIMIT 1", processId, userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private User resolveTarget(Map<String, Object> body) {
        if (body == null) {
            return null;
        }
        Long userId = toLong(first(body, "toUserId", "userId", "delegateUserId"));
        if (userId != null) {
            return user(userId);
        }
        Long delegateId = toLong(body.get("delegateUserId"));
        if (delegateId != null) {
            return user(delegateId);
        }
        String key = optString(body, "toUserName");
        if (key.isEmpty()) {
            key = optString(body, "userName");
        }
        if (key.isEmpty()) {
            key = optString(body, "delegateUserName");
        }
        if (key.isEmpty()) {
            return null;
        }
        User byName = userDao.findByUserName(key);
        if (byName != null) {
            return byName;
        }
        List<User> matches = userDao.findbyUserNameLike(key, PageRequest.of(0, 1)).getContent();
        return matches.isEmpty() ? null : matches.get(0);
    }

    private void replaceShenuser(Long processId, String oldName, String oldUserName, String newName) {
        Map<String, Object> process = processRow(processId);
        if (process == null) {
            return;
        }
        String current = process.get("shenuser") == null ? "" : String.valueOf(process.get("shenuser"));
        List<String> names = new ArrayList<>();
        for (String part : current.split(";")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                names.add(trimmed);
            }
        }
        boolean replaced = false;
        for (int i = 0; i < names.size(); i++) {
            if ((oldName != null && names.get(i).equals(oldName))
                    || (oldUserName != null && names.get(i).equals(oldUserName))) {
                names.set(i, newName);
                replaced = true;
            }
        }
        if (!replaced && !names.contains(newName)) {
            names.add(newName);
        }
        jdbc.update("UPDATE aoa_process_list SET shenuser = ? WHERE process_id = ?", String.join(";", names), processId);
    }

    private void appendShenuser(Long processId, String name) {
        Map<String, Object> process = processRow(processId);
        if (process == null) {
            return;
        }
        String current = process.get("shenuser") == null ? "" : String.valueOf(process.get("shenuser")).trim();
        if (current.isEmpty()) {
            jdbc.update("UPDATE aoa_process_list SET shenuser = ? WHERE process_id = ?", name, processId);
            return;
        }
        for (String part : current.split(";")) {
            if (part.trim().equals(name)) {
                return;
            }
        }
        jdbc.update("UPDATE aoa_process_list SET shenuser = ? WHERE process_id = ?", current + ";" + name, processId);
    }

    private LocalDateTime parseDateTime(Object value, boolean endOfDay) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim().replace('T', ' ');
        if (text.isEmpty()) {
            return null;
        }
        try {
            if (text.length() <= 10) {
                LocalDate date = LocalDate.parse(text);
                return endOfDay ? date.atTime(23, 59, 59) : date.atStartOfDay();
            }
            if (text.length() == 16) {
                return LocalDateTime.parse(text, DT);
            }
            return LocalDateTime.parse(text.substring(0, 19).replace(' ', 'T'));
        } catch (Exception e) {
            return null;
        }
    }

    private long waitedHours(Object applyTime) {
        LocalDateTime start = toLocalDateTime(applyTime);
        if (start == null) {
            return 0;
        }
        long minutes = java.time.Duration.between(start, LocalDateTime.now()).toMinutes();
        return Math.max(0, minutes / 60);
    }

    private LocalDateTime toLocalDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime();
        }
        if (value instanceof LocalDateTime) {
            return (LocalDateTime) value;
        }
        if (value instanceof java.util.Date) {
            return new Timestamp(((java.util.Date) value).getTime()).toLocalDateTime();
        }
        return null;
    }

    private String first(Map<String, Object> body, String... keys) {
        if (body == null) {
            return "";
        }
        for (String key : keys) {
            Object value = body.get(key);
            if (value != null && !String.valueOf(value).trim().isEmpty()) {
                return String.valueOf(value).trim();
            }
        }
        return "";
    }

    private String optString(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return "";
        }
        return String.valueOf(body.get(key)).trim();
    }

    private User user(Long userId) {
        if (userId == null) {
            return null;
        }
        return userDao.findById(userId).orElse(null);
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
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Map<String, Object> fail(Map<String, Object> result, String message) {
        result.put("success", false);
        result.put("message", message);
        return result;
    }

    private static class ProcessLookup {
        final Map<String, Object> process;
        final String error;

        private ProcessLookup(Map<String, Object> process, String error) {
            this.process = process;
            this.error = error;
        }

        static ProcessLookup ok(Map<String, Object> process) {
            return new ProcessLookup(process, null);
        }

        static ProcessLookup error(String error) {
            return new ProcessLookup(null, error);
        }
    }
}
