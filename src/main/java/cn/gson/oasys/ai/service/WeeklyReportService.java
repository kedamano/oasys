package cn.gson.oasys.ai.service;

import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSON;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;
import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * Weekly review: aggregates the current user's real work data (tasks, approvals,
 * meetings, schedules) for a calendar week and turns it into a deliverable
 * Markdown weekly report, using the LLM when configured and a deterministic
 * template otherwise. Generated reports are stored per user and week.
 */
@Service
public class WeeklyReportService {

    private static final Logger logger = LoggerFactory.getLogger(WeeklyReportService.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String DEFAULT_PROMPT = "你是 OASYS 的周报助手。请根据系统汇总的真实工作数据，为员工撰写一份简洁、专业的中文周报（Markdown 格式）。"
            + "结构固定为三节：## 本周成果（3–5 条要点，引用具体任务与审批名称）、## 进行中与风险（列出未完成任务与逾期项，点明风险）、## 下周计划（2–3 条可执行建议）。"
            + "只使用给定数据，不要编造；语气积极务实；总字数 300–500 字；不要输出代码块或额外解释。";
    private static final Map<Long, String> TASK_STATUS = new LinkedHashMap<>();
    private static final Map<Long, String> PROCESS_STATUS = new LinkedHashMap<>();

    static {
        TASK_STATUS.put(3L, "新任务");
        TASK_STATUS.put(4L, "已接收");
        TASK_STATUS.put(5L, "进行中");
        TASK_STATUS.put(6L, "已提交");
        TASK_STATUS.put(7L, "已完成");
        PROCESS_STATUS.put(23L, "未处理");
        PROCESS_STATUS.put(24L, "处理中");
        PROCESS_STATUS.put(25L, "已批准");
        PROCESS_STATUS.put(26L, "未通过");
        PROCESS_STATUS.put(31L, "已撤回");
        PROCESS_STATUS.put(32L, "已关闭");
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private PromptService promptService;

    public Map<String, Object> preview(Long userId, String weekStart) {
        LocalDate monday;
        try {
            monday = mondayOf(weekStart);
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        }
        Map<String, Object> facts = collect(userId, monday);
        facts.put("report", findReport(userId, monday));
        return facts;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> generate(Long userId, String weekStart) {
        LocalDate monday;
        try {
            monday = mondayOf(weekStart);
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        }
        Map<String, Object> facts = collect(userId, monday);
        Map<String, Object> stats = (Map<String, Object>) facts.get("stats");
        String weekLabel = str(facts.get("weekLabel"));
        String text = null;
        String generatedBy = "rule";
        PromptService.Choice choice = null;
        if (llmClient != null && llmClient.isConfigured()) {
            try {
                String defaultPrompt = DEFAULT_PROMPT;
                choice = promptService == null ? null : promptService.choose("weekly", defaultPrompt);
                String systemPrompt = choice == null || choice.getContent().trim().isEmpty() ? defaultPrompt : choice.getContent();
                List<Map<String, Object>> messages = new ArrayList<>();
                messages.add(message("system", systemPrompt));
                messages.add(message("user", buildFactsText(facts)));
                LlmResponse response = llmClient.chat(messages, null, null);
                String content = response == null || response.getContent() == null ? "" : response.getContent().trim();
                content = content.replace("\\n", "\n");
                if (!content.isEmpty()) {
                    text = content;
                    generatedBy = "ai";
                }
            } catch (Exception e) {
                logger.warn("Weekly report LLM call failed, falling back to template: {}", e.getMessage());
            }
        }
        if (choice != null && promptService != null) {
            promptService.record("weekly", choice.getVersion(), userId, text != null);
        }
        if (text == null) {
            text = fallbackText(facts);
        }
        String summary = summary(stats);
        String title = "工作周报（" + weekLabel + "）";
        LocalDate sunday = monday.plusDays(6);
        java.sql.Date weekStartDate = java.sql.Date.valueOf(monday);
        java.sql.Date weekEndDate = java.sql.Date.valueOf(sunday);
        try {
            jdbc.update("DELETE FROM ai_weekly_report WHERE user_id = ? AND week_start = ?", userId, weekStartDate);
            jdbc.update(
                    "INSERT INTO ai_weekly_report (user_id, week_start, week_end, title, summary, content, stats_json, generated_by, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW())",
                    userId, weekStartDate, weekEndDate, title, summary, text, JSON.toJSONString(stats), generatedBy);
        } catch (Exception e) {
            logger.warn("Failed to persist weekly report: {}", e.getMessage());
            return error("保存周报失败：" + e.getMessage());
        }
        Long reportId = null;
        try {
            List<Map<String, Object>> idRows = jdbc.queryForList(
                    "SELECT id FROM ai_weekly_report WHERE user_id = ? AND week_start = ? ORDER BY id DESC LIMIT 1", userId,
                    weekStartDate);
            if (!idRows.isEmpty()) {
                reportId = toLong(idRows.get(0).get("id"));
            }
        } catch (Exception e) {
            logger.warn("Failed to read saved weekly report id: {}", e.getMessage());
        }
        String createdAt = LocalDateTime.now(OaToolSupport.ZONE).format(DATETIME);
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("id", reportId);
        report.put("weekStart", str(facts.get("weekStart")));
        report.put("weekEnd", str(facts.get("weekEnd")));
        report.put("weekLabel", weekLabel);
        report.put("title", title);
        report.put("summary", summary);
        report.put("content", text);
        report.put("stats", stats);
        report.put("generatedBy", generatedBy);
        report.put("createdAt", createdAt);
        facts.put("report", report);
        facts.put("message", "周报已生成");
        return facts;
    }

    public Map<String, Object> list(Long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(52, limit));
        List<Map<String, Object>> items = new ArrayList<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id, week_start, week_end, title, summary, generated_by, created_at FROM ai_weekly_report "
                            + "WHERE user_id = ? ORDER BY week_start DESC, id DESC LIMIT ?",
                    userId, safeLimit);
            for (Map<String, Object> row : rows) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", toLong(row.get("id")));
                item.put("weekStart", fmtDate(row.get("week_start")));
                item.put("weekEnd", fmtDate(row.get("week_end")));
                item.put("title", str(row.get("title")));
                item.put("summary", str(row.get("summary")));
                item.put("generatedBy", str(row.get("generated_by")));
                item.put("createdAt", fmtDateTime(row.get("created_at")));
                items.add(item);
            }
        } catch (Exception e) {
            logger.warn("Failed to load weekly reports: {}", e.getMessage());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("items", items);
        result.put("total", items.size());
        return result;
    }

    public Map<String, Object> detail(Long userId, Long id) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id, week_start, week_end, title, summary, content, stats_json, generated_by, created_at "
                            + "FROM ai_weekly_report WHERE id = ? AND user_id = ?",
                    id, userId);
            if (rows.isEmpty()) {
                return error("周报不存在或无权查看");
            }
            return toReport(rows.get(0));
        } catch (Exception e) {
            logger.warn("Failed to load weekly report {}: {}", id, e.getMessage());
            return error("加载周报失败");
        }
    }

    public Map<String, Object> delete(Long userId, Long id) {
        try {
            int updated = jdbc.update("DELETE FROM ai_weekly_report WHERE id = ? AND user_id = ?", id, userId);
            if (updated == 0) {
                return error("周报不存在或无权删除");
            }
            return OaToolSupport.map("success", true, "message", "周报已删除");
        } catch (Exception e) {
            logger.warn("Failed to delete weekly report {}: {}", id, e.getMessage());
            return error("删除周报失败");
        }
    }

    // ---------- aggregation ----------

    @SuppressWarnings("unchecked")
    private Map<String, Object> collect(Long userId, LocalDate monday) {
        LocalDate sunday = monday.plusDays(6);
        LocalDateTime now = LocalDateTime.now(OaToolSupport.ZONE);
        Timestamp start = Timestamp.valueOf(monday.atStartOfDay());
        Timestamp end = Timestamp.valueOf(monday.plusDays(7).atStartOfDay());
        boolean current = monday.equals(mondayOf(null));

        List<Map<String, Object>> completed = new ArrayList<>();
        for (Map<String, Object> row : safeQuery(
                "SELECT t.task_id, t.title, t.modify_time, t.end_time, u.real_name AS publisher "
                        + "FROM aoa_task_list t JOIN aoa_task_user tu ON tu.task_id = t.task_id AND tu.task_recive_user_id = ? "
                        + "LEFT JOIN aoa_user u ON u.user_id = t.task_push_user_id "
                        + "WHERE t.status_id = 7 AND t.modify_time >= ? AND t.modify_time < ? "
                        + "ORDER BY t.modify_time DESC LIMIT 50",
                userId, start, end)) {
            completed.add(OaToolSupport.map(
                    "taskId", toLong(row.get("task_id")),
                    "title", str(row.get("title")),
                    "completedAt", fmtDateTime(row.get("modify_time")),
                    "deadline", fmtDateTime(row.get("end_time")),
                    "publisher", str(row.get("publisher"))));
        }

        List<Map<String, Object>> pending = new ArrayList<>();
        int overdueCount = 0;
        for (Map<String, Object> row : safeQuery(
                "SELECT t.task_id, t.title, t.status_id, t.end_time FROM aoa_task_list t "
                        + "JOIN aoa_task_user tu ON tu.task_id = t.task_id AND tu.task_recive_user_id = ? "
                        + "WHERE t.status_id IN (3, 4, 5, 6) ORDER BY t.end_time ASC LIMIT 50",
                userId)) {
            Long statusId = toLong(row.get("status_id"));
            LocalDateTime deadline = toDateTime(row.get("end_time"));
            boolean overdue = deadline != null && deadline.isBefore(now);
            if (overdue) {
                overdueCount++;
            }
            pending.add(OaToolSupport.map(
                    "taskId", toLong(row.get("task_id")),
                    "title", str(row.get("title")),
                    "status", TASK_STATUS.getOrDefault(statusId, ""),
                    "statusId", statusId,
                    "deadline", fmtDateTime(row.get("end_time")),
                    "overdue", overdue));
        }

        int publishedCount = safeCount(
                "SELECT COUNT(*) FROM aoa_task_list WHERE task_push_user_id = ? AND publish_time >= ? AND publish_time < ?",
                userId, start, end);

        List<Map<String, Object>> approvals = new ArrayList<>();
        int approvedCount = 0;
        int rejectedCount = 0;
        for (Map<String, Object> row : safeQuery(
                "SELECT r.reviewed_id, r.advice, r.status_id AS review_status, r.reviewed_time, p.process_id, "
                        + "p.process_name, p.type_name, u.real_name AS applicant "
                        + "FROM aoa_reviewed r JOIN aoa_process_list p ON p.process_id = r.pro_id "
                        + "LEFT JOIN aoa_user u ON u.user_id = p.process_user_id "
                        + "WHERE r.user_id = ? AND r.status_id IN (25, 26) AND COALESCE(r.del, 0) = 0 "
                        + "AND r.reviewed_time >= ? AND r.reviewed_time < ? ORDER BY r.reviewed_time DESC LIMIT 50",
                userId, start, end)) {
            Long reviewStatus = toLong(row.get("review_status"));
            if (reviewStatus != null && reviewStatus == 25L) {
                approvedCount++;
            } else if (reviewStatus != null && reviewStatus == 26L) {
                rejectedCount++;
            }
            approvals.add(OaToolSupport.map(
                    "processId", toLong(row.get("process_id")),
                    "title", str(row.get("process_name")),
                    "type", str(row.get("type_name")),
                    "applicant", str(row.get("applicant")),
                    "result", MessageCenterService.reviewStatusLabel(reviewStatus),
                    "advice", str(row.get("advice")),
                    "time", fmtDateTime(row.get("reviewed_time"))));
        }

        List<Map<String, Object>> submitted = new ArrayList<>();
        for (Map<String, Object> row : safeQuery(
                "SELECT p.process_id, p.process_name, p.type_name, p.status_id, p.apply_time FROM aoa_process_list p "
                        + "WHERE p.process_user_id = ? AND p.apply_time >= ? AND p.apply_time < ? "
                        + "ORDER BY p.apply_time DESC LIMIT 50",
                userId, start, end)) {
            submitted.add(OaToolSupport.map(
                    "processId", toLong(row.get("process_id")),
                    "title", str(row.get("process_name")),
                    "type", str(row.get("type_name")),
                    "status", PROCESS_STATUS.getOrDefault(toLong(row.get("status_id")), ""),
                    "time", fmtDateTime(row.get("apply_time"))));
        }

        String realName = safeName(userId);
        List<Map<String, Object>> meetings = new ArrayList<>();
        for (Map<String, Object> row : safeQuery(
                "SELECT m.id, m.title, m.start_time, m.end_time, r.name AS room_name, u.real_name AS organizer_name "
                        + "FROM ai_meeting m LEFT JOIN ai_meeting_room r ON r.id = m.room_id "
                        + "LEFT JOIN aoa_user u ON u.user_id = m.organizer_id "
                        + "WHERE m.status = 'scheduled' AND m.start_time >= ? AND m.start_time < ? "
                        + "AND (m.organizer_id = ? OR m.attendees LIKE ?) ORDER BY m.start_time ASC LIMIT 50",
                start, end, userId, "%" + (realName.isEmpty() ? "\u0000" : realName) + "%")) {
            meetings.add(OaToolSupport.map(
                    "id", toLong(row.get("id")),
                    "title", str(row.get("title")),
                    "startTime", fmtDateTime(row.get("start_time")),
                    "endTime", fmtDateTime(row.get("end_time")),
                    "room", str(row.get("room_name")),
                    "organizer", str(row.get("organizer_name"))));
        }

        List<Map<String, Object>> schedules = new ArrayList<>();
        for (Map<String, Object> row : safeQuery(
                "SELECT DISTINCT s.rc_id, s.title, s.start_time, s.end_time, s.filedescribe "
                        + "FROM aoa_schedule_list s LEFT JOIN aoa_schedule_user su ON su.rcid = s.rc_id "
                        + "WHERE (s.user_id = ? OR su.user_id = ?) AND s.start_time >= ? AND s.start_time < ? "
                        + "ORDER BY s.start_time ASC LIMIT 50",
                userId, userId, start, end)) {
            schedules.add(OaToolSupport.map(
                    "id", toLong(row.get("rc_id")),
                    "title", str(row.get("title")),
                    "startTime", fmtDateTime(row.get("start_time")),
                    "endTime", fmtDateTime(row.get("end_time")),
                    "description", str(row.get("filedescribe"))));
        }

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("completedTasks", completed.size());
        stats.put("pendingTasks", pending.size());
        stats.put("overdueTasks", overdueCount);
        stats.put("publishedTasks", publishedCount);
        stats.put("approvalsHandled", approvals.size());
        stats.put("approvalsApproved", approvedCount);
        stats.put("approvalsRejected", rejectedCount);
        stats.put("processesSubmitted", submitted.size());
        stats.put("meetings", meetings.size());
        stats.put("schedules", schedules.size());

        Map<String, Object> sections = new LinkedHashMap<>();
        sections.put("completed", completed);
        sections.put("pending", pending);
        sections.put("approvals", approvals);
        sections.put("submitted", submitted);
        sections.put("meetings", meetings);
        sections.put("schedules", schedules);

        String weekLabel = monday.format(DATE) + " ~ " + sunday.format(DATE);
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("success", true);
        facts.put("weekStart", monday.format(DATE));
        facts.put("weekEnd", sunday.format(DATE));
        facts.put("weekLabel", weekLabel);
        facts.put("current", current);
        facts.put("stats", stats);
        facts.put("sections", sections);
        return facts;
    }

    // ---------- narrative ----------

    @SuppressWarnings("unchecked")
    private String summary(Map<String, Object> stats) {
        int completed = toInt(stats.get("completedTasks"));
        int approvals = toInt(stats.get("approvalsHandled"));
        int submitted = toInt(stats.get("processesSubmitted"));
        int meetings = toInt(stats.get("meetings"));
        int schedules = toInt(stats.get("schedules"));
        int overdue = toInt(stats.get("overdueTasks"));
        StringBuilder sb = new StringBuilder("本周完成 " + completed + " 项任务");
        sb.append("、处理 " + approvals + " 项审批");
        if (submitted > 0) {
            sb.append("、发起 " + submitted + " 项申请");
        }
        if (meetings > 0) {
            sb.append("、参与 " + meetings + " 场会议");
        }
        if (schedules > 0) {
            sb.append("、安排 " + schedules + " 项日程");
        }
        if (overdue > 0) {
            sb.append("；仍有 " + overdue + " 项任务逾期需关注");
        }
        sb.append("。");
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private String buildFactsText(Map<String, Object> facts) {
        Map<String, Object> stats = (Map<String, Object>) facts.get("stats");
        Map<String, Object> sections = (Map<String, Object>) facts.get("sections");
        StringBuilder sb = new StringBuilder();
        sb.append("周期：").append(facts.get("weekLabel")).append("\n");
        sb.append("统计数据：完成任务 ").append(stats.get("completedTasks")).append(" 项；待办任务 ")
                .append(stats.get("pendingTasks")).append(" 项（其中逾期 ").append(stats.get("overdueTasks"))
                .append(" 项）；我发布的任务 ").append(stats.get("publishedTasks")).append(" 项；处理审批 ")
                .append(stats.get("approvalsHandled")).append(" 项（批准 ").append(stats.get("approvalsApproved"))
                .append("、驳回 ").append(stats.get("approvalsRejected")).append("）；发起申请 ")
                .append(stats.get("processesSubmitted")).append(" 项；会议 ").append(stats.get("meetings"))
                .append(" 场；日程 ").append(stats.get("schedules")).append(" 项。\n");
        appendLines(sb, "已完成任务", (List<Map<String, Object>>) sections.get("completed"), 10, row -> {
            String publisher = str(row.get("publisher"));
            return str(row.get("title")) + "（完成于 " + str(row.get("completedAt"))
                    + (publisher.isEmpty() ? "" : "，发布人 " + publisher) + "）";
        });
        appendLines(sb, "待办任务", (List<Map<String, Object>>) sections.get("pending"), 10, row -> {
            String deadline = str(row.get("deadline"));
            return str(row.get("title")) + "（" + str(row.get("status")) + (deadline.isEmpty() ? "" : "，截止 " + deadline)
                    + (Boolean.TRUE.equals(row.get("overdue")) ? "，已逾期" : "") + "）";
        });
        appendLines(sb, "已处理审批", (List<Map<String, Object>>) sections.get("approvals"), 10, row -> {
            String advice = str(row.get("advice"));
            return str(row.get("title")) + "（" + str(row.get("type")) + "，申请人 " + str(row.get("applicant")) + "，"
                    + str(row.get("result")) + (advice.isEmpty() ? "" : "，意见：" + advice) + "）";
        });
        appendLines(sb, "我发起的申请", (List<Map<String, Object>>) sections.get("submitted"), 10,
                row -> str(row.get("title")) + "（" + str(row.get("type")) + "，" + str(row.get("status")) + "）");
        appendLines(sb, "会议", (List<Map<String, Object>>) sections.get("meetings"), 10,
                row -> str(row.get("title")) + "（" + str(row.get("startTime")) + "）");
        appendLines(sb, "日程", (List<Map<String, Object>>) sections.get("schedules"), 10,
                row -> str(row.get("title")) + "（" + str(row.get("startTime")) + "）");
        sb.append("请基于以上数据生成本周周报。");
        return sb.toString();
    }

    private void appendLines(StringBuilder sb, String label, List<Map<String, Object>> rows, int max,
            java.util.function.Function<Map<String, Object>, String> formatter) {
        if (rows == null || rows.isEmpty()) {
            sb.append(label).append("：无\n");
            return;
        }
        sb.append(label).append("：\n");
        int count = Math.min(max, rows.size());
        for (int i = 0; i < count; i++) {
            sb.append("- ").append(formatter.apply(rows.get(i))).append("\n");
        }
        if (rows.size() > count) {
            sb.append("- 等共 ").append(rows.size()).append(" 项\n");
        }
    }

    @SuppressWarnings("unchecked")
    private String fallbackText(Map<String, Object> facts) {
        Map<String, Object> stats = (Map<String, Object>) facts.get("stats");
        Map<String, Object> sections = (Map<String, Object>) facts.get("sections");
        List<Map<String, Object>> completed = (List<Map<String, Object>>) sections.get("completed");
        List<Map<String, Object>> pending = (List<Map<String, Object>>) sections.get("pending");
        List<Map<String, Object>> approvals = (List<Map<String, Object>>) sections.get("approvals");
        List<Map<String, Object>> submitted = (List<Map<String, Object>>) sections.get("submitted");
        List<Map<String, Object>> meetings = (List<Map<String, Object>>) sections.get("meetings");
        List<Map<String, Object>> schedules = (List<Map<String, Object>>) sections.get("schedules");
        StringBuilder sb = new StringBuilder();
        sb.append("## 本周成果\n\n");
        if (completed.isEmpty() && approvals.isEmpty() && submitted.isEmpty()) {
            sb.append("- 本周暂无已记录的任务完成与审批处理，可从待办任务中挑选重点推进。\n");
        }
        if (!completed.isEmpty()) {
            sb.append("- 完成任务 ").append(completed.size()).append(" 项：").append(joinTitles(completed, 5)).append("\n");
        }
        if (!approvals.isEmpty()) {
            sb.append("- 处理审批 ").append(approvals.size()).append(" 项（批准 ").append(stats.get("approvalsApproved"))
                    .append("、驳回 ").append(stats.get("approvalsRejected")).append("）：")
                    .append(joinTitles(approvals, 4)).append("\n");
        }
        if (!submitted.isEmpty()) {
            sb.append("- 发起申请 ").append(submitted.size()).append(" 项：").append(joinTitles(submitted, 4)).append("\n");
        }
        if (!meetings.isEmpty()) {
            sb.append("- 参与会议 ").append(meetings.size()).append(" 场：").append(joinTitles(meetings, 4)).append("\n");
        }
        if (!schedules.isEmpty()) {
            sb.append("- 安排日程 ").append(schedules.size()).append(" 项：").append(joinTitles(schedules, 4)).append("\n");
        }
        sb.append("\n## 进行中与风险\n\n");
        int overdue = toInt(stats.get("overdueTasks"));
        if (pending.isEmpty()) {
            sb.append("- 当前没有未完成任务，节奏良好。\n");
        } else {
            sb.append("- 当前待办任务 ").append(pending.size()).append(" 项");
            if (overdue > 0) {
                sb.append("，其中 ").append(overdue).append(" 项已逾期，需要优先处理");
            }
            sb.append("。\n");
            int shown = 0;
            for (Map<String, Object> task : pending) {
                if (shown >= 5) {
                    break;
                }
                if (Boolean.TRUE.equals(task.get("overdue")) || shown < 3) {
                    String deadline = str(task.get("deadline"));
                    sb.append("- 「").append(str(task.get("title"))).append("」").append(str(task.get("status")))
                            .append(deadline.isEmpty() ? "" : "，截止 " + deadline)
                            .append(Boolean.TRUE.equals(task.get("overdue")) ? "（已逾期）" : "").append("\n");
                    shown++;
                }
            }
        }
        sb.append("\n## 下周计划\n\n");
        if (overdue > 0) {
            sb.append("- 优先推进 ").append(overdue).append(" 项逾期任务，及时与发布人对齐进度与风险。\n");
        }
        if (!pending.isEmpty()) {
            sb.append("- 推进剩余 ").append(pending.size()).append(" 项待办任务，完成后及时更新任务状态。\n");
        }
        int openProcesses = 0;
        for (Map<String, Object> process : submitted) {
            String status = str(process.get("status"));
            if ("未处理".equals(status) || "处理中".equals(status)) {
                openProcesses++;
            }
        }
        if (openProcesses > 0) {
            sb.append("- 跟进 ").append(openProcesses).append(" 项仍在流转中的申请，必要时补充材料或提醒审批人。\n");
        }
        sb.append("- 保持每日收尾检查待办、审批与日程，提前识别风险。\n");
        return sb.toString();
    }

    private String joinTitles(List<Map<String, Object>> rows, int max) {
        StringBuilder sb = new StringBuilder();
        int count = Math.min(max, rows.size());
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                sb.append("、");
            }
            sb.append("「").append(str(rows.get(i).get("title"))).append("」");
        }
        if (rows.size() > count) {
            sb.append(" 等 ").append(rows.size()).append(" 项");
        }
        return sb.toString();
    }

    // ---------- persistence helpers ----------

    private Map<String, Object> findReport(Long userId, LocalDate monday) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id, week_start, week_end, title, summary, content, stats_json, generated_by, created_at "
                            + "FROM ai_weekly_report WHERE user_id = ? AND week_start = ? ORDER BY id DESC LIMIT 1",
                    userId, java.sql.Date.valueOf(monday));
            if (rows.isEmpty()) {
                return null;
            }
            return toReport(rows.get(0));
        } catch (Exception e) {
            logger.warn("Failed to load saved weekly report: {}", e.getMessage());
            return null;
        }
    }

    private Map<String, Object> toReport(Map<String, Object> row) {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("success", true);
        report.put("id", toLong(row.get("id")));
        report.put("weekStart", fmtDate(row.get("week_start")));
        report.put("weekEnd", fmtDate(row.get("week_end")));
        report.put("title", str(row.get("title")));
        report.put("summary", str(row.get("summary")));
        report.put("content", str(row.get("content")));
        report.put("generatedBy", str(row.get("generated_by")));
        report.put("createdAt", fmtDateTime(row.get("created_at")));
        Object stats = parseStats(row.get("stats_json"));
        if (stats != null) {
            report.put("stats", stats);
        }
        return report;
    }

    private Object parseStats(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Map) {
            return raw;
        }
        try {
            return JSON.parseObject(String.valueOf(raw));
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- shared helpers ----------

    private LocalDate mondayOf(String weekStart) {
        LocalDate base;
        if (weekStart == null || weekStart.trim().isEmpty()) {
            base = LocalDate.now(OaToolSupport.ZONE);
        } else {
            try {
                base = LocalDate.parse(weekStart.trim(), DATE);
            } catch (Exception e) {
                throw new IllegalArgumentException("周起始日期格式应为 yyyy-MM-dd");
            }
        }
        return base.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private List<Map<String, Object>> safeQuery(String sql, Object... args) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
            return rows == null ? new ArrayList<>() : rows;
        } catch (Exception e) {
            logger.warn("Weekly report query failed: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    private int safeCount(String sql, Object... args) {
        try {
            Integer value = jdbc.queryForObject(sql, Integer.class, args);
            return value == null ? 0 : value;
        } catch (Exception e) {
            logger.warn("Weekly report count query failed: {}", e.getMessage());
            return 0;
        }
    }

    private String safeName(Long userId) {
        List<Map<String, Object>> rows = safeQuery("SELECT real_name FROM aoa_user WHERE user_id = ?", userId);
        if (rows.isEmpty()) {
            return "";
        }
        return str(rows.get(0).get("real_name"));
    }

    private Map<String, Object> error(String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", false);
        result.put("message", message);
        return result;
    }

    private Map<String, Object> message(String role, String content) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", role);
        message.put("content", content);
        return message;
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

    private int toInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private String fmtDate(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof java.sql.Date) {
            return ((java.sql.Date) value).toLocalDate().format(DATE);
        }
        if (value instanceof LocalDate) {
            return ((LocalDate) value).format(DATE);
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime().format(DATE);
        }
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).format(DATE);
        }
        if (value instanceof java.util.Date) {
            return Instant.ofEpochMilli(((java.util.Date) value).getTime()).atZone(OaToolSupport.ZONE).toLocalDate()
                    .format(DATE);
        }
        String s = String.valueOf(value).trim();
        return s.length() > 10 ? s.substring(0, 10) : s;
    }

    private String fmtDateTime(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime().format(DATETIME);
        }
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).format(DATETIME);
        }
        if (value instanceof java.sql.Date) {
            return ((java.sql.Date) value).toLocalDate().atStartOfDay().format(DATETIME);
        }
        if (value instanceof java.util.Date) {
            return Instant.ofEpochMilli(((java.util.Date) value).getTime()).atZone(OaToolSupport.ZONE).toLocalDateTime()
                    .format(DATETIME);
        }
        String s = String.valueOf(value).trim();
        return s.length() > 16 ? s.substring(0, 16) : s;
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
        String s = String.valueOf(value).trim();
        try {
            if (s.length() >= 16) {
                return LocalDateTime.parse(s.substring(0, 16), DATETIME);
            }
            if (s.length() >= 10) {
                return LocalDate.parse(s.substring(0, 10), DATE).atTime(23, 59);
            }
        } catch (Exception ignored) {
            // fall through
        }
        return null;
    }
}
