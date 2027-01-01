package cn.gson.oasys.ai.service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import cn.gson.oasys.ai.dao.AiSubscriptionRepository;
import cn.gson.oasys.ai.entity.AiSubscription;
import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * Derives actionable reminders from the user's current work context and
 * subscription rules.
 */
@Service
public class ReminderService {

    @Autowired
    private BriefingService briefingService;

    @Autowired
    private AiSubscriptionRepository subscriptionRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> collect(Long userId) {
        Map<String, Object> data = briefingService.collect(userId);
        List<Map<String, Object>> reminders = new ArrayList<>();

        Map<String, Object> tasks = castMap(data.get("tasks"));
        List<Map<String, Object>> taskItems = (List<Map<String, Object>>) tasks.get("items");
        if (taskItems != null) {
            Date now = new Date();
            Date soon = new Date(now.getTime() + 24L * 3600 * 1000);
            for (Map<String, Object> task : taskItems) {
                String end = String.valueOf(task.getOrDefault("endTime", ""));
                if (Boolean.TRUE.equals(task.get("overdue"))) {
                    reminders.add(reminder("task", "danger", "任务已逾期",
                            "「" + task.get("title") + "」已逾期，截止 " + end, "/tasks"));
                } else {
                    try {
                        Date due = OaToolSupport.parseDateTime(end, false);
                        if (due != null && !due.after(soon)) {
                            reminders.add(reminder("task", "warning", "任务即将到期",
                                    "「" + task.get("title") + "」将于 " + end + " 到期", "/tasks"));
                        }
                    } catch (Exception ignored) {
                        // ignore unparseable dates
                    }
                }
            }
        }

        Map<String, Object> approvals = castMap(data.get("pendingApprovals"));
        int approvalCount = toInt(approvals.get("count"));
        if (approvalCount > 0) {
            reminders.add(reminder("approval", "warning", "待你审批",
                    "有 " + approvalCount + " 条申请等待你处理", "/approvals"));
        }
        List<Map<String, Object>> approvalItems = (List<Map<String, Object>>) approvals.get("items");
        if (approvalItems != null) {
            Date now = new Date();
            int added = 0;
            for (Map<String, Object> item : approvalItems) {
                if (added >= 3) {
                    break;
                }
                String applyTime = String.valueOf(item.getOrDefault("applyTime", ""));
                try {
                    Date applied = OaToolSupport.parseDateTime(applyTime, false);
                    if (applied != null && now.getTime() - applied.getTime() > 24L * 3600 * 1000) {
                        reminders.add(reminder("approval", "warning", "审批已等待超过 24 小时",
                                "「" + item.get("title") + "」（" + item.get("applicant") + "）自 " + applyTime + " 起等待处理",
                                "/approvals"));
                        added++;
                    }
                } catch (Exception ignored) {
                    // ignore unparseable dates
                }
            }
        }

        Map<String, Object> attendanceFixes = castMap(data.get("pendingAttendanceFixes"));
        int fixCount = toInt(attendanceFixes.get("count"));
        if (fixCount > 0) {
            reminders.add(reminder("attendance_fix", "warning", "待你审批的补卡",
                    "有 " + fixCount + " 条补卡申请等待你处理，可在待办工作台直接通过或驳回", "/todo"));
        }

        Map<String, Object> notices = castMap(data.get("notices"));
        int unread = toInt(notices.get("unread"));
        if (unread > 0) {
            reminders.add(reminder("notice", "info", "未读通知",
                    "有 " + unread + " 条通知尚未阅读", "/notices"));
        }

        List<Map<String, Object>> schedules = (List<Map<String, Object>>) data.get("schedules");
        if (schedules != null) {
            String today = String.valueOf(data.get("date"));
            for (Map<String, Object> schedule : schedules) {
                String start = String.valueOf(schedule.getOrDefault("startTime", ""));
                if (start.startsWith(today)) {
                    String time = start.length() >= 16 ? start.substring(11, 16) : start;
                    reminders.add(reminder("schedule", "info", "今日日程",
                            "「" + schedule.get("title") + "」" + time + " 开始", "/schedule"));
                    break;
                }
            }
        }

        Map<String, Object> attendance = castMap(data.get("attendance"));
        List<?> todayRecords = (List<?>) attendance.get("todayRecords");
        if (todayRecords == null || todayRecords.isEmpty()) {
            reminders.add(reminder("attendance", "info", "今日尚未签到",
                    "记得在考勤管理中完成签到", "/attendance"));
        }

        reminders.addAll(subscriptionReminders(userId, approvalItems, taskItems));
        return reminders;
    }

    private List<Map<String, Object>> subscriptionReminders(Long userId, List<Map<String, Object>> approvalItems,
            List<Map<String, Object>> taskItems) {
        List<Map<String, Object>> reminders = new ArrayList<>();
        List<AiSubscription> subscriptions = subscriptionRepository.findByUserIdOrderByIdDesc(userId);
        for (AiSubscription subscription : subscriptions) {
            String keyword = subscription.getKeyword() == null ? "" : subscription.getKeyword().trim();
            if (keyword.isEmpty()) {
                continue;
            }
            String type = subscription.getType() == null ? "" : subscription.getType();
            switch (type) {
                case "approval_type": {
                    int matches = 0;
                    if (approvalItems != null) {
                        for (Map<String, Object> item : approvalItems) {
                            String itemType = String.valueOf(item.getOrDefault("type", ""));
                            String title = String.valueOf(item.getOrDefault("title", ""));
                            if (itemType.contains(keyword) || title.contains(keyword)) {
                                matches++;
                            }
                        }
                    }
                    if (matches > 0) {
                        reminders.add(reminder("subscription", "warning", "订阅提醒：" + keyword,
                                "有 " + matches + " 条「" + keyword + "」相关申请等待你审批", "/approvals"));
                    }
                    break;
                }
                case "task_keyword": {
                    int matches = 0;
                    if (taskItems != null) {
                        for (Map<String, Object> task : taskItems) {
                            if (String.valueOf(task.getOrDefault("title", "")).contains(keyword)) {
                                matches++;
                            }
                        }
                    }
                    if (matches > 0) {
                        reminders.add(reminder("subscription", "info", "订阅提醒：" + keyword,
                                "有 " + matches + " 条未完成任务与「" + keyword + "」相关", "/tasks"));
                    }
                    break;
                }
                case "notice_keyword": {
                    int matches = 0;
                    try {
                        Integer count = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM aoa_notice_list n JOIN aoa_notice_user_relation u ON n.notice_id = u.relatin_notice_id "
                                        + "WHERE u.relatin_user_id = ? AND u.is_read = 0 AND n.title LIKE ?",
                                Integer.class, userId, "%" + keyword + "%");
                        matches = count == null ? 0 : count;
                    } catch (Exception ignored) {
                        // ignore query failures
                    }
                    if (matches > 0) {
                        reminders.add(reminder("subscription", "info", "订阅提醒：" + keyword,
                                "有 " + matches + " 条未读通知与「" + keyword + "」相关", "/notices"));
                    }
                    break;
                }
                default:
                    break;
            }
        }
        return reminders;
    }

    private Map<String, Object> reminder(String type, String level, String title, String description, String route) {
        return OaToolSupport.map("type", type, "level", level, "title", title, "description", description, "route", route);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : OaToolSupport.map();
    }

    private int toInt(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }
}
