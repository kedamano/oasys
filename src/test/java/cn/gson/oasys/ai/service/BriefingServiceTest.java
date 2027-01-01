package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.tool.OaToolSupport;
import cn.gson.oasys.model.entity.user.User;

class BriefingServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        int adminCount = 1;
        final List<Map<String, Object>> fixes = new ArrayList<>();

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (sql.startsWith("SELECT COUNT(*) FROM aoa_user WHERE user_id = ? AND role_id <= 4")) {
                return requiredType.cast(adminCount);
            }
            return null;
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            if (sql.contains("FROM ai_attendance_fix")) {
                return new ArrayList<>(fixes);
            }
            return new ArrayList<>();
        }
    }

    private BriefingService service;
    private FakeJdbc jdbc;

    @BeforeEach
    void setUp() {
        service = new BriefingService();
        jdbc = new FakeJdbc();
        ReflectionTestUtils.setField(service, "jdbcTemplate", jdbc);
    }

    private User user(Long id) {
        User user = new User();
        user.setUserId(id);
        return user;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> collect(User user) {
        return (Map<String, Object>) ReflectionTestUtils.invokeMethod(service, "collectPendingAttendanceFixes", user);
    }

    @Test
    void collectPendingAttendanceFixesReturnsAdminQueue() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 9L);
        row.put("fix_date", java.time.LocalDate.of(2026, 12, 31));
        row.put("fix_time", "09:12");
        row.put("fix_type", "上班");
        row.put("reason", "忘记打卡");
        row.put("created_at", LocalDateTime.of(2027, 1, 1, 15, 38));
        row.put("applicant", "花红");
        row.put("dept", "研发部");
        jdbc.fixes.add(row);

        Map<String, Object> result = collect(user(4L));
        assertEquals(1, result.get("count"));
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.get("items");
        assertEquals(1, items.size());
        assertEquals(9L, items.get(0).get("id"));
        assertEquals("花红", items.get(0).get("applicant"));
        assertEquals("研发部", items.get(0).get("dept"));
        assertEquals("2026-12-31", items.get(0).get("fixDate"));
        assertEquals("09:12", items.get(0).get("fixTime"));
        assertEquals("上班", items.get(0).get("fixType"));
        assertEquals("忘记打卡", items.get(0).get("reason"));
        assertEquals("2027-01-01 15:38", items.get(0).get("applyTime"));
    }

    @Test
    void collectPendingAttendanceFixesSkipsNonAdminAndLimitsPreview() {
        jdbc.adminCount = 0;
        Map<String, Object> normal = collect(user(10L));
        assertEquals(0, normal.get("count"));
        assertTrue(((List<?>) normal.get("items")).isEmpty());

        jdbc.adminCount = 1;
        for (int i = 1; i <= 7; i++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", (long) i);
            row.put("fix_date", java.sql.Date.valueOf("2026-12-30"));
            row.put("fix_time", "18:00");
            row.put("fix_type", "下班");
            row.put("reason", "忘记打卡");
            row.put("created_at", Timestamp.from(LocalDateTime.of(2027, 1, 1, 9, 0).atZone(OaToolSupport.ZONE).toInstant()));
            row.put("applicant", "员工" + i);
            row.put("dept", "研发部");
            jdbc.fixes.add(row);
        }
        Map<String, Object> many = collect(user(4L));
        assertEquals(7, many.get("count"));
        assertEquals(5, ((List<?>) many.get("items")).size());
        assertEquals(0, collect(null).get("count"));
    }
}
