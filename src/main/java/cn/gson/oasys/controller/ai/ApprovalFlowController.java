package cn.gson.oasys.controller.ai;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import cn.gson.oasys.ai.service.EvidenceService;
import cn.gson.oasys.ai.service.WorkflowService;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.User;

@RestController
@RequestMapping("/api/workspace")
public class ApprovalFlowController {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserDao userDao;

    @Autowired
    private EvidenceService evidenceService;

    @Autowired
    private WorkflowService workflowService;

    @PostMapping("/approvals/{processId}/withdraw")
    public Map<String, Object> withdraw(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> process = processRow(processId);
        if (process == null) {
            return fail(result, "流程申请不存在");
        }
        Long applicantId = toLong(process.get("process_user_id"));
        if (applicantId == null || !applicantId.equals(userId)) {
            return fail(result, "只能撤回自己发起的申请");
        }
        Long statusId = toLong(process.get("status_id"));
        Integer runningWorkflow = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_workflow_instance WHERE process_id = ? AND status = 'running'", Integer.class, processId);
        boolean workflowRunning = runningWorkflow != null && runningWorkflow > 0;
        if (statusId == null || (statusId != 23L && !(statusId == 24L && workflowRunning))) {
            return fail(result, "当前状态不可撤回，仅未处理的申请可撤回");
        }
        jdbc.update("UPDATE aoa_process_list SET status_id = 30 WHERE process_id = ?", processId);
        if (workflowRunning) {
            workflowService.cancel(processId, userId);
        }
        jdbc.update("UPDATE aoa_reviewed SET status_id = 32, advice = '申请人已撤回申请', reviewed_time = NOW() "
                + "WHERE pro_id = ? AND status_id = 23", processId);
        jdbc.update("INSERT INTO aoa_reviewed (pro_id, user_id, status_id, advice, reviewed_time, del) "
                + "VALUES (?, ?, 30, '申请人撤回申请', NOW(), 0)", processId, userId);
        try {
            String payload = "process|" + processId + "|" + process.get("type_name") + "|" + process.get("process_name")
                    + "|撤回|" + userId + "|" + System.currentTimeMillis();
            evidenceService.record("process", processId, String.valueOf(process.get("process_name")), payload, userId);
        } catch (Exception ignored) {
            // evidence chain must never block withdrawal
        }
        result.put("success", true);
        result.put("processId", processId);
        result.put("message", "已撤回申请「" + process.get("process_name") + "」");
        return result;
    }

    @PostMapping("/approvals/{processId}/transfer")
    public Map<String, Object> transfer(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> process = processRow(processId);
        if (process == null) {
            return fail(result, "流程申请不存在");
        }
        Long statusId = toLong(process.get("status_id"));
        if (statusId == null || (statusId != 23L && statusId != 24L)) {
            return fail(result, "该申请已处理或已撤回，无法转办");
        }
        Map<String, Object> review = pendingReviewFor(processId, userId);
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
                Integer.class, processId, target.getUserId());
        if (exists != null && exists > 0) {
            return fail(result, target.getRealName() + " 已经是该申请的待审批人");
        }
        User me = user(userId);
        String advice = optString(body, "advice");
        String note = "转办给 " + target.getRealName() + (advice.isEmpty() ? "" : "：" + advice);
        jdbc.update("UPDATE aoa_reviewed SET status_id = 31, advice = ?, reviewed_time = NOW() WHERE reviewed_id = ?",
                note, toLong(review.get("reviewed_id")));
        jdbc.update("INSERT INTO aoa_reviewed (pro_id, user_id, status_id, del) VALUES (?, ?, 23, 0)",
                processId, target.getUserId());
        jdbc.update("UPDATE ai_workflow_task SET assignee_id = ? WHERE process_id = ? AND assignee_id = ? AND status = 'pending'",
                target.getUserId(), processId, userId);
        replaceShenuser(processId, me == null ? null : me.getRealName(), me == null ? null : me.getUserName(), target.getRealName());
        result.put("success", true);
        result.put("processId", processId);
        result.put("message", "已转办给 " + target.getRealName());
        return result;
    }

    @PostMapping("/approvals/{processId}/add-approver")
    public Map<String, Object> addApprover(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> process = processRow(processId);
        if (process == null) {
            return fail(result, "流程申请不存在");
        }
        Long statusId = toLong(process.get("status_id"));
        if (statusId == null || (statusId != 23L && statusId != 24L)) {
            return fail(result, "该申请已处理或已撤回，无法加签");
        }
        if (pendingReviewFor(processId, userId) == null) {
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
                Integer.class, processId, target.getUserId());
        if (exists != null && exists > 0) {
            return fail(result, target.getRealName() + " 已经是该申请的待审批人");
        }
        jdbc.update("INSERT INTO aoa_reviewed (pro_id, user_id, status_id, del) VALUES (?, ?, 23, 0)",
                processId, target.getUserId());
        List<Map<String, Object>> running = jdbc.queryForList(
                "SELECT id, current_node_ids FROM ai_workflow_instance WHERE process_id = ? AND status = 'running' ORDER BY id DESC LIMIT 1", processId);
        if (!running.isEmpty() && running.get(0).get("current_node_ids") != null) {
            Long instanceId = toLong(running.get(0).get("id"));
            String nodeId = String.valueOf(running.get(0).get("current_node_ids"));
            List<Map<String, Object>> nodeTask = jdbc.queryForList(
                    "SELECT node_name, node_type FROM ai_workflow_task WHERE instance_id = ? AND node_id = ? ORDER BY id LIMIT 1",
                    instanceId, nodeId);
            if (!nodeTask.isEmpty()) {
                jdbc.update("INSERT INTO ai_workflow_task (instance_id, process_id, node_id, node_name, node_type, assignee_id, status, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 'pending', NOW())",
                        instanceId, processId, nodeId, nodeTask.get(0).get("node_name"), nodeTask.get(0).get("node_type"), target.getUserId());
            }
        }
        appendShenuser(processId, target.getRealName());
        result.put("success", true);
        result.put("processId", processId);
        result.put("message", "已加签 " + target.getRealName() + " 协办审批");
        return result;
    }

    @PostMapping("/approvals/{processId}/urge")
    public Map<String, Object> urge(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> process = processRow(processId);
        if (process == null) {
            return fail(result, "流程申请不存在");
        }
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
                Integer.class, processId, userId);
        if (recent != null && recent > 0) {
            return fail(result, "1 小时内已催办过该申请，请稍后再试");
        }
        List<Map<String, Object>> reviewers = jdbc.queryForList(
                "SELECT r.user_id, u.real_name FROM aoa_reviewed r LEFT JOIN aoa_user u ON u.user_id = r.user_id "
                        + "WHERE r.pro_id = ? AND r.status_id = 23", processId);
        if (reviewers.isEmpty()) {
            return fail(result, "当前没有待处理的审批人");
        }
        User me = user(userId);
        String meName = me == null ? "申请人" : me.getRealName();
        String title = "【催办】" + meName + " 催办「" + process.get("process_name") + "」";
        String content = meName + " 提醒你尽快处理「" + process.get("type_name") + "」申请「"
                + process.get("process_name") + "」，该申请已等待 " + waitedHours(process.get("apply_time")) + " 小时。";
        int urged = 0;
        for (Map<String, Object> reviewer : reviewers) {
            Long reviewerId = toLong(reviewer.get("user_id"));
            if (reviewerId == null) {
                continue;
            }
            jdbc.update("INSERT INTO aoa_notice_list (title, content, notice_time, modify_time, user_id, status_id, type_id, is_top) "
                    + "VALUES (?, ?, NOW(), NOW(), ?, 1, 15, 0)", title, content, userId);
            Long noticeId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            jdbc.update("INSERT INTO aoa_notice_user_relation (relatin_notice_id, relatin_user_id, is_read) VALUES (?, ?, 0)",
                    noticeId, reviewerId);
            urged++;
        }
        jdbc.update("INSERT INTO ai_approval_urge (process_id, user_id, created_at) VALUES (?, ?, NOW())", processId, userId);
        result.put("success", true);
        result.put("processId", processId);
        result.put("urged", urged);
        result.put("message", "已催办 " + urged + " 位审批人");
        return result;
    }

    @GetMapping("/approval-delegations")
    public Map<String, Object> delegations(@SessionAttribute("userId") Long userId) {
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

    @PostMapping("/approval-delegations")
    public Map<String, Object> createDelegation(@SessionAttribute("userId") Long userId,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        User target = resolveTarget(body);
        if (target == null) {
            return fail(result, "请选择代理人");
        }
        if (target.getUserId().equals(userId)) {
            return fail(result, "不能委托给自己");
        }
        LocalDateTime start = parseDateTime(body == null ? null : body.get("startTime"), false);
        LocalDateTime end = parseDateTime(body == null ? null : body.get("endTime"), true);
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
        jdbc.update("INSERT INTO ai_approval_delegation (user_id, delegate_user_id, start_time, end_time, type_name, enabled, created_at) "
                + "VALUES (?, ?, ?, ?, ?, 1, NOW())",
                userId, target.getUserId(), Timestamp.valueOf(start), Timestamp.valueOf(end),
                typeName.isEmpty() ? null : typeName);
        result.put("success", true);
        result.put("message", "已委托 " + target.getRealName() + " 在 " + start.format(DT) + " ~ " + end.format(DT) + " 代为审批");
        return result;
    }

    @DeleteMapping("/approval-delegations/{id}")
    public Map<String, Object> deleteDelegation(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        int deleted = jdbc.update("DELETE FROM ai_approval_delegation WHERE id = ? AND user_id = ?", id, userId);
        result.put("success", deleted > 0);
        result.put("message", deleted > 0 ? "已取消委托" : "委托不存在");
        return result;
    }

    @GetMapping("/approval-analytics")
    public Map<String, Object> analytics(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            Map<String, Object> totalsRow = jdbc.queryForMap(
                    "SELECT COUNT(*) AS total, COALESCE(SUM(status_id = 23), 0) AS pending, "
                            + "COALESCE(SUM(status_id = 24), 0) AS processing, COALESCE(SUM(status_id = 25), 0) AS approved, "
                            + "COALESCE(SUM(status_id = 26), 0) AS rejected, COALESCE(SUM(status_id = 30), 0) AS withdrawn "
                            + "FROM aoa_process_list");
            Map<String, Object> totals = new LinkedHashMap<>();
            totals.put("total", num(totalsRow.get("total")));
            totals.put("pending", num(totalsRow.get("pending")));
            totals.put("processing", num(totalsRow.get("processing")));
            totals.put("approved", num(totalsRow.get("approved")));
            totals.put("rejected", num(totalsRow.get("rejected")));
            totals.put("withdrawn", num(totalsRow.get("withdrawn")));
            result.put("totals", totals);

            Double avgHours = jdbc.queryForObject(
                    "SELECT ROUND(AVG(TIMESTAMPDIFF(MINUTE, p.apply_time, d.decided_at)) / 60, 1) "
                            + "FROM aoa_process_list p JOIN (SELECT pro_id, MAX(reviewed_time) AS decided_at "
                            + "FROM aoa_reviewed WHERE status_id IN (25, 26) GROUP BY pro_id) d ON d.pro_id = p.process_id "
                            + "WHERE p.status_id IN (25, 26) AND p.apply_time IS NOT NULL AND d.decided_at IS NOT NULL",
                    Double.class);
            result.put("avgApprovalHours", avgHours == null ? 0 : avgHours);
            result.put("overduePending", num(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM aoa_process_list WHERE status_id IN (23, 24) "
                            + "AND apply_time < DATE_SUB(NOW(), INTERVAL 24 HOUR)", Long.class)));

            List<Map<String, Object>> byType = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT p.type_name AS type, COUNT(*) AS total, "
                            + "COALESCE(SUM(p.status_id IN (23, 24)), 0) AS pending, "
                            + "COALESCE(SUM(p.status_id = 25), 0) AS approved, "
                            + "COALESCE(SUM(p.status_id = 26), 0) AS rejected, "
                            + "ROUND(AVG(CASE WHEN p.status_id IN (25, 26) AND d.decided_at IS NOT NULL "
                            + "THEN TIMESTAMPDIFF(MINUTE, p.apply_time, d.decided_at) END) / 60, 1) AS avgHours "
                            + "FROM aoa_process_list p LEFT JOIN (SELECT pro_id, MAX(reviewed_time) AS decided_at "
                            + "FROM aoa_reviewed WHERE status_id IN (25, 26) GROUP BY pro_id) d ON d.pro_id = p.process_id "
                            + "GROUP BY p.type_name ORDER BY total DESC")) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("type", row.get("type") == null ? "未分类" : row.get("type"));
                item.put("total", num(row.get("total")));
                item.put("pending", num(row.get("pending")));
                item.put("approved", num(row.get("approved")));
                item.put("rejected", num(row.get("rejected")));
                item.put("avgHours", row.get("avgHours") == null ? 0 : ((Number) row.get("avgHours")).doubleValue());
                byType.add(item);
            }
            result.put("byType", byType);

            List<Map<String, Object>> byApprover = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT u.real_name AS name, COUNT(*) AS handled, COALESCE(SUM(r.status_id = 25), 0) AS approved, "
                            + "COALESCE(SUM(r.status_id = 26), 0) AS rejected, "
                            + "ROUND(AVG(TIMESTAMPDIFF(MINUTE, p.apply_time, r.reviewed_time)) / 60, 1) AS avgHours "
                            + "FROM aoa_reviewed r JOIN aoa_process_list p ON p.process_id = r.pro_id "
                            + "LEFT JOIN aoa_user u ON u.user_id = r.user_id "
                            + "WHERE r.status_id IN (25, 26) AND r.reviewed_time IS NOT NULL AND p.apply_time IS NOT NULL "
                            + "GROUP BY r.user_id, u.real_name ORDER BY handled DESC LIMIT 10")) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", row.get("name") == null ? "未知" : row.get("name"));
                item.put("handled", num(row.get("handled")));
                item.put("approved", num(row.get("approved")));
                item.put("rejected", num(row.get("rejected")));
                item.put("avgHours", row.get("avgHours") == null ? 0 : ((Number) row.get("avgHours")).doubleValue());
                byApprover.add(item);
            }
            result.put("byApprover", byApprover);

            List<Map<String, Object>> pendingByApprover = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT u.real_name AS name, COUNT(*) AS pending, "
                            + "COALESCE(SUM(p.apply_time < DATE_SUB(NOW(), INTERVAL 24 HOUR)), 0) AS overdue "
                            + "FROM aoa_reviewed r JOIN aoa_process_list p ON p.process_id = r.pro_id "
                            + "LEFT JOIN aoa_user u ON u.user_id = r.user_id "
                            + "WHERE r.status_id = 23 AND p.status_id IN (23, 24) "
                            + "GROUP BY r.user_id, u.real_name ORDER BY pending DESC LIMIT 10")) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", row.get("name") == null ? "未知" : row.get("name"));
                item.put("pending", num(row.get("pending")));
                item.put("overdue", num(row.get("overdue")));
                pendingByApprover.add(item);
            }
            result.put("pendingByApprover", pendingByApprover);

            Map<String, Long> dayCounts = new LinkedHashMap<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT DATE(apply_time) AS d, COUNT(*) AS c FROM aoa_process_list "
                            + "WHERE apply_time >= DATE_SUB(CURDATE(), INTERVAL 6 DAY) GROUP BY DATE(apply_time)")) {
                Object d = row.get("d");
                String key = d == null ? "" : d.toString().substring(0, Math.min(10, d.toString().length()));
                dayCounts.put(key, num(row.get("c")));
            }
            List<Map<String, Object>> trend = new ArrayList<>();
            LocalDate today = LocalDate.now();
            for (int i = 6; i >= 0; i--) {
                LocalDate day = today.minusDays(i);
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("day", day.format(DateTimeFormatter.ofPattern("MM-dd")));
                item.put("count", dayCounts.getOrDefault(day.toString(), 0L));
                trend.add(item);
            }
            result.put("trend", trend);

            List<Map<String, Object>> bottlenecks = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT p.process_id AS id, p.process_name AS title, p.type_name AS type, "
                            + "u.real_name AS applicant, p.apply_time AS applyTime, p.shenuser AS approver, "
                            + "TIMESTAMPDIFF(HOUR, p.apply_time, NOW()) AS hours "
                            + "FROM aoa_process_list p LEFT JOIN aoa_user u ON u.user_id = p.process_user_id "
                            + "WHERE p.status_id IN (23, 24) AND p.apply_time < DATE_SUB(NOW(), INTERVAL 24 HOUR) "
                            + "ORDER BY p.apply_time ASC LIMIT 10")) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", toLong(row.get("id")));
                item.put("title", row.get("title"));
                item.put("type", row.get("type"));
                item.put("applicant", row.get("applicant"));
                item.put("applyTime", fmt(row.get("applyTime")));
                item.put("approver", row.get("approver"));
                item.put("hours", num(row.get("hours")));
                bottlenecks.add(item);
            }
            result.put("bottlenecks", bottlenecks);
            result.put("success", true);
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "加载流程效率分析失败：" + e.getMessage());
        }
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
        item.put("enabled", num(row.get("enabled")) == 1L);
        item.put("active", num(row.get("enabled")) == 1L && isActive(row.get("start_time"), row.get("end_time")));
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
        return null;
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
        Long userId = toLong(body.get("toUserId") != null ? body.get("toUserId") : body.get("userId"));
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
        List<User> matches = userDao.findbyUserNameLike(key, org.springframework.data.domain.PageRequest.of(0, 1)).getContent();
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

    private String fmt(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime().format(DT);
        }
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).format(DT);
        }
        if (value instanceof java.util.Date) {
            return new Timestamp(((java.util.Date) value).getTime()).toLocalDateTime().format(DT);
        }
        return String.valueOf(value);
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

    private long num(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Boolean) {
            return ((Boolean) value) ? 1L : 0L;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private Map<String, Object> fail(Map<String, Object> result, String message) {
        result.put("success", false);
        result.put("message", message);
        return result;
    }
}
