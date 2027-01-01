package cn.gson.oasys.ai.service;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import cn.gson.oasys.ai.tool.OaToolSupport;
import cn.gson.oasys.model.dao.attendcedao.AttendceDao;
import cn.gson.oasys.model.dao.daymanagedao.DaymanageDao;
import cn.gson.oasys.model.dao.processdao.ProcessListDao;
import cn.gson.oasys.model.dao.processdao.ReviewedDao;
import cn.gson.oasys.model.dao.taskdao.TaskDao;
import cn.gson.oasys.model.dao.taskdao.TaskuserDao;
import cn.gson.oasys.model.entity.attendce.Attends;
import cn.gson.oasys.model.entity.process.AubUser;
import cn.gson.oasys.model.entity.process.ProcessList;
import cn.gson.oasys.model.entity.schedule.ScheduleList;
import cn.gson.oasys.model.entity.task.Tasklist;
import cn.gson.oasys.model.entity.user.User;

/**
 * Aggregates the current user's work context for the daily briefing and the
 * get_today_briefing tool.
 */
@Service
public class BriefingService {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DaymanageDao daymanageDao;

    @Autowired
    private TaskDao taskDao;

    @Autowired
    private TaskuserDao taskuserDao;

    @Autowired
    private ReviewedDao reviewedDao;

    @Autowired
    private ProcessListDao processListDao;

    @Autowired
    private AttendceDao attendceDao;

    @Autowired
    private OaToolSupport support;

    public Map<String, Object> collect(Long userId) {
        User user = support.user(userId);
        Date now = new Date();
        Date todayStart = OaToolSupport.startOfToday();
        Date todayEnd = OaToolSupport.endOfToday();
        Date horizon = new Date(OaToolSupport.plusDays(todayStart, 3).getTime() + 24L * 3600 * 1000 - 1000);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", OaToolSupport.formatDate(now));
        data.put("user", OaToolSupport.map(
                "name", user.getRealName(),
                "dept", user.getDept() == null ? "" : user.getDept().getDeptName(),
                "position", user.getPosition() == null ? "" : user.getPosition().getName()));

        data.put("schedules", collectSchedules(user, todayStart, horizon));
        data.put("tasks", collectTasks(user, now));
        data.put("pendingApprovals", collectPendingApprovals(user));
        data.put("pendingAttendanceFixes", collectPendingAttendanceFixes(user));
        data.put("notices", collectNotices(userId));
        data.put("attendance", collectAttendance(userId, todayStart, todayEnd));
        data.put("myPendingProcesses", collectMyPendingProcesses(userId));
        return data;
    }

    private List<Map<String, Object>> collectSchedules(User user, Date from, Date to) {
        Map<Long, ScheduleList> merged = new LinkedHashMap<>();
        for (ScheduleList s : daymanageDao.findByUser(user)) {
            merged.put(s.getRcId(), s);
        }
        for (ScheduleList s : daymanageDao.findByUsers(Collections.singletonList(user))) {
            merged.putIfAbsent(s.getRcId(), s);
        }
        List<ScheduleList> matched = new ArrayList<>();
        for (ScheduleList s : merged.values()) {
            if (s.getStartTime() == null) {
                continue;
            }
            Date end = s.getEndTime() == null ? s.getStartTime() : s.getEndTime();
            if (!end.before(from) && !s.getStartTime().after(to)) {
                matched.add(s);
            }
        }
        matched.sort(Comparator.comparing(ScheduleList::getStartTime));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ScheduleList s : matched) {
            if (rows.size() >= 8) {
                break;
            }
            rows.add(OaToolSupport.map(
                    "title", s.getTitle(),
                    "startTime", OaToolSupport.formatDateTime(s.getStartTime()),
                    "endTime", OaToolSupport.formatDateTime(s.getEndTime()),
                    "description", s.getDescribe()));
        }
        return rows;
    }

    private Map<String, Object> collectTasks(User user, Date now) {
        Map<Long, Tasklist> merged = new LinkedHashMap<>();
        for (Long taskId : taskuserDao.findByUserId(user.getUserId())) {
            taskDao.findById(taskId).ifPresent(t -> merged.put(t.getTaskId(), t));
        }
        for (Tasklist t : taskDao.findByUsersId(user, PageRequest.of(0, 50)).getContent()) {
            merged.putIfAbsent(t.getTaskId(), t);
        }
        List<Tasklist> open = new ArrayList<>();
        int overdue = 0;
        for (Tasklist t : merged.values()) {
            String status = support.statusName(t.getStatusId() == null ? null : t.getStatusId().longValue());
            if ("已完成".equals(status) || "已取消".equals(status)) {
                continue;
            }
            open.add(t);
            if (t.getEndTime() != null && t.getEndTime().before(now)) {
                overdue++;
            }
        }
        open.sort(Comparator.comparing(t -> t.getEndTime() == null ? new Date(Long.MAX_VALUE) : t.getEndTime()));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Tasklist t : open) {
            if (rows.size() >= 8) {
                break;
            }
            rows.add(OaToolSupport.map(
                    "taskId", t.getTaskId(),
                    "title", t.getTitle(),
                    "status", support.statusName(t.getStatusId() == null ? null : t.getStatusId().longValue()),
                    "endTime", OaToolSupport.formatDateTime(t.getEndTime()),
                    "overdue", t.getEndTime() != null && t.getEndTime().before(now)));
        }
        return OaToolSupport.map("openCount", open.size(), "overdueCount", overdue, "items", rows);
    }

    private Map<String, Object> collectPendingApprovals(User user) {
        List<AubUser> page = reviewedDao.findByUserIdOrderByStatusId(user, false, PageRequest.of(0, 100)).getContent();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (AubUser item : page) {
            if (item.getStatusId() == null || item.getStatusId() != 23L) {
                continue;
            }
            ProcessList process = processListDao.findById(item.getProcessId()).orElse(null);
            Map<String, Object> row = OaToolSupport.map(
                    "processId", item.getProcessId(),
                    "type", item.getTypeNmae(),
                    "title", item.getProcessName(),
                    "applicant", item.getUserName(),
                    "applyTime", OaToolSupport.formatDateTime(item.getApplyTime()));
            if (process != null) {
                row.put("reason", process.getProcessDescribe());
            }
            rows.add(row);
        }
        List<Map<String, Object>> top = rows.size() > 5 ? new ArrayList<>(rows.subList(0, 5)) : rows;
        return OaToolSupport.map("count", rows.size(), "items", top);
    }

    private Map<String, Object> collectPendingAttendanceFixes(User user) {
        List<Map<String, Object>> items = new ArrayList<>();
        if (user == null || user.getUserId() == null) {
            return OaToolSupport.map("count", 0, "items", items);
        }
        Long userId = user.getUserId();
        try {
            Integer adminCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM aoa_user WHERE user_id = ? AND role_id <= 4", Integer.class, userId);
            if (adminCount == null || adminCount == 0) {
                return OaToolSupport.map("count", 0, "items", items);
            }
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT f.id, f.fix_date, f.fix_time, f.fix_type, f.reason, f.created_at, "
                            + "COALESCE(u.real_name, '') AS applicant, COALESCE(d.dept_name, '') AS dept "
                            + "FROM ai_attendance_fix f LEFT JOIN aoa_user u ON u.user_id = f.user_id "
                            + "LEFT JOIN aoa_dept d ON d.dept_id = u.dept_id "
                            + "WHERE f.status = 'pending' AND f.user_id <> ? ORDER BY f.created_at ASC, f.id ASC LIMIT 20",
                    userId);
            for (Map<String, Object> row : rows) {
                items.add(OaToolSupport.map(
                        "id", row.get("id"),
                        "applicant", row.get("applicant") == null ? "" : String.valueOf(row.get("applicant")),
                        "dept", row.get("dept") == null ? "" : String.valueOf(row.get("dept")),
                        "fixDate", dateText(row.get("fix_date")),
                        "fixTime", row.get("fix_time") == null ? "" : String.valueOf(row.get("fix_time")),
                        "fixType", row.get("fix_type") == null ? "" : String.valueOf(row.get("fix_type")),
                        "reason", row.get("reason") == null ? "" : String.valueOf(row.get("reason")),
                        "applyTime", dateTimeText(row.get("created_at"))));
            }
        } catch (Exception e) {
            return OaToolSupport.map("count", 0, "items", items);
        }
        return OaToolSupport.map("count", items.size(), "items", items.size() > 5 ? items.subList(0, 5) : items);
    }

    private String dateText(Object value) {
        if (value instanceof java.sql.Date) {
            return ((java.sql.Date) value).toLocalDate().toString();
        }
        if (value instanceof java.time.LocalDateTime) {
            return ((java.time.LocalDateTime) value).toLocalDate().toString();
        }
        if (value instanceof java.time.LocalDate) {
            return value.toString();
        }
        if (value instanceof Timestamp) {
            return OaToolSupport.formatDate(new Date(((Timestamp) value).getTime()));
        }
        if (value instanceof Date) {
            return OaToolSupport.formatDate((Date) value);
        }
        return value == null ? "" : String.valueOf(value);
    }

    private String dateTimeText(Object value) {
        if (value instanceof java.time.LocalDateTime) {
            return OaToolSupport.formatDateTime(
                    Date.from(((java.time.LocalDateTime) value).atZone(OaToolSupport.ZONE).toInstant()));
        }
        if (value instanceof Timestamp) {
            return OaToolSupport.formatDateTime(new Date(((Timestamp) value).getTime()));
        }
        if (value instanceof Date) {
            return OaToolSupport.formatDateTime((Date) value);
        }
        return value == null ? "" : String.valueOf(value);
    }

    private Map<String, Object> collectNotices(Long userId) {
        String sql = "SELECT n.notice_id, n.title, n.modify_time, u.is_read "
                + "FROM aoa_notice_list n JOIN aoa_notice_user_relation u ON n.notice_id = u.relatin_notice_id "
                + "WHERE u.relatin_user_id = ? ORDER BY n.is_top DESC, u.is_read ASC, n.modify_time DESC";
        List<Map<String, Object>> all = jdbcTemplate.queryForList(sql, userId);
        int unread = 0;
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : all) {
            boolean read = toInt(row.get("is_read")) == 1;
            if (!read) {
                unread++;
            }
            if (rows.size() < 3) {
                Object time = row.get("modify_time");
                Date date = time instanceof Timestamp ? new Date(((Timestamp) time).getTime()) : null;
                rows.add(OaToolSupport.map(
                        "title", row.get("title"),
                        "time", OaToolSupport.formatDateTime(date),
                        "read", read));
            }
        }
        return OaToolSupport.map("total", all.size(), "unread", unread, "latest", rows);
    }

    private Map<String, Object> collectAttendance(Long userId, Date from, Date to) {
        List<Attends> all = attendceDao.findByUserOrderByAttendsTimeDesc(userId, PageRequest.of(0, 50)).getContent();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Attends a : all) {
            if (a.getAttendsTime() == null || a.getAttendsTime().before(from) || a.getAttendsTime().after(to)) {
                continue;
            }
            rows.add(OaToolSupport.map(
                    "time", a.getAttendHmtime(),
                    "status", attendanceStatus(a.getStatusId()),
                    "remark", a.getAttendsRemark()));
        }
        return OaToolSupport.map("todayRecords", rows);
    }

    private String attendanceStatus(Long statusId) {
        if (statusId == null) {
            return "未知";
        }
        if (statusId == 46L) {
            return "请假";
        }
        if (statusId == 47L) {
            return "出差";
        }
        String name = support.statusName(statusId);
        return name == null || name.isEmpty() ? "未知" : name;
    }

    private Map<String, Object> collectMyPendingProcesses(Long userId) {
        List<ProcessList> all = processListDao.findByuserId(userId, PageRequest.of(0, 100)).getContent();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ProcessList p : all) {
            if (p.getStatusId() != null && (p.getStatusId() == 23L || p.getStatusId() == 24L)) {
                rows.add(OaToolSupport.map(
                        "processId", p.getProcessId(),
                        "type", p.getTypeNmae(),
                        "title", p.getProcessName(),
                        "status", support.statusName(p.getStatusId()),
                        "applyTime", OaToolSupport.formatDateTime(p.getApplyTime())));
            }
        }
        return OaToolSupport.map("count", rows.size(), "items", rows.size() > 5 ? rows.subList(0, 5) : rows);
    }

    private int toInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof Boolean) {
            return ((Boolean) value) ? 1 : 0;
        }
        return 0;
    }
}
