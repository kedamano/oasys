package cn.gson.oasys.ai.service;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import cn.gson.oasys.ai.support.CsvUtil;

/**
 * Builds CSV exports (tasks, approvals, done items) and the iCalendar (ICS)
 * feed for personal schedules and meetings. CSV output carries a UTF-8 BOM and
 * CRLF line endings so Excel and WPS open it without mojibake.
 */
@Service
public class ExportService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter ICS_UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final int DONE_PAGE_SIZE = 50;
    private static final int DONE_MAX_PAGES = 40;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MessageCenterService messageCenterService;

    public String tasksCsv(Long userId, String status) {
        String filter = status == null ? "" : status.trim();
        List<List<String>> rows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT t.task_id, t.title, COALESCE(s.status_name, '') AS status_name, COALESCE(ty.type_name, '') AS type_name, "
                        + "COALESCE(u.real_name, '') AS publisher, COALESCE(t.reciverlist, '') AS reciverlist, "
                        + "t.star_time, t.end_time, COALESCE(t.task_describe, '') AS task_describe "
                        + "FROM aoa_task_list t "
                        + "LEFT JOIN aoa_status_list s ON s.status_id = t.status_id "
                        + "LEFT JOIN aoa_type_list ty ON ty.type_id = t.type_id "
                        + "LEFT JOIN aoa_user u ON u.user_id = t.task_push_user_id "
                        + "WHERE t.task_push_user_id = ? OR t.task_id IN (SELECT tu.task_id FROM aoa_task_user tu WHERE tu.task_recive_user_id = ?) "
                        + "ORDER BY t.end_time ASC, t.task_id DESC",
                userId, userId)) {
            String statusName = str(row.get("status_name"));
            if (!matchesTaskFilter(statusName, filter)) {
                continue;
            }
            rows.add(Arrays.asList(
                    CsvUtil.cell(row.get("task_id")),
                    CsvUtil.cell(row.get("title")),
                    CsvUtil.cell(statusName),
                    CsvUtil.cell(row.get("type_name")),
                    CsvUtil.cell(row.get("publisher")),
                    CsvUtil.cell(row.get("reciverlist")),
                    CsvUtil.cell(fmt(row.get("star_time"))),
                    CsvUtil.cell(fmt(row.get("end_time"))),
                    CsvUtil.cell(row.get("task_describe"))));
        }
        return CsvUtil.document(
                Arrays.asList("任务ID", "标题", "状态", "类型", "发布人", "负责人", "开始时间", "截止时间", "描述"),
                rows);
    }

    public String approvalsCsv(Long userId, String scope, String status) {
        String filter = status == null ? "" : status.trim();
        boolean mine = "mine".equalsIgnoreCase(scope == null ? "" : scope.trim());
        List<List<String>> rows = new ArrayList<>();
        if (mine) {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT p.process_id, p.process_name, COALESCE(p.type_name, '') AS type_name, "
                            + "COALESCE(u.real_name, '') AS applicant, COALESCE(s.status_name, '') AS status_name, "
                            + "COALESCE(p.shenuser, '') AS shenuser, p.apply_time, COALESCE(p.process_des, '') AS process_des "
                            + "FROM aoa_process_list p "
                            + "LEFT JOIN aoa_user u ON u.user_id = p.process_user_id "
                            + "LEFT JOIN aoa_status_list s ON s.status_id = p.status_id "
                            + "WHERE p.process_user_id = ? ORDER BY p.apply_time DESC",
                    userId)) {
                String statusName = str(row.get("status_name"));
                if (!filter.isEmpty() && !"全部".equals(filter) && !filter.equals(statusName)) {
                    continue;
                }
                rows.add(Arrays.asList(
                        CsvUtil.cell(row.get("process_id")),
                        CsvUtil.cell(row.get("process_name")),
                        CsvUtil.cell(row.get("type_name")),
                        CsvUtil.cell(row.get("applicant")),
                        CsvUtil.cell(statusName),
                        CsvUtil.cell(row.get("shenuser")),
                        CsvUtil.cell(fmt(row.get("apply_time"))),
                        CsvUtil.cell(row.get("process_des"))));
            }
            return CsvUtil.document(
                    Arrays.asList("流程ID", "标题", "类型", "申请人", "状态", "审批人", "申请时间", "事由"),
                    rows);
        }
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT p.process_id, p.process_name, COALESCE(p.type_name, '') AS type_name, "
                        + "COALESCE(u.real_name, '') AS applicant, COALESCE(p.shenuser, '') AS shenuser, "
                        + "p.apply_time, COALESCE(p.process_des, '') AS process_des, COALESCE(s.status_name, '') AS status_name "
                        + "FROM aoa_reviewed r JOIN aoa_process_list p ON p.process_id = r.pro_id "
                        + "LEFT JOIN aoa_user u ON u.user_id = p.process_user_id "
                        + "LEFT JOIN aoa_status_list s ON s.status_id = p.status_id "
                        + "WHERE r.user_id = ? AND r.status_id = 23 AND COALESCE(r.del, 0) = 0 AND p.status_id IN (23, 24) "
                        + "ORDER BY p.apply_time DESC",
                userId)) {
            String statusName = str(row.get("status_name"));
            if (!filter.isEmpty() && !"全部".equals(filter) && !filter.equals(statusName)) {
                continue;
            }
            rows.add(Arrays.asList(
                    CsvUtil.cell(row.get("process_id")),
                    CsvUtil.cell(row.get("process_name")),
                    CsvUtil.cell(row.get("type_name")),
                    CsvUtil.cell(row.get("applicant")),
                    CsvUtil.cell(statusName.isEmpty() ? "待审批" : statusName),
                    CsvUtil.cell(row.get("shenuser")),
                    CsvUtil.cell(fmt(row.get("apply_time"))),
                    CsvUtil.cell(row.get("process_des"))));
        }
        return CsvUtil.document(
                Arrays.asList("流程ID", "标题", "类型", "申请人", "状态", "当前审批人", "申请时间", "事由"),
                rows);
    }

    @SuppressWarnings("unchecked")
    public String doneCsv(Long userId, String type, String status, String keyword, String from, String to) {
        List<Map<String, Object>> all = new ArrayList<>();
        for (int page = 1; page <= DONE_MAX_PAGES; page++) {
            Map<String, Object> response = messageCenterService.done(userId, type, status, keyword, from, to, page, DONE_PAGE_SIZE);
            Object items = response == null ? null : response.get("items");
            if (!(items instanceof List)) {
                break;
            }
            for (Object raw : (List<?>) items) {
                if (raw instanceof Map) {
                    all.add((Map<String, Object>) raw);
                }
            }
            if (!Boolean.TRUE.equals(response.get("hasMore"))) {
                break;
            }
        }
        List<List<String>> rows = new ArrayList<>();
        for (Map<String, Object> item : all) {
            String note = str(item.get("reason"));
            if (note.isEmpty()) {
                note = str(item.get("advice"));
            }
            rows.add(Arrays.asList(
                    CsvUtil.cell(item.get("categoryLabel")),
                    CsvUtil.cell(item.get("title")),
                    CsvUtil.cell(item.get("subtitle")),
                    CsvUtil.cell(item.get("status")),
                    CsvUtil.cell(item.get("time")),
                    CsvUtil.cell(note)));
        }
        return CsvUtil.document(Arrays.asList("分类", "标题", "摘要", "状态", "时间", "说明"), rows);
    }

    public String calendarIcs(Long userId) {
        List<Map<String, Object>> events = new ArrayList<>();
        String realName = "";
        try {
            List<Map<String, Object>> users = jdbc.queryForList("SELECT real_name FROM aoa_user WHERE user_id = ?", userId);
            if (!users.isEmpty() && users.get(0).get("real_name") != null) {
                realName = String.valueOf(users.get(0).get("real_name"));
            }
        } catch (Exception e) {
            realName = "";
        }
        try {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT s.rc_id, s.title, s.start_time, s.end_time, COALESCE(s.filedescribe, '') AS filedescribe, "
                            + "COALESCE(s.miaoshu, '') AS miaoshu FROM aoa_schedule_list s "
                            + "WHERE s.user_id = ? OR s.rc_id IN (SELECT su.rcid FROM aoa_schedule_user su WHERE su.user_id = ?)",
                    userId, userId)) {
                Date start = toDate(row.get("start_time"));
                if (start == null) {
                    continue;
                }
                Date end = toDate(row.get("end_time"));
                String description = str(row.get("filedescribe"));
                if (description.isEmpty()) {
                    description = str(row.get("miaoshu"));
                }
                Map<String, Object> event = new LinkedHashMap<>();
                event.put("uid", "schedule-" + str(row.get("rc_id")) + "@oasys");
                event.put("title", str(row.get("title")));
                event.put("start", start);
                event.put("end", end == null || !end.after(start) ? new Date(start.getTime() + 3600_000L) : end);
                event.put("description", description);
                event.put("location", "");
                events.add(event);
            }
        } catch (Exception e) {
            // keep the feed usable even if schedule tables are unavailable
        }
        if (!realName.isEmpty()) {
            try {
                for (Map<String, Object> row : jdbc.queryForList(
                        "SELECT m.id, m.title, m.start_time, m.end_time, COALESCE(m.attendees, '') AS attendees, "
                                + "COALESCE(m.agenda, '') AS agenda, COALESCE(r.name, '') AS room_name, "
                                + "COALESCE(r.location, '') AS room_location "
                                + "FROM ai_meeting m LEFT JOIN ai_meeting_room r ON r.id = m.room_id "
                                + "WHERE m.status = 'scheduled' AND (m.organizer_id = ? OR m.attendees LIKE ?)",
                        userId, "%" + realName + "%")) {
                    Date start = toDate(row.get("start_time"));
                    if (start == null) {
                        continue;
                    }
                    Date end = toDate(row.get("end_time"));
                    String room = str(row.get("room_name"));
                    String location = str(row.get("room_location"));
                    if (!room.isEmpty()) {
                        location = location.isEmpty() ? room : room + "（" + location + "）";
                    }
                    String description = str(row.get("agenda"));
                    String attendees = str(row.get("attendees"));
                    if (!attendees.isEmpty()) {
                        description = description.isEmpty() ? "参会人：" + attendees : description + "\n参会人：" + attendees;
                    }
                    Map<String, Object> event = new LinkedHashMap<>();
                    event.put("uid", "meeting-" + str(row.get("id")) + "@oasys");
                    event.put("title", str(row.get("title")));
                    event.put("start", start);
                    event.put("end", end == null || !end.after(start) ? new Date(start.getTime() + 3600_000L) : end);
                    event.put("description", description);
                    event.put("location", location);
                    events.add(event);
                }
            } catch (Exception e) {
                // meetings are optional in the feed
            }
        }
        events.sort(Comparator.comparing(event -> ((Date) event.get("start")).getTime()));
        String stamp = ICS_UTC.format(Instant.now());
        StringBuilder sb = new StringBuilder();
        appendLine(sb, "BEGIN:VCALENDAR");
        appendLine(sb, "VERSION:2.0");
        appendLine(sb, "PRODID:-//OASYS//AI OA Calendar//CN");
        appendLine(sb, "CALSCALE:GREGORIAN");
        appendLine(sb, "METHOD:PUBLISH");
        appendLine(sb, "X-WR-CALNAME:" + icsText("OASYS 日程与会议"));
        appendLine(sb, "X-WR-TIMEZONE:Asia/Shanghai");
        appendLine(sb, "REFRESH-INTERVAL;VALUE=DURATION:PT1H");
        appendLine(sb, "X-PUBLISHED-TTL:PT1H");
        for (Map<String, Object> event : events) {
            appendLine(sb, "BEGIN:VEVENT");
            appendLine(sb, "UID:" + event.get("uid"));
            appendLine(sb, "DTSTAMP:" + stamp);
            appendLine(sb, "DTSTART:" + ICS_UTC.format(((Date) event.get("start")).toInstant()));
            appendLine(sb, "DTEND:" + ICS_UTC.format(((Date) event.get("end")).toInstant()));
            appendLine(sb, "SUMMARY:" + icsText(str(event.get("title"))));
            String description = str(event.get("description"));
            if (!description.isEmpty()) {
                appendLine(sb, "DESCRIPTION:" + icsText(description));
            }
            String location = str(event.get("location"));
            if (!location.isEmpty()) {
                appendLine(sb, "LOCATION:" + icsText(location));
            }
            appendLine(sb, "STATUS:CONFIRMED");
            appendLine(sb, "END:VEVENT");
        }
        appendLine(sb, "END:VCALENDAR");
        return sb.toString();
    }

    static boolean matchesTaskFilter(String statusName, String filter) {
        if (filter == null || filter.isEmpty() || "全部".equals(filter)) {
            return true;
        }
        if ("未完成".equals(filter)) {
            return !"已完成".equals(statusName) && !"已取消".equals(statusName);
        }
        return filter.equals(statusName);
    }

    static String icsText(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\")
                .replace("\r\n", "\\n")
                .replace("\n", "\\n")
                .replace("\r", "\\n")
                .replace(";", "\\;")
                .replace(",", "\\,");
    }

    static void appendLine(StringBuilder sb, String content) {
        String line = content == null ? "" : content;
        int index = 0;
        boolean first = true;
        while (index < line.length()) {
            int maxBytes = first ? 75 : 74;
            int end = index;
            int used = 0;
            while (end < line.length()) {
                int cp = line.codePointAt(end);
                int size = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
                if (used + size > maxBytes) {
                    break;
                }
                used += size;
                end += Character.charCount(cp);
            }
            if (end == index) {
                end = index + Character.charCount(line.codePointAt(index));
            }
            if (!first) {
                sb.append(' ');
            }
            sb.append(line, index, end).append("\r\n");
            index = end;
            first = false;
        }
        if (line.isEmpty()) {
            sb.append("\r\n");
        }
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private String fmt(Object value) {
        Date date = toDate(value);
        if (date == null) {
            return "";
        }
        return DT.format(LocalDateTime.ofInstant(date.toInstant(), SHANGHAI));
    }

    private Date toDate(Object value) {
        LocalDateTime wall = null;
        if (value instanceof LocalDateTime) {
            wall = (LocalDateTime) value;
        } else if (value instanceof Timestamp) {
            wall = ((Timestamp) value).toLocalDateTime();
        } else if (value instanceof Date) {
            wall = new Timestamp(((Date) value).getTime()).toLocalDateTime();
        }
        if (wall == null) {
            return null;
        }
        return Date.from(wall.atZone(SHANGHAI).toInstant());
    }
}
