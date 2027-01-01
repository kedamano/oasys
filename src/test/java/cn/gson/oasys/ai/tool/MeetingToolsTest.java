package cn.gson.oasys.ai.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.AiWritingService;
import cn.gson.oasys.ai.service.MeetingService;

class MeetingToolsTest {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> rooms = new ArrayList<>();
        final List<Map<String, Object>> users = new ArrayList<>();
        final List<Map<String, Object>> meetings = new ArrayList<>();
        final List<Map<String, Object>> notices = new ArrayList<>();
        final List<Map<String, Object>> relations = new ArrayList<>();
        long nextMeetingId = 100;
        long nextNoticeId = 500;
        long lastInsertId = 0;

        @Override
        public List<Map<String, Object>> queryForList(String sql) {
            return queryForList(sql, new Object[0]);
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            if (sql.startsWith("SELECT id, name, location, enabled FROM ai_meeting_room WHERE id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> room : rooms) {
                    if (toLong(room.get("id")) == toLong(args[0])) {
                        out.add(room);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT id, name, location, enabled FROM ai_meeting_room WHERE name = ? OR id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> room : rooms) {
                    if (String.valueOf(room.get("name")).equals(String.valueOf(args[0]))
                            || (args[1] != null && toLong(room.get("id")) == toLong(args[1]))) {
                        out.add(room);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT id, name, location, enabled FROM ai_meeting_room WHERE name LIKE ?")) {
                String kw = String.valueOf(args[0]).replace("%", "");
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> room : rooms) {
                    if (String.valueOf(room.get("name")).contains(kw)) {
                        out.add(room);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT name, location FROM ai_meeting_room WHERE id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                Map<String, Object> room = roomOf(toLong(args[0]));
                if (room != null) {
                    out.add(room);
                }
                return out;
            }
            if (sql.startsWith("SELECT m.id, m.title, m.start_time, m.organizer_id, m.attendees, m.status FROM ai_meeting m")) {
                long userId = toLong(args[0]);
                String nameLike = String.valueOf(args[1]).replace("%", "");
                String kw = String.valueOf(args[2]).replace("%", "");
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> meeting : meetings) {
                    boolean mine = toLong(meeting.get("organizer_id")) == userId
                            || String.valueOf(meeting.get("attendees")).contains(nameLike);
                    if (mine && !"cancelled".equals(meeting.get("status"))
                            && String.valueOf(meeting.get("title")).contains(kw)) {
                        out.add(meeting);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT name FROM ai_meeting_room WHERE enabled = 1")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> room : rooms) {
                    if (toLong(room.get("enabled")) == 1L) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("name", room.get("name"));
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT m.id, m.title, m.start_time, m.end_time, u.real_name AS organizer_name")) {
                Timestamp end = (Timestamp) args[1];
                Timestamp start = (Timestamp) args[2];
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> meeting : meetings) {
                    Timestamp ms = Timestamp.valueOf((LocalDateTime) meeting.get("start_time"));
                    Timestamp me = Timestamp.valueOf((LocalDateTime) meeting.get("end_time"));
                    if (toLong(meeting.get("room_id")) == toLong(args[0]) && "scheduled".equals(meeting.get("status"))
                            && ms.before(end) && me.after(start)) {
                        Map<String, Object> row = new LinkedHashMap<>(meeting);
                        row.put("organizer_name", nameOf(toLong(meeting.get("organizer_id"))));
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT user_id, real_name, user_name FROM aoa_user WHERE user_name = ? OR real_name = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> user : users) {
                    if (String.valueOf(user.get("user_name")).equals(String.valueOf(args[0]))
                            || String.valueOf(user.get("real_name")).equals(String.valueOf(args[1]))) {
                        out.add(user);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT user_id, real_name, user_name FROM aoa_user WHERE real_name LIKE ? OR user_name LIKE ?")) {
                String kw = String.valueOf(args[0]).replace("%", "");
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> user : users) {
                    if (String.valueOf(user.get("real_name")).contains(kw) || String.valueOf(user.get("user_name")).contains(kw)) {
                        out.add(user);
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
            if (sql.startsWith("SELECT id, title, room_id, organizer_id, start_time, end_time, attendees, agenda, status, minutes FROM ai_meeting WHERE id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> meeting : meetings) {
                    if (toLong(meeting.get("id")) == toLong(args[0])) {
                        out.add(meeting);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT id, title, organizer_id, start_time, status FROM ai_meeting WHERE organizer_id = ?")) {
                String kw = String.valueOf(args[1]).replace("%", "");
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> meeting : meetings) {
                    if (toLong(meeting.get("organizer_id")) == toLong(args[0]) && "scheduled".equals(meeting.get("status"))
                            && String.valueOf(meeting.get("title")).contains(kw)) {
                        out.add(meeting);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT m.id, m.title, m.room_id, m.organizer_id, m.start_time")) {
                long userId = toLong(args[0]);
                String nameLike = String.valueOf(args[1]).replace("%", "");
                Timestamp from = (Timestamp) args[2];
                Timestamp to = (Timestamp) args[3];
                String keyword = args.length > 4 ? String.valueOf(args[4]).replace("%", "") : "";
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> meeting : meetings) {
                    boolean mine = toLong(meeting.get("organizer_id")) == userId
                            || String.valueOf(meeting.get("attendees")).contains(nameLike);
                    Timestamp start = Timestamp.valueOf((LocalDateTime) meeting.get("start_time"));
                    if (!mine || start.before(from) || start.after(to)) {
                        continue;
                    }
                    if (!keyword.isEmpty()) {
                        String hay = meeting.get("title") + " " + meeting.get("agenda") + " " + meeting.get("attendees");
                        if (!hay.contains(keyword)) {
                            continue;
                        }
                    }
                    Map<String, Object> row = new LinkedHashMap<>(meeting);
                    Map<String, Object> room = roomOf(toLong(meeting.get("room_id")));
                    row.put("room_name", room == null ? null : room.get("name"));
                    row.put("room_location", room == null ? null : room.get("location"));
                    row.put("organizer_name", nameOf(toLong(meeting.get("organizer_id"))));
                    out.add(row);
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
                return requiredType.cast(lastInsertId);
            }
            return null;
        }

        @Override
        public int update(String sql, Object... args) {
            if (sql.startsWith("INSERT INTO ai_meeting ")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", nextMeetingId++);
                row.put("title", args[0]);
                row.put("room_id", args[1]);
                row.put("organizer_id", args[2]);
                row.put("start_time", ((Timestamp) args[3]).toLocalDateTime());
                row.put("end_time", ((Timestamp) args[4]).toLocalDateTime());
                row.put("attendees", args[5]);
                row.put("agenda", args[6]);
                row.put("status", "scheduled");
                row.put("minutes", null);
                meetings.add(row);
                lastInsertId = toLong(row.get("id"));
                return 1;
            }
            if (sql.startsWith("UPDATE ai_meeting SET minutes = ? WHERE id = ?")) {
                for (Map<String, Object> meeting : meetings) {
                    if (toLong(meeting.get("id")) == toLong(args[1])) {
                        meeting.put("minutes", args[0]);
                        return 1;
                    }
                }
                return 0;
            }
            if (sql.startsWith("UPDATE ai_meeting SET status = 'cancelled' WHERE id = ?")) {
                for (Map<String, Object> meeting : meetings) {
                    if (toLong(meeting.get("id")) == toLong(args[0])) {
                        meeting.put("status", "cancelled");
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
                lastInsertId = toLong(row.get("notice_id"));
                return 1;
            }
            if (sql.startsWith("INSERT INTO aoa_notice_user_relation")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("relatin_notice_id", args[0]);
                row.put("relatin_user_id", args[1]);
                relations.add(row);
                return 1;
            }
            return 0;
        }

        private Map<String, Object> roomOf(Long id) {
            for (Map<String, Object> room : rooms) {
                if (toLong(room.get("id")) == id) {
                    return room;
                }
            }
            return null;
        }

        private String nameOf(Long userId) {
            for (Map<String, Object> user : users) {
                if (toLong(user.get("user_id")) == userId) {
                    return String.valueOf(user.get("real_name"));
                }
            }
            return "";
        }

        private long toLong(Object value) {
            if (value instanceof Number) {
                return ((Number) value).longValue();
            }
            return Long.parseLong(String.valueOf(value).trim());
        }
    }

    private FakeJdbc jdbc;
    private MeetingService service;
    private MeetingQueryTool queryTool;
    private BookMeetingTool bookTool;
    private CancelMeetingTool cancelTool;
    private MeetingMinutesTool minutesTool;
    private AiWritingService writingService;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        service = new MeetingService();
        writingService = mock(AiWritingService.class);
        when(writingService.write(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(mapOf("text", "### 项目周会纪要\n- 确认进度同步方案\n- 小罗负责下周输出排期", "generatedBy", "ai"));
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        ReflectionTestUtils.setField(service, "writingService", writingService);
        queryTool = new MeetingQueryTool();
        ReflectionTestUtils.setField(queryTool, "meetingService", service);
        bookTool = new BookMeetingTool();
        ReflectionTestUtils.setField(bookTool, "meetingService", service);
        cancelTool = new CancelMeetingTool();
        ReflectionTestUtils.setField(cancelTool, "meetingService", service);
        minutesTool = new MeetingMinutesTool();
        ReflectionTestUtils.setField(minutesTool, "meetingService", service);

        jdbc.rooms.add(room(1L, "1 号会议室", "3F", 1L));
        jdbc.rooms.add(room(3L, "3 号会议室", "5F", 1L));
        jdbc.rooms.add(room(4L, "4 号会议室", "5F", 0L));
        jdbc.users.add(user(4L, "李明", "liming"));
        jdbc.users.add(user(5L, "小罗", "xiaoluo"));
        jdbc.users.add(user(10L, "花红", "huahong"));
    }

    private Map<String, Object> room(Long id, String name, String location, Long enabled) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("name", name);
        row.put("location", location);
        row.put("enabled", enabled);
        return row;
    }

    private Map<String, Object> user(Long id, String name, String userName) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("user_id", id);
        row.put("real_name", name);
        row.put("user_name", userName);
        return row;
    }

    private Map<String, Object> meeting(Long id, String title, Long roomId, Long organizerId, LocalDateTime start,
            LocalDateTime end, String attendees, String status) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("title", title);
        row.put("room_id", roomId);
        row.put("organizer_id", organizerId);
        row.put("start_time", start);
        row.put("end_time", end);
        row.put("attendees", attendees);
        row.put("agenda", "");
        row.put("status", status);
        row.put("minutes", null);
        jdbc.meetings.add(row);
        return row;
    }

    private ToolContext context() {
        return new ToolContext(4L, null, "李明");
    }

    private Map<String, Object> mapOf(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return map;
    }

    private JSONObject args(Object... kv) {
        JSONObject json = new JSONObject();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            json.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return json;
    }

    private LocalDateTime tomorrowAt(int hour) {
        return LocalDate.now(OaToolSupport.ZONE).plusDays(1).atTime(hour, 0);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getMyMeetingsReturnsUpcomingWeek() {
        meeting(1L, "项目周会", 3L, 4L, tomorrowAt(10), tomorrowAt(11), "小罗;花红", "scheduled");
        meeting(2L, "客户评审", 1L, 5L, tomorrowAt(14), tomorrowAt(15), "李明;花红", "scheduled");
        meeting(3L, "别人的会", 1L, 10L, tomorrowAt(16), tomorrowAt(17), "花红", "scheduled");

        ToolResult result = queryTool.execute(context(), args());
        assertTrue(result.isSuccess());
        Map<String, Object> data = (Map<String, Object>) result.getData();
        assertEquals(2, data.get("total"));
        List<Map<String, Object>> list = (List<Map<String, Object>>) data.get("meetings");
        assertEquals("项目周会", list.get(0).get("title"));
        assertEquals("3 号会议室", list.get(0).get("room"));
        assertEquals("已预定", list.get(0).get("statusLabel"));
        assertEquals("客户评审", list.get(1).get("title"));
        assertTrue(result.getSummary().startsWith("共 2 场会议："));
        assertTrue(result.getSummary().contains("「项目周会」 @3 号会议室"));
    }

    @Test
    void getMyMeetingsValidatesDateRangeAndFiltersKeyword() {
        meeting(1L, "项目周会", 3L, 4L, tomorrowAt(10), tomorrowAt(11), "小罗", "scheduled");
        meeting(2L, "客户评审", 1L, 4L, tomorrowAt(14), tomorrowAt(15), "花红", "scheduled");

        ToolResult badStart = queryTool.execute(context(), args("start_date", "2027/01/01"));
        assertFalse(badStart.isSuccess());
        assertEquals("开始日期格式应为 yyyy-MM-dd", badStart.getError());
        ToolResult badEnd = queryTool.execute(context(), args("end_date", "明天"));
        assertFalse(badEnd.isSuccess());
        ToolResult reversed = queryTool.execute(context(), args("start_date", "2027-01-05", "end_date", "2027-01-01"));
        assertFalse(reversed.isSuccess());
        assertEquals("结束日期不能早于开始日期", reversed.getError());

        ToolResult filtered = queryTool.execute(context(), args("keyword", "周会"));
        assertTrue(filtered.isSuccess());
        assertTrue(filtered.getSummary().contains("共 1 场会议"));
        assertTrue(filtered.getSummary().contains("项目周会"));
    }

    @Test
    void bookMeetingValidatesInputs() {
        ToolResult noTitle = bookTool.execute(context(), args("start_time", "2027-01-02 10:00"));
        assertFalse(noTitle.isSuccess());
        assertEquals("请填写会议主题", noTitle.getError());

        ToolResult noStart = bookTool.execute(context(), args("title", "周会", "start_time", "明天"));
        assertFalse(noStart.isSuccess());
        assertEquals("请填写会议开始时间，格式 yyyy-MM-dd HH:mm", noStart.getError());

        ToolResult reversed = bookTool.execute(context(),
                args("title", "周会", "start_time", "2027-01-02 10:00", "end_time", "2027-01-02 09:00"));
        assertFalse(reversed.isSuccess());
        assertEquals("结束时间必须晚于开始时间", reversed.getError());

        ToolResult unknownRoom = bookTool.execute(context(), args("title", "周会", "start_time", "2027-01-02 10:00", "room", "9 号会议室"));
        assertFalse(unknownRoom.isSuccess());
        assertTrue(unknownRoom.getError().contains("未找到会议室「9 号会议室」"));
        assertTrue(unknownRoom.getError().contains("1 号会议室"));

        ToolResult disabledRoom = bookTool.execute(context(), args("title", "周会", "start_time", "2027-01-02 10:00", "room", "4 号会议室"));
        assertFalse(disabledRoom.isSuccess());
        assertTrue(disabledRoom.getError().contains("会议室已停用"));

        ToolResult unknownAttendee = bookTool.execute(context(),
                args("title", "周会", "start_time", "2027-01-02 10:00", "attendees", "小罗,张三"));
        assertFalse(unknownAttendee.isSuccess());
        assertTrue(unknownAttendee.getError().contains("未找到参会人：张三"));
        assertTrue(jdbc.meetings.isEmpty());
    }

    @Test
    void bookMeetingDetectsRoomConflict() {
        meeting(1L, "已有会议", 3L, 5L, tomorrowAt(10), tomorrowAt(11), "李明", "scheduled");
        String date = LocalDate.now(OaToolSupport.ZONE).plusDays(1).toString();
        ToolResult conflict = bookTool.execute(context(),
                args("title", "项目周会", "start_time", date + " 10:30", "room", "3 号会议室"));
        assertFalse(conflict.isSuccess());
        assertTrue(conflict.getError().contains("该时间段会议室已被占用：「已有会议」"));
        assertEquals(1, jdbc.meetings.size());

        ToolResult cancelledSlot = bookTool.execute(context(),
                args("title", "项目周会", "start_time", date + " 11:00", "room", "3 号会议室"));
        assertTrue(cancelledSlot.isSuccess());
    }

    @Test
    @SuppressWarnings("unchecked")
    void bookMeetingCreatesMeetingAndNotifiesAttendees() {
        String date = LocalDate.now(OaToolSupport.ZONE).plusDays(1).toString();
        ToolResult result = bookTool.execute(context(),
                args("title", "项目周会", "start_time", date + " 15:00", "room", "3 号会议室", "attendees", "小罗,李明", "agenda", "进度同步"));
        assertTrue(result.isSuccess());
        assertEquals("已预定会议「项目周会」，并通知 2 位参会人", result.getSummary());
        Map<String, Object> data = (Map<String, Object>) result.getData();
        assertEquals(100L, data.get("meetingId"));
        Map<String, Object> created = jdbc.meetings.get(0);
        assertEquals("小罗;李明", created.get("attendees"));
        assertEquals(date + " 15:00", ((LocalDateTime) created.get("start_time")).format(DT));
        assertEquals(date + " 16:00", ((LocalDateTime) created.get("end_time")).format(DT));
        assertEquals(3L, ((Number) created.get("room_id")).longValue());
        assertEquals("进度同步", created.get("agenda"));

        assertEquals(1, jdbc.notices.size());
        assertEquals("【会议邀请】项目周会", jdbc.notices.get(0).get("title"));
        String content = String.valueOf(jdbc.notices.get(0).get("content"));
        assertTrue(content.contains("地点：3 号会议室（5F）"));
        assertTrue(content.contains("组织者：李明"));
        assertTrue(content.contains("议题：进度同步"));
        assertEquals(1, jdbc.relations.size());
        assertEquals(5L, ((Number) jdbc.relations.get(0).get("relatin_user_id")).longValue());
    }

    @Test
    void cancelMeetingResolvesByTitleAndNotifies() {
        meeting(1L, "项目周会", 3L, 4L, tomorrowAt(10), tomorrowAt(11), "小罗;花红", "scheduled");
        ToolResult result = cancelTool.execute(context(), args("title", "周会"));
        assertTrue(result.isSuccess());
        assertTrue(result.getSummary().startsWith("已取消会议：「项目周会」"));
        assertEquals("cancelled", jdbc.meetings.get(0).get("status"));
        assertEquals(2, jdbc.notices.size());
        assertEquals("【会议取消】项目周会", jdbc.notices.get(0).get("title"));
        assertTrue(String.valueOf(jdbc.notices.get(0).get("content")).contains("李明 取消了原定于"));
        assertEquals(5L, ((Number) jdbc.relations.get(0).get("relatin_user_id")).longValue());
        assertEquals(10L, ((Number) jdbc.relations.get(1).get("relatin_user_id")).longValue());
    }

    @Test
    void generateMinutesValidatesMeetingAndNotes() {
        meeting(1L, "项目周会", 3L, 4L, tomorrowAt(10), tomorrowAt(11), "小罗", "scheduled");
        meeting(2L, "周会复盘", 1L, 4L, tomorrowAt(14), tomorrowAt(15), "小罗", "scheduled");

        ToolResult noMeeting = minutesTool.execute(context(), args("meeting_id", 999, "notes", "讨论了进度"));
        assertFalse(noMeeting.isSuccess());
        assertEquals("会议不存在", noMeeting.getError());

        ToolResult noNotes = minutesTool.execute(context(), args("meeting_id", 1, "notes", "  "));
        assertFalse(noNotes.isSuccess());
        assertEquals("请填写会议记录或讨论要点", noNotes.getError());

        ToolResult badId = minutesTool.execute(context(), args("meeting_id", "abc", "notes", "讨论了进度"));
        assertFalse(badId.isSuccess());
        assertEquals("会议 ID 格式不正确", badId.getError());

        ToolResult missing = minutesTool.execute(context(), args("title", "年会", "notes", "讨论了进度"));
        assertFalse(missing.isSuccess());
        assertTrue(missing.getError().contains("没有找到标题包含「年会」的会议"));

        ToolResult ambiguous = minutesTool.execute(context(), args("title", "周会", "notes", "讨论了进度"));
        assertFalse(ambiguous.isSuccess());
        assertTrue(ambiguous.getError().contains("找到多个匹配的会议"));
        assertTrue(jdbc.meetings.stream().allMatch(m -> m.get("minutes") == null));
    }

    @Test
    @SuppressWarnings("unchecked")
    void generateMinutesSavesMinutesAndReturnsSummary() {
        meeting(1L, "项目周会", 3L, 4L, tomorrowAt(10), tomorrowAt(11), "小罗", "scheduled");
        ToolResult result = minutesTool.execute(context(), args("title", "项目周会", "notes", "确认进度同步方案，小罗下周输出排期"));
        assertTrue(result.isSuccess());
        assertEquals("已为会议「项目周会」生成会议纪要（34 字）", result.getSummary());
        Map<String, Object> data = (Map<String, Object>) result.getData();
        assertEquals(1L, data.get("meetingId"));
        assertEquals("ai", data.get("generatedBy"));
        assertTrue(String.valueOf(data.get("minutes")).contains("项目周会纪要"));
        assertEquals("### 项目周会纪要\n- 确认进度同步方案\n- 小罗负责下周输出排期", jdbc.meetings.get(0).get("minutes"));
    }

    @Test
    void cancelMeetingRejectsAmbiguousOrForeignMeeting() {
        meeting(1L, "项目周会", 3L, 4L, tomorrowAt(10), tomorrowAt(11), "小罗", "scheduled");
        meeting(2L, "周会复盘", 1L, 4L, tomorrowAt(14), tomorrowAt(15), "小罗", "scheduled");
        meeting(3L, "别人的周会", 1L, 5L, tomorrowAt(16), tomorrowAt(17), "花红", "scheduled");

        ToolResult ambiguous = cancelTool.execute(context(), args("title", "周会"));
        assertFalse(ambiguous.isSuccess());
        assertTrue(ambiguous.getError().contains("找到多个匹配的会议"));

        ToolResult foreign = cancelTool.execute(context(), args("meeting_id", 3));
        assertFalse(foreign.isSuccess());
        assertEquals("只能取消自己组织的会议", foreign.getError());

        ToolResult missing = cancelTool.execute(context(), args("title", "年会"));
        assertFalse(missing.isSuccess());
        assertTrue(missing.getError().contains("没有找到你组织且标题包含「年会」的未取消会议"));

        ToolResult badId = cancelTool.execute(context(), args("meeting_id", "abc"));
        assertFalse(badId.isSuccess());
        assertEquals("会议 ID 格式不正确", badId.getError());
    }
}
