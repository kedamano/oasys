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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.AiWritingService;
import cn.gson.oasys.ai.tool.AiToolRegistry;
import cn.gson.oasys.ai.tool.ToolContext;
import cn.gson.oasys.ai.tool.ToolResult;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.User;

@RestController
@RequestMapping("/api/workspace")
public class MeetingController {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserDao userDao;

    @Autowired
    private AiWritingService writingService;

    @Autowired
    private AiToolRegistry toolRegistry;

    @GetMapping("/meetings/rooms")
    public Map<String, Object> rooms() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rooms = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT id, name, location, capacity, equipment, enabled FROM ai_meeting_room ORDER BY id")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("location", row.get("location"));
            item.put("capacity", row.get("capacity"));
            item.put("equipment", row.get("equipment"));
            item.put("enabled", num(row.get("enabled")) == 1L);
            rooms.add(item);
        }
        result.put("success", true);
        result.put("rooms", rooms);
        return result;
    }

    @PostMapping("/meetings/rooms")
    public Map<String, Object> createRoom(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        String name = optString(body, "name");
        if (name.isEmpty()) {
            return fail(result, "请填写会议室名称");
        }
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM ai_meeting_room WHERE name = ?", Integer.class, name);
        if (exists != null && exists > 0) {
            return fail(result, "会议室已存在：" + name);
        }
        Integer capacity = null;
        if (body != null && body.get("capacity") != null && !String.valueOf(body.get("capacity")).trim().isEmpty()) {
            try {
                capacity = Integer.parseInt(String.valueOf(body.get("capacity")).trim());
            } catch (NumberFormatException ignored) {
                capacity = null;
            }
        }
        jdbc.update("INSERT INTO ai_meeting_room (name, location, capacity, equipment, enabled, created_at) VALUES (?, ?, ?, ?, 1, NOW())",
                name, optString(body, "location"), capacity, optString(body, "equipment"));
        result.put("success", true);
        result.put("message", "已添加会议室「" + name + "」");
        return result;
    }

    @GetMapping("/meetings")
    public Map<String, Object> meetings(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false, defaultValue = "upcoming") String scope) {
        Map<String, Object> result = new LinkedHashMap<>();
        User me = user(userId);
        String meName = me == null ? "" : me.getRealName();
        String where;
        List<Object> args = new ArrayList<>();
        if ("mine".equals(scope)) {
            where = " WHERE (m.organizer_id = ? OR m.attendees LIKE ?)";
            args.add(userId);
            args.add("%" + meName + "%");
        } else if ("all".equals(scope)) {
            where = "";
        } else {
            where = " WHERE m.status = 'scheduled' AND m.end_time >= NOW()";
        }
        String order = "upcoming".equals(scope) ? " ORDER BY m.start_time ASC" : " ORDER BY m.start_time DESC";
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT m.id, m.title, m.room_id, m.organizer_id, m.start_time, m.end_time, m.attendees, m.agenda, "
                        + "m.status, m.minutes, m.created_at, r.name AS room_name, r.location AS room_location, "
                        + "u.real_name AS organizer_name "
                        + "FROM ai_meeting m LEFT JOIN ai_meeting_room r ON r.id = m.room_id "
                        + "LEFT JOIN aoa_user u ON u.user_id = m.organizer_id" + where + order + " LIMIT 100",
                args.toArray());
        List<Map<String, Object>> meetings = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("title", row.get("title"));
            item.put("roomId", toLong(row.get("room_id")));
            item.put("roomName", row.get("room_name") == null ? "未指定会议室" : row.get("room_name"));
            item.put("roomLocation", row.get("room_location"));
            item.put("organizerId", toLong(row.get("organizer_id")));
            item.put("organizer", row.get("organizer_name"));
            item.put("startTime", fmt(row.get("start_time")));
            item.put("endTime", fmt(row.get("end_time")));
            item.put("attendees", row.get("attendees") == null ? "" : row.get("attendees"));
            item.put("agenda", row.get("agenda") == null ? "" : row.get("agenda"));
            item.put("status", row.get("status"));
            item.put("hasMinutes", row.get("minutes") != null && !String.valueOf(row.get("minutes")).trim().isEmpty());
            item.put("minutes", row.get("minutes") == null ? "" : row.get("minutes"));
            item.put("createdAt", fmt(row.get("created_at")));
            meetings.add(item);
        }
        result.put("success", true);
        result.put("meetings", meetings);
        return result;
    }

    @PostMapping("/meetings")
    public Map<String, Object> createMeeting(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        String title = optString(body, "title");
        if (title.isEmpty()) {
            return fail(result, "请填写会议主题");
        }
        LocalDateTime start = parseDateTime(body == null ? null : body.get("startTime"), false);
        LocalDateTime end = parseDateTime(body == null ? null : body.get("endTime"), false);
        if (start == null || end == null) {
            return fail(result, "请填写会议开始和结束时间");
        }
        if (!end.isAfter(start)) {
            return fail(result, "结束时间必须晚于开始时间");
        }
        Long roomId = toLong(body.get("roomId"));
        Map<String, Object> room = null;
        if (roomId != null) {
            List<Map<String, Object>> rooms = jdbc.queryForList(
                    "SELECT id, name, location, enabled FROM ai_meeting_room WHERE id = ?", roomId);
            if (rooms.isEmpty()) {
                return fail(result, "会议室不存在");
            }
            room = rooms.get(0);
            if (num(room.get("enabled")) != 1L) {
                return fail(result, "会议室已停用");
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
        List<User> attendees = resolveAttendees(body == null ? null : body.get("attendees"));
        StringBuilder attendeeNames = new StringBuilder();
        for (User attendee : attendees) {
            if (attendeeNames.length() > 0) {
                attendeeNames.append(";");
            }
            attendeeNames.append(attendee.getRealName());
        }
        jdbc.update("INSERT INTO ai_meeting (title, room_id, organizer_id, start_time, end_time, attendees, agenda, status, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, 'scheduled', NOW())",
                title, roomId, userId, Timestamp.valueOf(start), Timestamp.valueOf(end),
                attendeeNames.toString(), optString(body, "agenda"));
        Long meetingId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        User me = user(userId);
        String organizerName = me == null ? "组织者" : me.getRealName();
        String roomText = room == null ? "未指定会议室" : room.get("name") + (room.get("location") == null ? "" : "（" + room.get("location") + "）");
        String noticeTitle = "【会议邀请】" + title;
        String noticeContent = "时间：" + start.format(DT) + " ~ " + end.format(DT) + "；地点：" + roomText
                + "；组织者：" + organizerName + (optString(body, "agenda").isEmpty() ? "" : "；议题：" + optString(body, "agenda"));
        for (User attendee : attendees) {
            if (!attendee.getUserId().equals(userId)) {
                notify(userId, attendee.getUserId(), noticeTitle, noticeContent);
            }
        }
        result.put("success", true);
        result.put("meetingId", meetingId);
        result.put("message", "已预定会议「" + title + "」，并通知 " + attendees.size() + " 位参会人");
        return result;
    }

    @PostMapping("/meetings/{id}/cancel")
    public Map<String, Object> cancel(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> meeting = meetingRow(id);
        if (meeting == null) {
            return fail(result, "会议不存在");
        }
        if (!userId.equals(toLong(meeting.get("organizer_id")))) {
            return fail(result, "只有会议组织者可以取消会议");
        }
        if ("cancelled".equals(String.valueOf(meeting.get("status")))) {
            return fail(result, "会议已取消");
        }
        jdbc.update("UPDATE ai_meeting SET status = 'cancelled' WHERE id = ?", id);
        User me = user(userId);
        String organizerName = me == null ? "组织者" : me.getRealName();
        for (User attendee : resolveAttendees(meeting.get("attendees"))) {
            if (!attendee.getUserId().equals(userId)) {
                notify(userId, attendee.getUserId(), "【会议取消】" + meeting.get("title"),
                        organizerName + " 取消了原定于 " + fmt(meeting.get("start_time")) + " 的会议「" + meeting.get("title") + "」。");
            }
        }
        result.put("success", true);
        result.put("message", "已取消会议「" + meeting.get("title") + "」");
        return result;
    }

    @PostMapping("/meetings/{id}/minutes")
    public Map<String, Object> minutes(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> meeting = meetingRow(id);
        if (meeting == null) {
            return fail(result, "会议不存在");
        }
        String notes = optString(body, "notes");
        if (notes.isEmpty()) {
            return fail(result, "请填写会议记录或讨论要点");
        }
        String roomName = "";
        Long roomId = toLong(meeting.get("room_id"));
        if (roomId != null) {
            List<Map<String, Object>> rooms = jdbc.queryForList("SELECT name, location FROM ai_meeting_room WHERE id = ?", roomId);
            if (!rooms.isEmpty()) {
                roomName = String.valueOf(rooms.get(0).get("name")) + (rooms.get(0).get("location") == null ? "" : "（" + rooms.get(0).get("location") + "）");
            }
        }
        User organizer = user(toLong(meeting.get("organizer_id")));
        String context = "会议主题：" + meeting.get("title") + "；时间：" + fmt(meeting.get("start_time")) + " ~ " + fmt(meeting.get("end_time"))
                + "；地点：" + (roomName.isEmpty() ? "未指定" : roomName)
                + "；组织者：" + (organizer == null ? "" : organizer.getRealName())
                + "；参会人：" + (meeting.get("attendees") == null ? "" : meeting.get("attendees"));
        Map<String, Object> written = writingService.write("minutes", notes, "正式", context);
        String minutesText = written.get("text") == null ? "" : String.valueOf(written.get("text"));
        jdbc.update("UPDATE ai_meeting SET minutes = ? WHERE id = ?", minutesText, id);

        Map<String, Object> taskInfo = null;
        boolean createTasks = body != null && Boolean.TRUE.equals(body.get("createTasks"));
        if (createTasks) {
            List<String> assignees = new ArrayList<>();
            for (User attendee : resolveAttendees(meeting.get("attendees"))) {
                assignees.add(attendee.getUserName());
            }
            if (assignees.isEmpty() && organizer != null) {
                assignees.add(organizer.getUserName());
            }
            if (!assignees.isEmpty()) {
                JSONObject args = new JSONObject();
                args.put("title", "落实会议决议：" + meeting.get("title"));
                String description = minutesText.replace('\n', ' ').trim();
                if (description.length() > 200) {
                    description = description.substring(0, 200) + "…";
                }
                args.put("description", description);
                args.put("assignees", assignees);
                args.put("due_date", LocalDate.now().plusDays(3).toString());
                args.put("type", "公事");
                User me = user(userId);
                ToolContext context2 = new ToolContext(userId, null, me == null ? "" : me.getRealName());
                ToolResult taskResult = toolRegistry.invoke("create_task", context2, args);
                taskInfo = new LinkedHashMap<>();
                taskInfo.put("success", taskResult.isSuccess());
                taskInfo.put("summary", taskResult.getSummary());
                taskInfo.put("error", taskResult.getError());
                taskInfo.put("data", taskResult.getData());
            }
        }
        result.put("success", true);
        result.put("minutes", minutesText);
        result.put("generatedBy", written.get("generatedBy"));
        result.put("task", taskInfo);
        result.put("message", "会议纪要已生成" + (taskInfo != null && Boolean.TRUE.equals(taskInfo.get("success")) ? "，并已创建待办任务" : ""));
        return result;
    }

    @DeleteMapping("/meetings/{id}")
    public Map<String, Object> delete(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> meeting = meetingRow(id);
        if (meeting == null) {
            return fail(result, "会议不存在");
        }
        if (!userId.equals(toLong(meeting.get("organizer_id")))) {
            return fail(result, "只有会议组织者可以删除会议");
        }
        jdbc.update("DELETE FROM ai_meeting WHERE id = ?", id);
        result.put("success", true);
        result.put("message", "已删除会议");
        return result;
    }

    private Map<String, Object> meetingRow(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, title, room_id, organizer_id, start_time, end_time, attendees, agenda, status, minutes "
                        + "FROM ai_meeting WHERE id = ?", id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private List<User> resolveAttendees(Object raw) {
        List<User> users = new ArrayList<>();
        if (raw == null) {
            return users;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return users;
        }
        for (String part : text.split("[,;，；、\\s]+")) {
            String key = part.trim();
            if (key.isEmpty()) {
                continue;
            }
            User user = userDao.findByUserName(key);
            if (user == null) {
                List<User> matches = userDao.findbyUserNameLike(key, org.springframework.data.domain.PageRequest.of(0, 1)).getContent();
                user = matches.isEmpty() ? null : matches.get(0);
            }
            if (user != null && !users.contains(user)) {
                users.add(user);
            }
        }
        return users;
    }

    private void notify(Long fromUserId, Long toUserId, String title, String content) {
        jdbc.update("INSERT INTO aoa_notice_list (title, content, notice_time, modify_time, user_id, status_id, type_id, is_top) "
                + "VALUES (?, ?, NOW(), NOW(), ?, 1, 15, 0)", title, content, fromUserId);
        Long noticeId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO aoa_notice_user_relation (relatin_notice_id, relatin_user_id, is_read) VALUES (?, ?, 0)",
                noticeId, toUserId);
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
