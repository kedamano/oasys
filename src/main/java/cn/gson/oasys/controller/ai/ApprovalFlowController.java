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

import cn.gson.oasys.ai.service.ApprovalActionService;

@RestController
@RequestMapping("/api/workspace")
public class ApprovalFlowController {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ApprovalActionService approvalActionService;

    @PostMapping("/approvals/{processId}/withdraw")
    public Map<String, Object> withdraw(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId) {
        return approvalActionService.withdraw(userId, processId, null);
    }

    @PostMapping("/approvals/{processId}/transfer")
    public Map<String, Object> transfer(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId,
            @RequestBody Map<String, Object> body) {
        return approvalActionService.transfer(userId, processId, null, body);
    }

    @PostMapping("/approvals/{processId}/add-approver")
    public Map<String, Object> addApprover(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId,
            @RequestBody Map<String, Object> body) {
        return approvalActionService.addApprover(userId, processId, null, body);
    }

    @PostMapping("/approvals/{processId}/urge")
    public Map<String, Object> urge(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId) {
        return approvalActionService.urge(userId, processId, null);
    }

    @GetMapping("/approval-delegations")
    public Map<String, Object> delegations(@SessionAttribute("userId") Long userId) {
        return approvalActionService.delegations(userId);
    }

    @PostMapping("/approval-delegations")
    public Map<String, Object> createDelegation(@SessionAttribute("userId") Long userId,
            @RequestBody Map<String, Object> body) {
        return approvalActionService.createDelegation(userId, body);
    }

    @DeleteMapping("/approval-delegations/{id}")
    public Map<String, Object> deleteDelegation(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return approvalActionService.deleteDelegation(userId, id);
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


}
