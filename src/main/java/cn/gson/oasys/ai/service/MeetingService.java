package cn.gson.oasys.ai.service;

import java.sql.Timestamp;
import java.time.LocalDate;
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

import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * Meeting rooms booking, conflict detection, attendee notifications and
 * queries shared by the workspace meeting page and AI assistant tools.
 */
@Service
public class MeetingService {

    private static final Logger logger = LoggerFactory.getLogger(MeetingService.class);
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AiWritingService writingService;

    public Map<String, Object> listMine(Long userId, String startDate, String endDate, String keyword, int limit) {
        Map<String, Object> result = new LinkedHashMap<>();
        String realName = userName(userId);
        LocalDateTime start = parse(startDate, false);
        LocalDateTime end = parse(endDate, true);
        if (startDate != null && !startDate.trim().isEmpty() && start == null) {
            return fail(result, "开始日期格式应为 yyyy-MM-dd");
        }
        if (endDate != null && !endDate.trim().isEmpty() && end == null) {
            return fail(result, "结束日期格式应为 yyyy-MM-dd");
        }
        if (start == null) {
            start = LocalDate.now(OaToolSupport.ZONE).atStartOfDay();
        }
        if (end == null) {
            end = start.toLocalDate().plusDays(7).atTime(23, 59, 59);
        }
        if (end.isBefore(start)) {
            return fail(result, "结束日期不能早于开始日期");
        }
        int safeLimit = Math.max(1, Math.min(50, limit <= 0 ? 20 : limit));
        StringBuilder sql = new StringBuilder(
                "SELECT m.id, m.title, m.room_id, m.organizer_id, m.start_time, m.end_time, m.attendees, m.agenda, "
                        + "m.status, m.minutes, r.name AS room_name, r.location AS room_location, u.real_name AS organizer_name "
                        + "FROM ai_meeting m LEFT JOIN ai_meeting_room r ON r.id = m.room_id "
                        + "LEFT JOIN aoa_user u ON u.user_id = m.organizer_id "
                        + "WHERE (m.organizer_id = ? OR m.attendees LIKE ?) AND m.start_time >= ? AND m.start_time <= ? ");
        List<Object> args = new ArrayList<>();
        args.add(userId);
        args.add("%" + realName + "%");
        args.add(Timestamp.valueOf(start));
        args.add(Timestamp.valueOf(end));
        String kw = keyword == null ? "" : keyword.trim();
        if (!kw.isEmpty()) {
            sql.append("AND (m.title LIKE ? OR m.agenda LIKE ? OR m.attendees LIKE ?) ");
            args.add("%" + kw + "%");
            args.add("%" + kw + "%");
            args.add("%" + kw + "%");
        }
        sql.append("ORDER BY m.start_time ASC LIMIT ").append(safeLimit);
        List<Map<String, Object>> meetings = new ArrayList<>();
        try {
            for (Map<String, Object> row : jdbc.queryForList(sql.toString(), args.toArray())) {
                meetings.add(summary(row));
            }
        } catch (Exception e) {
            logger.warn("Failed to load meetings: {}", e.getMessage());
            return fail(result, "查询会议失败");
        }
        result.put("success", true);
        result.put("meetings", meetings);
        result.put("total", meetings.size());
        return result;
    }

    public Map<String, Object> book(Long userId, Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (body == null) {
            return fail(result, "请求参数不正确");
        }
        String title = optString(body, "title");
        if (title.isEmpty()) {
            return fail(result, "请填写会议主题");
        }
        LocalDateTime start = parse(first(body, "startTime", "start_time"), false);
        LocalDateTime end = parse(first(body, "endTime", "end_time"), false);
        if (start == null) {
            return fail(result, "请填写会议开始时间，格式 yyyy-MM-dd HH:mm");
        }
        if (end == null) {
            end = start.plusHours(1);
        }
        if (!end.isAfter(start)) {
            return fail(result, "结束时间必须晚于开始时间");
        }
        Map<String, Object> room = null;
        String roomText = first(body, "room", "roomName", "room_name");
        Long roomId = toLong(body.get("roomId") != null ? body.get("roomId") : body.get("room_id"));
        if (roomId != null) {
            List<Map<String, Object>> rooms = jdbc.queryForList(
                    "SELECT id, name, location, enabled FROM ai_meeting_room WHERE id = ?", roomId);
            if (rooms.isEmpty()) {
                return fail(result, "会议室不存在");
            }
            room = rooms.get(0);
        } else if (!roomText.isEmpty()) {
            List<Map<String, Object>> rooms = jdbc.queryForList(
                    "SELECT id, name, location, enabled FROM ai_meeting_room WHERE name = ? OR id = ? LIMIT 1",
                    roomText, toLong(roomText));
            if (rooms.isEmpty()) {
                List<Map<String, Object>> fuzzy = jdbc.queryForList(
                        "SELECT id, name, location, enabled FROM ai_meeting_room WHERE name LIKE ? ORDER BY id LIMIT 1",
                        "%" + roomText + "%");
                if (fuzzy.isEmpty()) {
                    return fail(result, "未找到会议室「" + roomText + "」，可用的会议室：" + roomNames());
                }
                room = fuzzy.get(0);
            } else {
                room = rooms.get(0);
            }
        }
        if (room != null) {
            roomId = toLong(room.get("id"));
            if (num(room.get("enabled")) != 1L) {
                return fail(result, "会议室已停用：" + room.get("name"));
            }
            List<Map<String, Object>> conflicts = jdbc.queryForList(
                    "SELECT m.id, m.title, m.start_time, m.end_time, u.real_name AS organizer_name FROM ai_meeting m "
                            + "LEFT JOIN aoa_user u ON u.user_id = m.organizer_id "
                            + "WHERE m.room_id = ? AND m.status = 'scheduled' AND m.start_time < ? AND m.end_time > ? "
                            + "ORDER BY m.start_time ASC LIMIT 1",
                    roomId, Timestamp.valueOf(end), Timestamp.valueOf(start));
            if (!conflicts.isEmpty()) {
                Map<String, Object> conflict = conflicts.get(0);
                return fail(result, "该时间段会议室已被占用：「" + conflict.get("title") + "」（"
                        + (conflict.get("organizer_name") == null ? "" : conflict.get("organizer_name")) + "，"
                        + fmt(conflict.get("start_time")) + " ~ " + fmt(conflict.get("end_time")) + "）");
            }
        }
        List<String> unknown = new ArrayList<>();
        List<Map<String, Object>> attendees = resolveAttendees(body.get("attendees"), unknown);
        if (!unknown.isEmpty()) {
            return fail(result, "未找到参会人：" + String.join("、", unknown) + "，请核对姓名");
        }
        StringBuilder names = new StringBuilder();
        for (Map<String, Object> attendee : attendees) {
            if (names.length() > 0) {
                names.append(";");
            }
            names.append(str(attendee.get("real_name")));
        }
        String agenda = optString(body, "agenda");
        try {
            jdbc.update(
                    "INSERT INTO ai_meeting (title, room_id, organizer_id, start_time, end_time, attendees, agenda, status, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, 'scheduled', NOW())",
                    title, roomId, userId, Timestamp.valueOf(start), Timestamp.valueOf(end), names.toString(), agenda);
        } catch (Exception e) {
            logger.warn("Failed to create meeting: {}", e.getMessage());
            return fail(result, "预定会议失败");
        }
        Long meetingId = null;
        try {
            meetingId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        } catch (Exception e) {
            logger.warn("Failed to resolve meeting id: {}", e.getMessage());
        }
        String organizer = userName(userId);
        String roomSummary = room == null ? "未指定会议室"
                : room.get("name") + (room.get("location") == null ? "" : "（" + room.get("location") + "）");
        String noticeTitle = "【会议邀请】" + title;
        String noticeContent = "时间：" + start.format(DT) + " ~ " + end.format(DT) + "；地点：" + roomSummary
                + "；组织者：" + (organizer.isEmpty() ? "组织者" : organizer) + (agenda.isEmpty() ? "" : "；议题：" + agenda);
        for (Map<String, Object> attendee : attendees) {
            Long attendeeId = toLong(attendee.get("user_id"));
            if (attendeeId != null && !attendeeId.equals(userId)) {
                notify(userId, attendeeId, noticeTitle, noticeContent);
            }
        }
        result.put("success", true);
        result.put("meetingId", meetingId);
        result.put("message", "已预定会议「" + title + "」，并通知 " + attendees.size() + " 位参会人");
        result.put("meeting", OaToolSupport.map(
                "id", meetingId,
                "title", title,
                "room", room == null ? "未指定会议室" : room.get("name"),
                "roomLocation", room == null ? "" : str(room.get("location")),
                "startTime", start.format(DT),
                "endTime", end.format(DT),
                "attendees", names.toString(),
                "agenda", agenda,
                "status", "scheduled"));
        return result;
    }

    public Map<String, Object> cancel(Long userId, Long meetingId) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> meeting = meetingRow(meetingId);
        if (meeting == null) {
            return fail(result, "会议不存在");
        }
        if (!userId.equals(toLong(meeting.get("organizer_id")))) {
            return fail(result, "只有会议组织者可以取消会议");
        }
        if ("cancelled".equals(String.valueOf(meeting.get("status")))) {
            return fail(result, "会议已取消");
        }
        jdbc.update("UPDATE ai_meeting SET status = 'cancelled' WHERE id = ?", meetingId);
        String organizer = userName(userId);
        List<String> unknown = new ArrayList<>();
        for (Map<String, Object> attendee : resolveAttendees(meeting.get("attendees"), unknown)) {
            Long attendeeId = toLong(attendee.get("user_id"));
            if (attendeeId != null && !attendeeId.equals(userId)) {
                notify(userId, attendeeId, "【会议取消】" + meeting.get("title"),
                        (organizer.isEmpty() ? "组织者" : organizer) + " 取消了原定于 " + fmt(meeting.get("start_time"))
                                + " 的会议「" + meeting.get("title") + "」。");
            }
        }
        result.put("success", true);
        result.put("meetingId", meetingId);
        result.put("title", str(meeting.get("title")));
        result.put("message", "已取消会议「" + meeting.get("title") + "」");
        return result;
    }

    public Map<String, Object> resolveOwnMeeting(Long userId, Long meetingId, String titleKeyword) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (meetingId != null) {
            Map<String, Object> row = meetingRow(meetingId);
            if (row == null) {
                return fail(result, "会议不存在");
            }
            if (!userId.equals(toLong(row.get("organizer_id")))) {
                return fail(result, "只能取消自己组织的会议");
            }
            if ("cancelled".equals(str(row.get("status")))) {
                return fail(result, "会议已取消");
            }
            result.put("success", true);
            result.put("id", toLong(row.get("id")));
            result.put("title", str(row.get("title")));
            result.put("startTime", fmt(row.get("start_time")));
            return result;
        }
        String keyword = titleKeyword == null ? "" : titleKeyword.trim();
        if (keyword.isEmpty()) {
            return fail(result, "请提供会议 ID 或会议标题关键词");
        }
        List<Map<String, Object>> rows;
        try {
            rows = jdbc.queryForList(
                    "SELECT id, title, organizer_id, start_time, status FROM ai_meeting "
                            + "WHERE organizer_id = ? AND status = 'scheduled' AND title LIKE ? ORDER BY start_time ASC LIMIT 10",
                    userId, "%" + keyword + "%");
        } catch (Exception e) {
            logger.warn("Failed to resolve meeting by title: {}", e.getMessage());
            return fail(result, "查询会议失败");
        }
        if (rows.isEmpty()) {
            return fail(result, "没有找到你组织且标题包含「" + keyword + "」的未取消会议");
        }
        if (rows.size() > 1) {
            List<String> titles = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                titles.add("「" + str(row.get("title")) + "」(" + fmt(row.get("start_time")) + ")");
            }
            return fail(result, "找到多个匹配的会议：" + String.join("、", titles) + "，请提供更精确的标题或会议 ID");
        }
        Map<String, Object> row = rows.get(0);
        result.put("success", true);
        result.put("id", toLong(row.get("id")));
        result.put("title", str(row.get("title")));
        result.put("startTime", fmt(row.get("start_time")));
        return result;
    }

    public Map<String, Object> resolveMeeting(Long userId, Long meetingId, String titleKeyword) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (meetingId != null) {
            Map<String, Object> row = meetingRow(meetingId);
            if (row == null) {
                return fail(result, "会议不存在");
            }
            result.put("success", true);
            result.put("id", toLong(row.get("id")));
            result.put("title", str(row.get("title")));
            result.put("startTime", fmt(row.get("start_time")));
            return result;
        }
        String keyword = titleKeyword == null ? "" : titleKeyword.trim();
        if (keyword.isEmpty()) {
            return fail(result, "请提供会议 ID 或会议标题关键词");
        }
        List<Map<String, Object>> rows;
        try {
            rows = jdbc.queryForList(
                    "SELECT m.id, m.title, m.start_time, m.organizer_id, m.attendees, m.status FROM ai_meeting m "
                            + "WHERE (m.organizer_id = ? OR m.attendees LIKE ?) AND m.status <> 'cancelled' "
                            + "AND m.title LIKE ? ORDER BY m.start_time DESC LIMIT 10",
                    userId, "%" + userName(userId) + "%", "%" + keyword + "%");
        } catch (Exception e) {
            logger.warn("Failed to resolve meeting by title: {}", e.getMessage());
            return fail(result, "查询会议失败");
        }
        if (rows.isEmpty()) {
            return fail(result, "没有找到标题包含「" + keyword + "」的会议");
        }
        if (rows.size() > 1) {
            List<String> titles = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                titles.add("「" + str(row.get("title")) + "」(" + fmt(row.get("start_time")) + ")");
            }
            return fail(result, "找到多个匹配的会议：" + String.join("、", titles) + "，请提供更精确的标题或会议 ID");
        }
        Map<String, Object> row = rows.get(0);
        result.put("success", true);
        result.put("id", toLong(row.get("id")));
        result.put("title", str(row.get("title")));
        result.put("startTime", fmt(row.get("start_time")));
        return result;
    }

    public Map<String, Object> generateMinutes(Long userId, Long meetingId, String notes) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> meeting = meetingRow(meetingId);
        if (meeting == null) {
            return fail(result, "会议不存在");
        }
        String text = notes == null ? "" : notes.trim();
        if (text.isEmpty()) {
            return fail(result, "请填写会议记录或讨论要点");
        }
        String roomName = "";
        Long roomId = toLong(meeting.get("room_id"));
        if (roomId != null) {
            try {
                List<Map<String, Object>> rooms = jdbc.queryForList("SELECT name, location FROM ai_meeting_room WHERE id = ?", roomId);
                if (!rooms.isEmpty()) {
                    roomName = str(rooms.get(0).get("name"))
                            + (rooms.get(0).get("location") == null ? "" : "（" + rooms.get(0).get("location") + "）");
                }
            } catch (Exception e) {
                logger.warn("Failed to load meeting room {}: {}", roomId, e.getMessage());
            }
        }
        String organizer = userName(toLong(meeting.get("organizer_id")));
        String context = "会议主题：" + str(meeting.get("title")) + "；时间：" + fmt(meeting.get("start_time")) + " ~ "
                + fmt(meeting.get("end_time")) + "；地点：" + (roomName.isEmpty() ? "未指定" : roomName)
                + "；组织者：" + organizer + "；参会人：" + str(meeting.get("attendees"));
        Map<String, Object> written = writingService.write("minutes", text, "正式", context);
        String minutesText = written.get("text") == null ? "" : String.valueOf(written.get("text"));
        try {
            jdbc.update("UPDATE ai_meeting SET minutes = ? WHERE id = ?", minutesText, meetingId);
        } catch (Exception e) {
            logger.warn("Failed to save meeting minutes {}: {}", meetingId, e.getMessage());
            return fail(result, "保存会议纪要失败");
        }
        result.put("success", true);
        result.put("meetingId", meetingId);
        result.put("title", str(meeting.get("title")));
        result.put("minutes", minutesText);
        result.put("generatedBy", written.get("generatedBy"));
        result.put("attendees", str(meeting.get("attendees")));
        result.put("message", "会议纪要已生成");
        return result;
    }

    private Map<String, Object> meetingRow(Long id) {
        if (id == null) {
            return null;
        }
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id, title, room_id, organizer_id, start_time, end_time, attendees, agenda, status, minutes "
                            + "FROM ai_meeting WHERE id = ?", id);
            return rows.isEmpty() ? null : rows.get(0);
        } catch (Exception e) {
            logger.warn("Failed to load meeting {}: {}", id, e.getMessage());
            return null;
        }
    }

    private Map<String, Object> summary(Map<String, Object> row) {
        String room = str(row.get("room_name"));
        return OaToolSupport.map(
                "id", toLong(row.get("id")),
                "title", str(row.get("title")),
                "roomId", toLong(row.get("room_id")),
                "room", room.isEmpty() ? "未指定会议室" : room,
                "roomLocation", str(row.get("room_location")),
                "organizer", str(row.get("organizer_name")),
                "startTime", fmt(row.get("start_time")),
                "endTime", fmt(row.get("end_time")),
                "attendees", str(row.get("attendees")),
                "agenda", str(row.get("agenda")),
                "status", str(row.get("status")),
                "statusLabel", statusLabel(str(row.get("status"))),
                "hasMinutes", row.get("minutes") != null && !String.valueOf(row.get("minutes")).trim().isEmpty());
    }

    private String statusLabel(String status) {
        if ("cancelled".equals(status)) {
            return "已取消";
        }
        if ("finished".equals(status)) {
            return "已结束";
        }
        return "已预定";
    }

    private String roomNames() {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT name FROM ai_meeting_room WHERE enabled = 1 ORDER BY id");
            List<String> names = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                names.add(str(row.get("name")));
            }
            return names.isEmpty() ? "暂无可用会议室" : String.join("、", names);
        } catch (Exception e) {
            return "暂无可用会议室";
        }
    }

    private List<Map<String, Object>> resolveAttendees(Object raw, List<String> unknown) {
        List<Map<String, Object>> users = new ArrayList<>();
        if (raw == null) {
            return users;
        }
        Set<String> keys = new LinkedHashSet<>();
        for (String part : String.valueOf(raw).split("[,;，；、\\s]+")) {
            String key = part.trim();
            if (!key.isEmpty()) {
                keys.add(key);
            }
        }
        for (String key : keys) {
            Map<String, Object> found = null;
            try {
                List<Map<String, Object>> exact = jdbc.queryForList(
                        "SELECT user_id, real_name, user_name FROM aoa_user WHERE user_name = ? OR real_name = ? LIMIT 1",
                        key, key);
                if (!exact.isEmpty()) {
                    found = exact.get(0);
                } else {
                    List<Map<String, Object>> fuzzy = jdbc.queryForList(
                            "SELECT user_id, real_name, user_name FROM aoa_user WHERE real_name LIKE ? OR user_name LIKE ? LIMIT 1",
                            "%" + key + "%", "%" + key + "%");
                    if (!fuzzy.isEmpty()) {
                        found = fuzzy.get(0);
                    }
                }
            } catch (Exception e) {
                logger.warn("Failed to resolve attendee {}: {}", key, e.getMessage());
            }
            if (found == null) {
                unknown.add(key);
            } else {
                users.add(found);
            }
        }
        return users;
    }

    private void notify(Long fromUserId, Long toUserId, String title, String content) {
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
            logger.warn("Failed to notify meeting attendee: {}", e.getMessage());
        }
    }

    private String userName(Long userId) {
        if (userId == null) {
            return "";
        }
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT real_name FROM aoa_user WHERE user_id = ?", userId);
            return rows.isEmpty() ? "" : str(rows.get(0).get("real_name"));
        } catch (Exception e) {
            logger.warn("Failed to resolve user name: {}", e.getMessage());
            return "";
        }
    }

    private LocalDateTime parse(String value, boolean endOfDay) {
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

    private static String first(Map<String, Object> body, String... keys) {
        for (String key : keys) {
            String value = optString(body, key);
            if (!value.isEmpty()) {
                return value;
            }
        }
        return "";
    }

    private static String optString(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return "";
        }
        return String.valueOf(body.get(key)).trim();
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

    private static long num(Object value) {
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
            return Long.parseLong(String.valueOf(value).trim());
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
