package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.tool.OaToolSupport;

class AttendanceFixServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> fixes = new ArrayList<>();
        final List<Map<String, Object>> users = new ArrayList<>();
        final List<Map<String, Object>> depts = new ArrayList<>();
        final List<Map<String, Object>> notices = new ArrayList<>();
        final List<Map<String, Object>> relations = new ArrayList<>();
        long nextId = 1;
        long nextNoticeId = 100;

        @Override
        public List<Map<String, Object>> queryForList(String sql) {
            return queryForList(sql, new Object[0]);
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            if (sql.startsWith("SELECT f.id, f.user_id")) {
                List<Map<String, Object>> out = new ArrayList<>();
                if (sql.contains("WHERE f.user_id = ? ORDER BY f.fix_date DESC")) {
                    long userId = toLong(args[0]);
                    for (Map<String, Object> row : fixes) {
                        if (toLong(row.get("user_id")) == userId) {
                            out.add(enrich(row));
                        }
                    }
                    out.sort((a, b) -> {
                        int cmp = String.valueOf(b.get("fix_date")).compareTo(String.valueOf(a.get("fix_date")));
                        return cmp != 0 ? cmp : Long.compare(toLong(b.get("id")), toLong(a.get("id")));
                    });
                    return out.size() > 50 ? out.subList(0, 50) : out;
                }
                if (sql.contains("WHERE f.status = 'pending' ORDER BY f.created_at ASC")) {
                    for (Map<String, Object> row : fixes) {
                        if ("pending".equals(String.valueOf(row.get("status")))) {
                            out.add(enrich(row));
                        }
                    }
                    return out;
                }
                if (sql.contains("WHERE f.status IN ('approved', 'rejected')")) {
                    for (Map<String, Object> row : fixes) {
                        String status = String.valueOf(row.get("status"));
                        if ("approved".equals(status) || "rejected".equals(status)) {
                            out.add(enrich(row));
                        }
                    }
                    return out;
                }
                if (sql.contains("WHERE f.user_id = ? AND f.fix_date = ? AND f.fix_type = ?")) {
                    long userId = toLong(args[0]);
                    String date = String.valueOf(args[1]);
                    String type = String.valueOf(args[2]);
                    Map<String, Object> latest = null;
                    for (Map<String, Object> row : fixes) {
                        if (toLong(row.get("user_id")) == userId && date.equals(String.valueOf(row.get("fix_date")))
                                && type.equals(String.valueOf(row.get("fix_type")))) {
                            latest = row;
                        }
                    }
                    if (latest != null) {
                        out.add(enrich(latest));
                    }
                    return out;
                }
                if (sql.contains("WHERE f.id = ?")) {
                    long id = toLong(args[0]);
                    for (Map<String, Object> row : fixes) {
                        if (toLong(row.get("id")) == id) {
                            out.add(enrich(row));
                        }
                    }
                    return out;
                }
                return out;
            }
            if (sql.startsWith("SELECT role_id FROM aoa_user WHERE user_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> user : users) {
                    if (toLong(user.get("user_id")) == toLong(args[0])) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("role_id", user.get("role_id"));
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT user_id FROM aoa_user WHERE role_id <= 4 AND user_id <> ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> user : users) {
                    if (toLong(user.get("role_id")) <= 4L && toLong(user.get("user_id")) != toLong(args[0])) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("user_id", user.get("user_id"));
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT real_name FROM aoa_user WHERE user_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> user : users) {
                    if (toLong(user.get("user_id")) == toLong(args[0])) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("real_name", user.get("real_name"));
                        out.add(row);
                    }
                }
                return out;
            }
            return new ArrayList<>();
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType) {
            return queryForObject(sql, requiredType, new Object[0]);
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (sql.startsWith("SELECT LAST_INSERT_ID()")) {
                return requiredType.cast(notices.isEmpty() ? null : notices.get(notices.size() - 1).get("notice_id"));
            }
            if (sql.startsWith("SELECT COUNT(*) FROM ai_attendance_fix WHERE user_id = ? AND fix_date = ? AND fix_type = ?")) {
                long userId = toLong(args[0]);
                String date = String.valueOf(args[1]);
                String type = String.valueOf(args[2]);
                int count = 0;
                for (Map<String, Object> row : fixes) {
                    String status = String.valueOf(row.get("status"));
                    if (toLong(row.get("user_id")) == userId && date.equals(String.valueOf(row.get("fix_date")))
                            && type.equals(String.valueOf(row.get("fix_type")))
                            && ("pending".equals(status) || "approved".equals(status))) {
                        count++;
                    }
                }
                return requiredType.cast(count);
            }
            return null;
        }

        @Override
        public int update(String sql, Object... args) {
            if (sql.startsWith("INSERT INTO ai_attendance_fix")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", nextId++);
                row.put("user_id", args[0]);
                row.put("fix_date", String.valueOf(args[1]));
                row.put("fix_time", args[2]);
                row.put("fix_type", args[3]);
                row.put("reason", args[4]);
                row.put("status", args[5]);
                row.put("created_at", "2027-01-01 15:00");
                fixes.add(row);
                return 1;
            }
            if (sql.startsWith("UPDATE ai_attendance_fix SET status = ?")) {
                long id = toLong(args[4]);
                for (Map<String, Object> row : fixes) {
                    if (toLong(row.get("id")) == id && "pending".equals(String.valueOf(row.get("status")))) {
                        row.put("status", args[0]);
                        row.put("approver_id", args[1]);
                        row.put("approver_name", args[2]);
                        row.put("approve_comment", args[3]);
                        row.put("approved_at", "2027-01-01 16:00");
                        return 1;
                    }
                }
                return 0;
            }
            if (sql.startsWith("INSERT INTO aoa_notice_list")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("notice_id", nextNoticeId++);
                row.put("title", args[0]);
                row.put("content", args[1]);
                row.put("user_id", args[2]);
                notices.add(row);
                return 1;
            }
            if (sql.startsWith("INSERT INTO aoa_notice_user_relation")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("relatin_notice_id", args[0]);
                row.put("relatin_user_id", args[1]);
                relations.add(row);
                return 1;
            }
            if (sql.startsWith("DELETE FROM ai_attendance_fix WHERE id = ? AND user_id = ? AND status = 'pending'")) {
                long id = toLong(args[0]);
                long userId = toLong(args[1]);
                boolean removed = fixes.removeIf(row -> toLong(row.get("id")) == id && toLong(row.get("user_id")) == userId
                        && "pending".equals(String.valueOf(row.get("status"))));
                return removed ? 1 : 0;
            }
            return 0;
        }

        private Map<String, Object> enrich(Map<String, Object> row) {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            String name = "";
            String dept = "";
            for (Map<String, Object> user : users) {
                if (toLong(user.get("user_id")) == toLong(row.get("user_id"))) {
                    name = String.valueOf(user.get("real_name"));
                    for (Map<String, Object> d : depts) {
                        if (toLong(d.get("dept_id")) == toLong(user.get("dept_id"))) {
                            dept = String.valueOf(d.get("dept_name"));
                        }
                    }
                }
            }
            copy.put("applicant", name);
            copy.put("dept", dept);
            return copy;
        }

        private long toLong(Object value) {
            if (value instanceof Number) {
                return ((Number) value).longValue();
            }
            return Long.parseLong(String.valueOf(value).trim());
        }
    }

    private FakeJdbc jdbc;
    private AttendanceFixService service;
    private final LocalDate today = LocalDate.now(OaToolSupport.ZONE);
    private String yesterday;
    private String future;
    private String oldDate;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        service = new AttendanceFixService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        yesterday = today.minusDays(1).toString();
        future = today.plusDays(1).toString();
        oldDate = today.minusDays(40).toString();

        jdbc.depts.add(dept(2L, "研发部"));
        jdbc.users.add(user(4L, "李明", 4L, 2L));
        jdbc.users.add(user(5L, "小罗", 4L, 2L));
        jdbc.users.add(user(10L, "无双", 5L, 2L));
    }

    private Map<String, Object> user(Long id, String name, Long roleId, Long deptId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("user_id", id);
        row.put("real_name", name);
        row.put("role_id", roleId);
        row.put("dept_id", deptId);
        return row;
    }

    private Map<String, Object> dept(Long id, String name) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("dept_id", id);
        row.put("dept_name", name);
        return row;
    }

    private Map<String, Object> body(String date, String time, String type, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fixDate", date);
        body.put("fixTime", time);
        body.put("fixType", type);
        body.put("reason", reason);
        return body;
    }

    private Map<String, Object> insertFix(Long userId, String date, String time, String type, String reason, String status) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", jdbc.nextId++);
        row.put("user_id", userId);
        row.put("fix_date", date);
        row.put("fix_time", time);
        row.put("fix_type", type);
        row.put("reason", reason);
        row.put("status", status);
        row.put("created_at", "2026-12-30 09:00");
        jdbc.fixes.add(row);
        return row;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> item(Map<String, Object> result) {
        return (Map<String, Object>) result.get("item");
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> items(Map<String, Object> result) {
        return (List<Map<String, Object>>) result.get("items");
    }

    @Test
    void submitValidatesFields() {
        assertEquals("请选择补卡日期", service.submit(10L, body("", "09:00", "上班", "忘记打卡")).get("message"));
        assertEquals("补卡日期格式应为 yyyy-MM-dd", service.submit(10L, body("2027/01/01", "09:00", "上班", "忘记打卡")).get("message"));
        assertEquals("补卡日期不能晚于今天", service.submit(10L, body(future, "09:00", "上班", "忘记打卡")).get("message"));
        assertEquals("只能为最近 30 天内的日期补卡", service.submit(10L, body(oldDate, "09:00", "上班", "忘记打卡")).get("message"));
        assertEquals("请填写补卡时间", service.submit(10L, body(yesterday, "", "上班", "忘记打卡")).get("message"));
        assertEquals("补卡时间格式应为 HH:mm", service.submit(10L, body(yesterday, "9点", "上班", "忘记打卡")).get("message"));
        assertEquals("补卡时间格式应为 HH:mm", service.submit(10L, body(yesterday, "25:00", "上班", "忘记打卡")).get("message"));
        assertEquals("补卡类型只能是 上班 / 下班", service.submit(10L, body(yesterday, "09:00", "午休", "忘记打卡")).get("message"));
        assertEquals("请填写补卡原因", service.submit(10L, body(yesterday, "09:00", "上班", "  ")).get("message"));
        assertEquals(false, service.submit(10L, body(yesterday, "09:00", "上班", repeat("因", 600))).get("success"));
        assertTrue(jdbc.fixes.isEmpty());
    }

    @Test
    void submitCreatesPendingRequestAndBlocksDuplicates() {
        Map<String, Object> result = service.submit(10L, body(yesterday, "09:00", "", "忘记打卡"));

        assertEquals(true, result.get("success"));
        assertEquals("补卡申请已提交", result.get("message"));
        Map<String, Object> item = item(result);
        assertEquals("无双", item.get("applicant"));
        assertEquals("研发部", item.get("dept"));
        assertEquals(yesterday, item.get("fixDate"));
        assertEquals("09:00", item.get("fixTime"));
        assertEquals("上班", item.get("fixType"));
        assertEquals("pending", item.get("status"));
        assertEquals("待审批", item.get("statusLabel"));
        assertEquals("忘记打卡", item.get("reason"));
        assertEquals(1, jdbc.fixes.size());

        Map<String, Object> duplicate = service.submit(10L, body(yesterday, "09:10", "上班", "再次提交"));
        assertEquals(false, duplicate.get("success"));
        assertEquals("该日期已存在待审批或已通过的补卡申请", duplicate.get("message"));

        Map<String, Object> otherType = service.submit(10L, body(yesterday, "18:00", "下班", "下班也忘了"));
        assertEquals(true, otherType.get("success"));
        assertEquals(2, jdbc.fixes.size());
    }

    @Test
    void listShowsOwnItemsAndAdminApprovals() {
        insertFix(10L, yesterday, "09:00", "上班", "忘记打卡", "pending");
        insertFix(10L, today.minusDays(2).toString(), "18:00", "下班", "设备故障", "approved");

        Map<String, Object> normal = service.list(10L);
        assertEquals(true, normal.get("success"));
        assertEquals(2, items(normal).size());
        assertEquals(1, normal.get("pendingCount"));
        assertEquals(false, normal.get("canApprove"));
        assertEquals(null, normal.get("pendingApprovals"));

        Map<String, Object> admin = service.list(4L);
        assertEquals(true, admin.get("canApprove"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> pending = (List<Map<String, Object>>) admin.get("pendingApprovals");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> processed = (List<Map<String, Object>>) admin.get("processedApprovals");
        assertEquals(1, pending.size());
        assertEquals("无双", pending.get(0).get("applicant"));
        assertEquals(1, processed.size());
        assertEquals("已通过", processed.get(0).get("statusLabel"));
        assertTrue(items(admin).isEmpty());
    }

    @Test
    void approveRequiresAdminAndNotSelf() {
        Map<String, Object> row = insertFix(10L, yesterday, "09:00", "上班", "忘记打卡", "pending");
        long id = ((Number) row.get("id")).longValue();

        assertEquals("仅管理员可审批补卡申请", service.approve(10L, id, true, "").get("message"));
        assertEquals("补卡申请不存在", service.approve(4L, 999L, true, "").get("message"));

        Map<String, Object> own = insertFix(4L, yesterday, "09:00", "上班", "自己的补卡", "pending");
        long ownId = ((Number) own.get("id")).longValue();
        assertEquals("不能审批自己的补卡申请", service.approve(4L, ownId, true, "").get("message"));
    }

    @Test
    void approveAndRejectUpdateStatus() {
        Map<String, Object> row = insertFix(10L, yesterday, "09:00", "上班", "忘记打卡", "pending");
        long id = ((Number) row.get("id")).longValue();

        Map<String, Object> approved = service.approve(4L, id, true, "情况属实");
        assertEquals(true, approved.get("success"));
        assertEquals("已通过补卡申请", approved.get("message"));
        Map<String, Object> item = item(approved);
        assertEquals("approved", item.get("status"));
        assertEquals("已通过", item.get("statusLabel"));
        assertEquals("李明", item.get("approverName"));
        assertEquals("情况属实", item.get("approveComment"));
        assertEquals("2027-01-01 16:00", item.get("approvedAt"));

        Map<String, Object> again = service.approve(5L, id, false, "重复处理");
        assertEquals("该申请已处理", again.get("message"));

        Map<String, Object> second = insertFix(10L, today.minusDays(3).toString(), "18:00", "下班", "忘记打卡", "pending");
        long secondId = ((Number) second.get("id")).longValue();
        Map<String, Object> rejected = service.approve(5L, secondId, false, "缺少证明");
        assertEquals(true, rejected.get("success"));
        assertEquals("已驳回补卡申请", rejected.get("message"));
        assertEquals("rejected", item(rejected).get("status"));
        assertEquals("已驳回", item(rejected).get("statusLabel"));
        assertEquals("缺少证明", item(rejected).get("approveComment"));
    }

    @Test
    void cancelOnlyOwnPending() {
        Map<String, Object> pending = insertFix(10L, yesterday, "09:00", "上班", "忘记打卡", "pending");
        long pendingId = ((Number) pending.get("id")).longValue();
        Map<String, Object> processed = insertFix(10L, today.minusDays(2).toString(), "18:00", "下班", "设备故障", "approved");
        long processedId = ((Number) processed.get("id")).longValue();

        assertEquals("补卡申请不存在或无权撤回", service.cancel(4L, pendingId).get("message"));
        assertEquals("只能撤回待审批的补卡申请", service.cancel(10L, processedId).get("message"));

        Map<String, Object> cancelled = service.cancel(10L, pendingId);
        assertEquals(true, cancelled.get("success"));
        assertEquals("补卡申请已撤回", cancelled.get("message"));
        assertEquals(1, jdbc.fixes.size());
        assertEquals("补卡申请不存在", service.cancel(10L, pendingId).get("message"));
    }

    @Test
    void submitNotifiesAdminsExceptApplicant() {
        Map<String, Object> result = service.submit(10L, body(yesterday, "09:00", "上班", "忘记打卡"));
        assertEquals(true, result.get("success"));
        assertEquals(2, jdbc.notices.size());
        assertEquals("【补卡申请】无双 提交了补卡申请", jdbc.notices.get(0).get("title"));
        assertTrue(String.valueOf(jdbc.notices.get(0).get("content")).contains("补卡日期：" + yesterday + " 09:00（上班）"));
        assertEquals(10L, ((Number) jdbc.notices.get(0).get("user_id")).longValue());
        assertEquals(2, jdbc.relations.size());
        assertEquals(4L, ((Number) jdbc.relations.get(0).get("relatin_user_id")).longValue());
        assertEquals(5L, ((Number) jdbc.relations.get(1).get("relatin_user_id")).longValue());
        assertEquals(jdbc.notices.get(0).get("notice_id"), jdbc.relations.get(0).get("relatin_notice_id"));

        jdbc.notices.clear();
        jdbc.relations.clear();
        Map<String, Object> byAdmin = service.submit(4L, body(today.minusDays(2).toString(), "18:00", "下班", "会议延误"));
        assertEquals(true, byAdmin.get("success"));
        assertEquals(1, jdbc.notices.size());
        assertEquals(5L, ((Number) jdbc.relations.get(0).get("relatin_user_id")).longValue());
    }

    @Test
    void approveNotifiesApplicant() {
        Map<String, Object> row = insertFix(10L, yesterday, "09:00", "上班", "忘记打卡", "pending");
        long id = ((Number) row.get("id")).longValue();

        Map<String, Object> approved = service.approve(4L, id, true, "情况属实");
        assertEquals(true, approved.get("success"));
        assertEquals(1, jdbc.notices.size());
        assertEquals("【补卡审批】补卡申请已通过", jdbc.notices.get(0).get("title"));
        String content = String.valueOf(jdbc.notices.get(0).get("content"));
        assertTrue(content.contains("审批人：李明"));
        assertTrue(content.contains("意见：情况属实"));
        assertEquals(4L, ((Number) jdbc.notices.get(0).get("user_id")).longValue());
        assertEquals(10L, ((Number) jdbc.relations.get(0).get("relatin_user_id")).longValue());

        Map<String, Object> second = insertFix(10L, today.minusDays(3).toString(), "18:00", "下班", "忘记打卡", "pending");
        long secondId = ((Number) second.get("id")).longValue();
        Map<String, Object> rejected = service.approve(5L, secondId, false, "缺少证明");
        assertEquals(true, rejected.get("success"));
        assertEquals(2, jdbc.notices.size());
        assertEquals("【补卡审批】补卡申请被驳回", jdbc.notices.get(1).get("title"));
        assertTrue(String.valueOf(jdbc.notices.get(1).get("content")).contains("意见：缺少证明"));
    }

    private String repeat(String text, int times) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < times; i++) {
            sb.append(text);
        }
        return sb.toString();
    }
}
