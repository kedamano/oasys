package cn.gson.oasys.ai.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * Attendance fix requests (补卡申请): employees submit a missed clock-in/out,
 * managers (role_id <= 4) approve or reject, employees may withdraw pending
 * requests.
 */
@Service
public class AttendanceFixService {

    private static final Logger logger = LoggerFactory.getLogger(AttendanceFixService.class);
    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String SELECT_COLUMNS = "SELECT f.id, f.user_id, f.fix_date, f.fix_time, f.fix_type, f.reason, f.status, "
            + "f.approver_name, f.approve_comment, f.approved_at, f.created_at, "
            + "COALESCE(u.real_name, '') AS applicant, COALESCE(d.dept_name, '') AS dept "
            + "FROM ai_attendance_fix f LEFT JOIN aoa_user u ON u.user_id = f.user_id "
            + "LEFT JOIN aoa_dept d ON d.dept_id = u.dept_id ";

    @Autowired
    private JdbcTemplate jdbc;

    public Map<String, Object> submit(Long userId, Map<String, Object> body) {
        if (body == null) {
            return error("请求参数不正确");
        }
        String dateText = firstString(body, "fixDate", "fix_date");
        LocalDate today = LocalDate.now(OaToolSupport.ZONE);
        LocalDate fixDate;
        if (dateText.isEmpty()) {
            return error("请选择补卡日期");
        }
        try {
            fixDate = LocalDate.parse(dateText, DATE);
        } catch (Exception e) {
            return error("补卡日期格式应为 yyyy-MM-dd");
        }
        if (fixDate.isAfter(today)) {
            return error("补卡日期不能晚于今天");
        }
        if (fixDate.isBefore(today.minusDays(30))) {
            return error("只能为最近 30 天内的日期补卡");
        }
        String fixTime = firstString(body, "fixTime", "fix_time");
        if (fixTime.isEmpty()) {
            return error("请填写补卡时间");
        }
        if (!fixTime.matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            return error("补卡时间格式应为 HH:mm");
        }
        String fixType = firstString(body, "fixType", "fix_type");
        if (fixType.isEmpty()) {
            fixType = "上班";
        }
        if (!"上班".equals(fixType) && !"下班".equals(fixType)) {
            return error("补卡类型只能是 上班 / 下班");
        }
        String reason = firstString(body, "reason");
        if (reason.isEmpty()) {
            return error("请填写补卡原因");
        }
        if (reason.length() > 500) {
            return error("补卡原因不能超过 500 个字");
        }
        int duplicates = safeCount(
                "SELECT COUNT(*) FROM ai_attendance_fix WHERE user_id = ? AND fix_date = ? AND fix_type = ? AND status IN ('pending', 'approved')",
                userId, java.sql.Date.valueOf(fixDate), fixType);
        if (duplicates > 0) {
            return error("该日期已存在待审批或已通过的补卡申请");
        }
        try {
            jdbc.update(
                    "INSERT INTO ai_attendance_fix (user_id, fix_date, fix_time, fix_type, reason, status, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, NOW())",
                    userId, java.sql.Date.valueOf(fixDate), fixTime, fixType, reason, "pending");
        } catch (Exception e) {
            logger.warn("Failed to submit attendance fix: {}", e.getMessage());
            return error("提交补卡申请失败");
        }
        Map<String, Object> item = latestOf(userId, fixDate, fixType);
        String applicant = item == null ? userName(userId) : str(item.get("applicant"));
        notifyAdmins(userId, "【补卡申请】" + (applicant.isEmpty() ? "员工" : applicant) + " 提交了补卡申请",
                "补卡日期：" + fixDate + " " + fixTime + "（" + fixType + "）；原因：" + reason
                        + "。可在待办工作台或考勤页审批。");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("message", "补卡申请已提交");
        result.put("item", item);
        return result;
    }

    public Map<String, Object> list(Long userId) {
        List<Map<String, Object>> items = new ArrayList<>();
        int pendingCount = 0;
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    SELECT_COLUMNS + "WHERE f.user_id = ? ORDER BY f.fix_date DESC, f.id DESC LIMIT 50", userId);
            for (Map<String, Object> row : rows) {
                Map<String, Object> item = toItem(row);
                if ("pending".equals(item.get("status"))) {
                    pendingCount++;
                }
                items.add(item);
            }
        } catch (Exception e) {
            logger.warn("Failed to load attendance fixes: {}", e.getMessage());
        }
        boolean admin = isAdmin(userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("items", items);
        result.put("pendingCount", pendingCount);
        result.put("canApprove", admin);
        if (admin) {
            List<Map<String, Object>> pendingApprovals = new ArrayList<>();
            List<Map<String, Object>> processedApprovals = new ArrayList<>();
            try {
                for (Map<String, Object> row : jdbc.queryForList(
                        SELECT_COLUMNS + "WHERE f.status = 'pending' ORDER BY f.created_at ASC, f.id ASC LIMIT 100")) {
                    pendingApprovals.add(toItem(row));
                }
                for (Map<String, Object> row : jdbc.queryForList(
                        SELECT_COLUMNS + "WHERE f.status IN ('approved', 'rejected') ORDER BY f.approved_at DESC, f.id DESC LIMIT 20")) {
                    processedApprovals.add(toItem(row));
                }
            } catch (Exception e) {
                logger.warn("Failed to load attendance fix approvals: {}", e.getMessage());
            }
            result.put("pendingApprovals", pendingApprovals);
            result.put("processedApprovals", processedApprovals);
        }
        return result;
    }

    public Map<String, Object> approve(Long adminId, Long id, Boolean approve, String comment) {
        if (!isAdmin(adminId)) {
            return error("仅管理员可审批补卡申请");
        }
        Map<String, Object> row = loadById(id);
        if (row == null) {
            return error("补卡申请不存在");
        }
        if (!"pending".equals(str(row.get("status")))) {
            return error("该申请已处理");
        }
        Long ownerId = toLong(row.get("user_id"));
        if (ownerId != null && ownerId.equals(adminId)) {
            return error("不能审批自己的补卡申请");
        }
        boolean pass = approve == null || approve;
        String opinion = comment == null ? "" : comment.trim();
        if (opinion.length() > 255) {
            return error("审批意见不能超过 255 个字");
        }
        try {
            int updated = jdbc.update(
                    "UPDATE ai_attendance_fix SET status = ?, approver_id = ?, approver_name = ?, approve_comment = ?, "
                            + "approved_at = NOW() WHERE id = ? AND status = 'pending'",
                    pass ? "approved" : "rejected", adminId, userName(adminId), opinion, id);
            if (updated == 0) {
                return error("该申请已处理");
            }
        } catch (Exception e) {
            logger.warn("Failed to approve attendance fix {}: {}", id, e.getMessage());
            return error("审批补卡申请失败");
        }
        Map<String, Object> item = toItem(loadById(id));
        if (ownerId != null && item != null) {
            String approver = userName(adminId);
            notifyUser(adminId, ownerId, pass ? "【补卡审批】补卡申请已通过" : "【补卡审批】补卡申请被驳回",
                    "补卡日期：" + str(item.get("fixDate")) + " " + str(item.get("fixTime")) + "（" + str(item.get("fixType"))
                            + "）；审批人：" + (approver.isEmpty() ? "管理员" : approver)
                            + (opinion.isEmpty() ? "" : "；意见：" + opinion));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("message", pass ? "已通过补卡申请" : "已驳回补卡申请");
        result.put("item", item);
        return result;
    }

    public Map<String, Object> cancel(Long userId, Long id) {
        Map<String, Object> row = loadById(id);
        if (row == null) {
            return error("补卡申请不存在");
        }
        Long ownerId = toLong(row.get("user_id"));
        if (ownerId == null || !ownerId.equals(userId)) {
            return error("补卡申请不存在或无权撤回");
        }
        if (!"pending".equals(str(row.get("status")))) {
            return error("只能撤回待审批的补卡申请");
        }
        try {
            int updated = jdbc.update("DELETE FROM ai_attendance_fix WHERE id = ? AND user_id = ? AND status = 'pending'", id,
                    userId);
            if (updated == 0) {
                return error("只能撤回待审批的补卡申请");
            }
        } catch (Exception e) {
            logger.warn("Failed to cancel attendance fix {}: {}", id, e.getMessage());
            return error("撤回补卡申请失败");
        }
        return OaToolSupport.map("success", true, "message", "补卡申请已撤回");
    }

    // ---------- helpers ----------

    private Map<String, Object> latestOf(Long userId, LocalDate fixDate, String fixType) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    SELECT_COLUMNS + "WHERE f.user_id = ? AND f.fix_date = ? AND f.fix_type = ? ORDER BY f.id DESC LIMIT 1",
                    userId, java.sql.Date.valueOf(fixDate), fixType);
            if (!rows.isEmpty()) {
                return toItem(rows.get(0));
            }
        } catch (Exception e) {
            logger.warn("Failed to reload submitted attendance fix: {}", e.getMessage());
        }
        return null;
    }

    private Map<String, Object> loadById(Long id) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(SELECT_COLUMNS + "WHERE f.id = ?", id);
            return rows.isEmpty() ? null : rows.get(0);
        } catch (Exception e) {
            logger.warn("Failed to load attendance fix {}: {}", id, e.getMessage());
            return null;
        }
    }

    private Map<String, Object> toItem(Map<String, Object> row) {
        if (row == null) {
            return null;
        }
        String status = str(row.get("status"));
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", toLong(row.get("id")));
        item.put("userId", toLong(row.get("user_id")));
        item.put("applicant", str(row.get("applicant")));
        item.put("dept", str(row.get("dept")));
        item.put("fixDate", fmtDate(row.get("fix_date")));
        item.put("fixTime", str(row.get("fix_time")));
        item.put("fixType", str(row.get("fix_type")));
        item.put("reason", str(row.get("reason")));
        item.put("status", status);
        item.put("statusLabel", statusLabel(status));
        item.put("approverName", str(row.get("approver_name")));
        item.put("approveComment", str(row.get("approve_comment")));
        item.put("approvedAt", fmtDateTime(row.get("approved_at")));
        item.put("createdAt", fmtDateTime(row.get("created_at")));
        return item;
    }

    private String statusLabel(String status) {
        if ("approved".equals(status)) {
            return "已通过";
        }
        if ("rejected".equals(status)) {
            return "已驳回";
        }
        return "待审批";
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

    private void notifyAdmins(Long fromUserId, String title, String content) {
        try {
            List<Map<String, Object>> admins = jdbc.queryForList(
                    "SELECT user_id FROM aoa_user WHERE role_id <= 4 AND user_id <> ?", fromUserId);
            for (Map<String, Object> admin : admins) {
                Long adminId = toLong(admin.get("user_id"));
                if (adminId != null && !adminId.equals(fromUserId)) {
                    insertNotice(fromUserId, adminId, title, content);
                }
            }
        } catch (Exception e) {
            logger.warn("Failed to notify attendance fix admins: {}", e.getMessage());
        }
    }

    private void notifyUser(Long fromUserId, Long toUserId, String title, String content) {
        if (toUserId == null || toUserId.equals(fromUserId)) {
            return;
        }
        insertNotice(fromUserId, toUserId, title, content);
    }

    private void insertNotice(Long fromUserId, Long toUserId, String title, String content) {
        try {
            jdbc.update(
                    "INSERT INTO aoa_notice_list (title, content, notice_time, modify_time, user_id, status_id, type_id, is_top) "
                            + "VALUES (?, ?, NOW(), NOW(), ?, 1, 15, 0)",
                    title, content, fromUserId);
            Long noticeId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            if (noticeId == null) {
                return;
            }
            jdbc.update("INSERT INTO aoa_notice_user_relation (relatin_notice_id, relatin_user_id, is_read) VALUES (?, ?, 0)",
                    noticeId, toUserId);
        } catch (Exception e) {
            logger.warn("Failed to create attendance fix notice: {}", e.getMessage());
        }
    }

    private int safeCount(String sql, Object... args) {
        try {
            Integer value = jdbc.queryForObject(sql, Integer.class, args);
            return value == null ? 0 : value;
        } catch (Exception e) {
            logger.warn("Attendance fix count query failed: {}", e.getMessage());
            return 0;
        }
    }

    private String firstString(Map<String, Object> body, String... keys) {
        for (String key : keys) {
            Object value = body.get(key);
            if (value != null) {
                String text = String.valueOf(value).trim();
                if (!text.isEmpty()) {
                    return text;
                }
            }
        }
        return "";
    }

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

    private String fmtDate(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof java.sql.Date) {
            return ((java.sql.Date) value).toLocalDate().format(DATE);
        }
        if (value instanceof LocalDate) {
            return ((LocalDate) value).format(DATE);
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime().format(DATE);
        }
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).format(DATE);
        }
        if (value instanceof java.util.Date) {
            return Instant.ofEpochMilli(((java.util.Date) value).getTime()).atZone(OaToolSupport.ZONE).toLocalDate()
                    .format(DATE);
        }
        String text = String.valueOf(value).trim();
        return text.length() > 10 ? text.substring(0, 10) : text;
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
