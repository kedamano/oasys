package cn.gson.oasys.ai.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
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
 * Calendar month view and schedule maintenance: lists the current user's own
 * and shared schedules for a calendar month, and lets owners edit or delete
 * their schedules.
 */
@Service
public class ScheduleService {

    private static final Logger logger = LoggerFactory.getLogger(ScheduleService.class);
    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final Map<Long, String> PRIORITY_LABELS = new LinkedHashMap<>();
    private static final Map<String, Long> PRIORITY_IDS = new LinkedHashMap<>();

    static {
        PRIORITY_LABELS.put(27L, "一般");
        PRIORITY_LABELS.put(28L, "重要");
        PRIORITY_LABELS.put(29L, "紧急");
        PRIORITY_IDS.put("一般", 27L);
        PRIORITY_IDS.put("重要", 28L);
        PRIORITY_IDS.put("紧急", 29L);
    }

    @Autowired
    private JdbcTemplate jdbc;

    public Map<String, Object> month(Long userId, String month) {
        YearMonth ym;
        if (month == null || month.trim().isEmpty()) {
            ym = YearMonth.now(OaToolSupport.ZONE);
        } else {
            try {
                ym = YearMonth.parse(month.trim());
            } catch (Exception e) {
                return error("月份格式应为 yyyy-MM");
            }
        }
        LocalDate first = ym.atDay(1);
        LocalDate last = ym.atEndOfMonth();
        Timestamp start = Timestamp.valueOf(first.atStartOfDay());
        Timestamp end = Timestamp.valueOf(ym.plusMonths(1).atDay(1).atStartOfDay());
        List<Map<String, Object>> items = new ArrayList<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT DISTINCT s.rc_id, s.title, s.start_time, s.end_time, s.filedescribe, s.status_id, s.user_id, "
                            + "s.is_remind, COALESCE(st.status_name, '') AS priority, COALESCE(u.real_name, '') AS owner_name "
                            + "FROM aoa_schedule_list s "
                            + "LEFT JOIN aoa_schedule_user su ON su.rcid = s.rc_id "
                            + "LEFT JOIN aoa_status_list st ON st.status_id = s.status_id "
                            + "LEFT JOIN aoa_user u ON u.user_id = s.user_id "
                            + "WHERE (s.user_id = ? OR su.user_id = ?) AND s.start_time >= ? AND s.start_time < ? "
                            + "ORDER BY s.start_time ASC LIMIT 500",
                    userId, userId, start, end);
            for (Map<String, Object> row : rows) {
                Long ownerId = toLong(row.get("user_id"));
                Long statusId = toLong(row.get("status_id"));
                String priority = str(row.get("priority"));
                if (priority.isEmpty()) {
                    priority = PRIORITY_LABELS.getOrDefault(statusId, "一般");
                }
                items.add(OaToolSupport.map(
                        "id", toLong(row.get("rc_id")),
                        "title", str(row.get("title")),
                        "startTime", fmtDateTime(row.get("start_time")),
                        "endTime", fmtDateTime(row.get("end_time")),
                        "description", str(row.get("filedescribe")),
                        "priority", priority,
                        "owner", str(row.get("owner_name")),
                        "ownerId", ownerId,
                        "shared", ownerId != null && !ownerId.equals(userId),
                        "editable", ownerId != null && ownerId.equals(userId),
                        "remind", toBool(row.get("is_remind"))));
            }
        } catch (Exception e) {
            logger.warn("Failed to load schedule month {}: {}", ym, e.getMessage());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("month", ym.toString());
        result.put("monthLabel", ym.getYear() + "年" + ym.getMonthValue() + "月");
        result.put("firstDay", first.format(DATE));
        result.put("lastDay", last.format(DATE));
        result.put("today", LocalDate.now(OaToolSupport.ZONE).format(DATE));
        result.put("schedules", items);
        return result;
    }

    public Map<String, Object> update(Long userId, Long id, Map<String, Object> body) {
        Map<String, Object> row = loadSchedule(id);
        if (row == null) {
            return error("日程不存在");
        }
        Long ownerId = toLong(row.get("user_id"));
        if (ownerId == null || !ownerId.equals(userId)) {
            return error("只能修改自己的日程");
        }
        if (body == null) {
            return error("请求参数不正确");
        }
        String title = body.get("title") == null ? str(row.get("title")) : String.valueOf(body.get("title")).trim();
        if (title.isEmpty()) {
            return error("请填写日程标题");
        }
        if (title.length() > 100) {
            return error("日程标题不能超过 100 个字");
        }
        LocalDateTime start = parseDateTime(body.get("startTime") != null ? body.get("startTime") : body.get("start_time"));
        if (start == null) {
            start = toDateTime(row.get("start_time"));
        }
        LocalDateTime end = parseDateTime(body.get("endTime") != null ? body.get("endTime") : body.get("end_time"));
        if (end == null) {
            end = toDateTime(row.get("end_time"));
        }
        if (start == null) {
            return error("请选择开始时间");
        }
        if (end == null || !end.isAfter(start)) {
            return error("结束时间必须晚于开始时间");
        }
        String description = body.get("description") != null ? String.valueOf(body.get("description")).trim()
                : str(row.get("filedescribe"));
        if (description.length() > 255) {
            return error("日程描述不能超过 255 个字");
        }
        Long statusId = toLong(row.get("status_id"));
        String priority = body.get("priority") == null ? "" : String.valueOf(body.get("priority")).trim();
        if (!priority.isEmpty()) {
            Long mapped = mapPriority(priority);
            if (mapped == null) {
                return error("优先级只能是 一般 / 重要 / 紧急");
            }
            statusId = mapped;
        }
        boolean remind = body.get("remind") == null ? toBool(row.get("is_remind"))
                : Boolean.parseBoolean(String.valueOf(body.get("remind")));
        try {
            int updated = jdbc.update(
                    "UPDATE aoa_schedule_list SET title = ?, start_time = ?, end_time = ?, filedescribe = ?, status_id = ?, "
                            + "is_remind = ? WHERE rc_id = ? AND user_id = ?",
                    title, Timestamp.valueOf(start), Timestamp.valueOf(end), description, statusId, remind ? 1 : 0, id,
                    userId);
            if (updated == 0) {
                return error("日程不存在");
            }
        } catch (Exception e) {
            logger.warn("Failed to update schedule {}: {}", id, e.getMessage());
            return error("更新日程失败");
        }
        Map<String, Object> schedule = OaToolSupport.map(
                "id", id,
                "title", title,
                "startTime", start.format(DATETIME),
                "endTime", end.format(DATETIME),
                "description", description,
                "priority", PRIORITY_LABELS.getOrDefault(statusId, "一般"),
                "remind", remind);
        return OaToolSupport.map("success", true, "message", "日程已更新", "schedule", schedule);
    }

    public Map<String, Object> delete(Long userId, Long id) {
        Map<String, Object> row = loadSchedule(id);
        if (row == null) {
            return error("日程不存在");
        }
        Long ownerId = toLong(row.get("user_id"));
        if (ownerId == null || !ownerId.equals(userId)) {
            return error("只能删除自己的日程");
        }
        try {
            int updated = jdbc.update("DELETE FROM aoa_schedule_list WHERE rc_id = ? AND user_id = ?", id, userId);
            if (updated == 0) {
                return error("日程不存在");
            }
        } catch (Exception e) {
            logger.warn("Failed to delete schedule {}: {}", id, e.getMessage());
            return error("删除日程失败");
        }
        try {
            jdbc.update("DELETE FROM aoa_schedule_user WHERE rcid = ?", id);
        } catch (Exception e) {
            logger.warn("Failed to clean schedule sharing for {}: {}", id, e.getMessage());
        }
        return OaToolSupport.map("success", true, "message", "日程已删除");
    }

    /**
     * Resolves one of the user's own schedules by id or by title keyword, used
     * by assistant tools that reschedule or cancel a schedule.
     */
    public Map<String, Object> resolveOwnSchedule(Long userId, Long scheduleId, String titleKeyword) {
        if (scheduleId != null) {
            Map<String, Object> row = loadSchedule(scheduleId);
            if (row == null) {
                return error("日程不存在");
            }
            Long ownerId = toLong(row.get("user_id"));
            if (ownerId == null || !ownerId.equals(userId)) {
                return error("只能操作自己的日程");
            }
            return scheduleSummary(row);
        }
        String keyword = titleKeyword == null ? "" : titleKeyword.trim();
        if (keyword.isEmpty()) {
            return error("请提供日程 ID 或日程标题");
        }
        List<Map<String, Object>> matches = new ArrayList<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT rc_id, title, start_time, end_time, filedescribe, status_id, user_id, is_remind "
                            + "FROM aoa_schedule_list WHERE user_id = ? AND title LIKE ? ORDER BY start_time DESC LIMIT 5",
                    userId, "%" + keyword + "%");
            for (Map<String, Object> row : rows) {
                Long ownerId = toLong(row.get("user_id"));
                if (ownerId != null && ownerId.equals(userId)) {
                    matches.add(row);
                }
            }
        } catch (Exception e) {
            logger.warn("Failed to resolve schedule by title: {}", e.getMessage());
            return error("查询日程失败");
        }
        if (matches.isEmpty()) {
            return error("没有找到匹配的日程，请提供日程标题或 ID");
        }
        if (matches.size() > 1) {
            StringBuilder titles = new StringBuilder();
            for (Map<String, Object> match : matches) {
                if (titles.length() > 0) {
                    titles.append("、");
                }
                titles.append("「").append(str(match.get("title"))).append("」");
            }
            return error("找到多个匹配的日程，请提供更精确的标题或日程 ID：" + titles);
        }
        return scheduleSummary(matches.get(0));
    }

    private Map<String, Object> scheduleSummary(Map<String, Object> row) {
        Long statusId = toLong(row.get("status_id"));
        String priority = PRIORITY_LABELS.getOrDefault(statusId, "一般");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("id", toLong(row.get("rc_id")));
        result.put("title", str(row.get("title")));
        result.put("startTime", fmtDateTime(row.get("start_time")));
        result.put("endTime", fmtDateTime(row.get("end_time")));
        result.put("description", str(row.get("filedescribe")));
        result.put("priority", priority);
        result.put("remind", toBool(row.get("is_remind")));
        return result;
    }

    // ---------- helpers ----------

    private Map<String, Object> loadSchedule(Long id) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT rc_id, title, start_time, end_time, filedescribe, status_id, user_id, is_remind "
                            + "FROM aoa_schedule_list WHERE rc_id = ?",
                    id);
            return rows.isEmpty() ? null : rows.get(0);
        } catch (Exception e) {
            logger.warn("Failed to load schedule {}: {}", id, e.getMessage());
            return null;
        }
    }

    private Long mapPriority(String priority) {
        try {
            Long statusId = jdbc.queryForObject(
                    "SELECT status_id FROM aoa_status_list WHERE status_model = 'aoa_schedule_list' AND status_name = ?",
                    Long.class, priority);
            if (statusId != null) {
                return statusId;
            }
        } catch (Exception e) {
            logger.warn("Failed to resolve schedule priority {}: {}", priority, e.getMessage());
        }
        return PRIORITY_IDS.get(priority);
    }

    private LocalDateTime parseDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDateTime) {
            return (LocalDateTime) value;
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime();
        }
        String text = String.valueOf(value).trim().replace('T', ' ');
        if (text.isEmpty()) {
            return null;
        }
        try {
            if (text.length() >= 16) {
                return LocalDateTime.parse(text.substring(0, 16), DATETIME);
            }
            if (text.length() == 10) {
                return LocalDate.parse(text, DATE).atStartOfDay();
            }
        } catch (Exception ignored) {
            // fall through
        }
        return null;
    }

    private LocalDateTime toDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime();
        }
        if (value instanceof LocalDateTime) {
            return (LocalDateTime) value;
        }
        if (value instanceof java.sql.Date) {
            return ((java.sql.Date) value).toLocalDate().atStartOfDay();
        }
        if (value instanceof java.util.Date) {
            return Instant.ofEpochMilli(((java.util.Date) value).getTime()).atZone(OaToolSupport.ZONE).toLocalDateTime();
        }
        return parseDateTime(value);
    }

    private String fmtDateTime(Object value) {
        if (value == null) {
            return "";
        }
        LocalDateTime dateTime = toDateTime(value);
        if (dateTime != null) {
            return dateTime.format(DATETIME);
        }
        String text = String.valueOf(value).trim();
        return text.length() > 16 ? text.substring(0, 16) : text;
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

    private boolean toBool(Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue() != 0;
        }
        if (value instanceof String) {
            String text = ((String) value).trim();
            return "1".equals(text) || "true".equalsIgnoreCase(text);
        }
        return false;
    }
}
