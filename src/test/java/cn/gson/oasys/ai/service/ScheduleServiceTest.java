package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.tool.OaToolSupport;

class ScheduleServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> schedules = new ArrayList<>();
        final List<Long> cleanedSharing = new ArrayList<>();
        static final Map<String, Long> PRIORITY_IDS = new LinkedHashMap<>();

        static {
            PRIORITY_IDS.put("一般", 27L);
            PRIORITY_IDS.put("重要", 28L);
            PRIORITY_IDS.put("紧急", 29L);
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            if (sql.startsWith("SELECT DISTINCT s.rc_id")) {
                return new ArrayList<>(schedules);
            }
            if (sql.startsWith("SELECT rc_id, title, start_time, end_time, filedescribe, status_id, user_id, is_remind FROM aoa_schedule_list WHERE rc_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                long id = toLong(args[0]);
                for (Map<String, Object> row : schedules) {
                    if (toLong(row.get("rc_id")) == id) {
                        out.add(row);
                    }
                }
                return out;
            }
            return new ArrayList<>();
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (sql.startsWith("SELECT status_id FROM aoa_status_list WHERE status_model = 'aoa_schedule_list' AND status_name = ?")) {
                Long id = PRIORITY_IDS.get(String.valueOf(args[0]));
                return id == null ? null : requiredType.cast(id);
            }
            return null;
        }

        @Override
        public int update(String sql, Object... args) {
            if (sql.startsWith("UPDATE aoa_schedule_list SET title = ?")) {
                long id = toLong(args[6]);
                long userId = toLong(args[7]);
                for (Map<String, Object> row : schedules) {
                    if (toLong(row.get("rc_id")) == id && toLong(row.get("user_id")) == userId) {
                        row.put("title", args[0]);
                        row.put("start_time", args[1]);
                        row.put("end_time", args[2]);
                        row.put("filedescribe", args[3]);
                        row.put("status_id", args[4]);
                        row.put("is_remind", args[5]);
                        return 1;
                    }
                }
                return 0;
            }
            if (sql.startsWith("DELETE FROM aoa_schedule_list WHERE rc_id = ? AND user_id = ?")) {
                long id = toLong(args[0]);
                long userId = toLong(args[1]);
                boolean removed = schedules.removeIf(row -> toLong(row.get("rc_id")) == id && toLong(row.get("user_id")) == userId);
                return removed ? 1 : 0;
            }
            if (sql.startsWith("DELETE FROM aoa_schedule_user WHERE rcid = ?")) {
                cleanedSharing.add(toLong(args[0]));
                return 1;
            }
            return 0;
        }

        private long toLong(Object value) {
            if (value instanceof Number) {
                return ((Number) value).longValue();
            }
            return Long.parseLong(String.valueOf(value).trim());
        }
    }

    private FakeJdbc jdbc;
    private ScheduleService service;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        service = new ScheduleService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        jdbc.schedules.add(schedule(1L, "项目周会", "2027-01-05 09:00", "2027-01-05 10:00", "一般", 27L, 4L, 0, "小明"));
        jdbc.schedules.add(schedule(2L, "客户拜访", "2027-01-08 14:00", "2027-01-08 16:00", "紧急", 29L, 5L, 1, "小罗"));
    }

    private Map<String, Object> schedule(Long id, String title, String start, String end, String priority, Long statusId,
            Long userId, int remind, String ownerName) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("rc_id", id);
        row.put("title", title);
        row.put("start_time", start);
        row.put("end_time", end);
        row.put("filedescribe", "");
        row.put("status_id", statusId);
        row.put("user_id", userId);
        row.put("is_remind", remind);
        row.put("priority", priority);
        row.put("owner_name", ownerName);
        return row;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> items(Map<String, Object> result) {
        return (List<Map<String, Object>>) result.get("schedules");
    }

    @Test
    void monthListsOwnAndSharedSchedules() {
        Map<String, Object> result = service.month(4L, "2027-01");

        assertEquals(true, result.get("success"));
        assertEquals("2027-01", result.get("month"));
        assertEquals("2027年1月", result.get("monthLabel"));
        assertEquals("2027-01-01", result.get("firstDay"));
        assertEquals("2027-01-31", result.get("lastDay"));
        assertEquals(LocalDateToday(), result.get("today"));

        List<Map<String, Object>> items = items(result);
        assertEquals(2, items.size());
        Map<String, Object> own = items.get(0);
        assertEquals(1L, own.get("id"));
        assertEquals("项目周会", own.get("title"));
        assertEquals("2027-01-05 09:00", own.get("startTime"));
        assertEquals("2027-01-05 10:00", own.get("endTime"));
        assertEquals("一般", own.get("priority"));
        assertEquals("小明", own.get("owner"));
        assertEquals(true, own.get("editable"));
        assertEquals(false, own.get("shared"));

        Map<String, Object> shared = items.get(1);
        assertEquals("紧急", shared.get("priority"));
        assertEquals(false, shared.get("editable"));
        assertEquals(true, shared.get("shared"));
        assertEquals(true, shared.get("remind"));
    }

    private String LocalDateToday() {
        return java.time.LocalDate.now(OaToolSupport.ZONE).toString();
    }

    @Test
    void monthDefaultsToCurrentMonthAndRejectsBadFormat() {
        Map<String, Object> current = service.month(4L, null);
        assertEquals(true, current.get("success"));
        assertEquals(YearMonth.now(OaToolSupport.ZONE).toString(), current.get("month"));

        Map<String, Object> invalid = service.month(4L, "2027/01");
        assertEquals(false, invalid.get("success"));
        assertTrue(String.valueOf(invalid.get("message")).contains("yyyy-MM"));
    }

    @Test
    void updateValidatesOwnershipAndFields() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "新标题");
        body.put("startTime", "2027-01-05 10:00");
        body.put("endTime", "2027-01-05 11:30");
        body.put("description", "改到第二会议室");
        body.put("priority", "重要");
        body.put("remind", true);

        assertEquals("日程不存在", service.update(4L, 999L, body).get("message"));
        assertEquals("只能修改自己的日程", service.update(5L, 1L, body).get("message"));

        Map<String, Object> emptyTitle = new LinkedHashMap<>(body);
        emptyTitle.put("title", "  ");
        assertEquals("请填写日程标题", service.update(4L, 1L, emptyTitle).get("message"));

        Map<String, Object> badPriority = new LinkedHashMap<>(body);
        badPriority.put("priority", "特急");
        assertEquals("优先级只能是 一般 / 重要 / 紧急", service.update(4L, 1L, badPriority).get("message"));

        Map<String, Object> badRange = new LinkedHashMap<>(body);
        badRange.put("startTime", "2027-01-05 10:00");
        badRange.put("endTime", "2027-01-05 09:00");
        assertEquals("结束时间必须晚于开始时间", service.update(4L, 1L, badRange).get("message"));

        Map<String, Object> updated = service.update(4L, 1L, body);
        assertEquals(true, updated.get("success"));
        assertEquals("日程已更新", updated.get("message"));
        @SuppressWarnings("unchecked")
        Map<String, Object> schedule = (Map<String, Object>) updated.get("schedule");
        assertEquals("新标题", schedule.get("title"));
        assertEquals("2027-01-05 10:00", schedule.get("startTime"));
        assertEquals("2027-01-05 11:30", schedule.get("endTime"));
        assertEquals("重要", schedule.get("priority"));
        assertEquals(true, schedule.get("remind"));

        Map<String, Object> row = jdbc.schedules.get(0);
        assertEquals("新标题", row.get("title"));
        assertEquals(28L, ((Number) row.get("status_id")).longValue());
        assertEquals(1, ((Number) row.get("is_remind")).intValue());
        assertEquals("改到第二会议室", row.get("filedescribe"));
    }

    @Test
    void deleteRequiresOwnershipAndCleansSharing() {
        assertEquals("只能删除自己的日程", service.delete(5L, 1L).get("message"));
        assertEquals("日程不存在", service.delete(4L, 999L).get("message"));

        Map<String, Object> deleted = service.delete(4L, 1L);
        assertEquals(true, deleted.get("success"));
        assertEquals("日程已删除", deleted.get("message"));
        assertEquals(1, jdbc.schedules.size());
        assertEquals(1, jdbc.cleanedSharing.size());
        assertEquals(1L, jdbc.cleanedSharing.get(0));
    }

    @Test
    void emptyMonthReturnsEmptySchedules() {
        jdbc.schedules.clear();
        Map<String, Object> result = service.month(4L, "2027-02");

        assertEquals(true, result.get("success"));
        assertEquals("2027年2月", result.get("monthLabel"));
        assertEquals("2027-02-28", result.get("lastDay"));
        assertTrue(items(result).isEmpty());
    }
}
