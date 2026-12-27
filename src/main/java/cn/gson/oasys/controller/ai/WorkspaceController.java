package cn.gson.oasys.controller.ai;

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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.agent.AiAgentService;
import cn.gson.oasys.ai.dao.AiLlmUsageRepository;
import cn.gson.oasys.ai.dao.AiSubscriptionRepository;
import cn.gson.oasys.ai.dao.AiToolAuditRepository;
import cn.gson.oasys.ai.entity.AiLlmUsage;
import cn.gson.oasys.ai.entity.AiSubscription;
import cn.gson.oasys.ai.entity.AiToolAudit;
import cn.gson.oasys.ai.llm.LlmGateway;
import cn.gson.oasys.ai.service.ApprovalCopilotService;
import cn.gson.oasys.ai.service.BriefingService;
import cn.gson.oasys.ai.service.InsightsService;
import cn.gson.oasys.ai.service.KnowledgeService;
import cn.gson.oasys.ai.service.PushService;
import cn.gson.oasys.ai.service.ReminderService;
import cn.gson.oasys.ai.service.SmartFormService;
import cn.gson.oasys.ai.tool.AiToolRegistry;
import cn.gson.oasys.ai.tool.OaToolSupport;
import cn.gson.oasys.ai.tool.ToolContext;
import cn.gson.oasys.ai.tool.ToolResult;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.User;

/**
 * JSON API backing the AI-native workspace SPA. Reuses the same domain tools
 * as the agent so UI and AI always see consistent data and rules.
 */
@RestController
@RequestMapping("/api/workspace")
public class WorkspaceController {

    private final AiToolRegistry toolRegistry;
    private final UserDao userDao;
    private final BriefingService briefingService;
    private final ReminderService reminderService;
    private final ApprovalCopilotService copilotService;
    private final KnowledgeService knowledgeService;
    private final AiToolAuditRepository auditRepository;
    private final AiAgentService agentService;
    private final OaToolSupport support;
    private final InsightsService insightsService;
    private final SmartFormService smartFormService;
    private final AiLlmUsageRepository llmUsageRepository;
    private final AiSubscriptionRepository subscriptionRepository;
    private final LlmGateway llmGateway;

    @Autowired
    private PushService pushService;

    @Autowired
    private JdbcTemplate jdbc;

    public WorkspaceController(AiToolRegistry toolRegistry, UserDao userDao, BriefingService briefingService,
            ReminderService reminderService, ApprovalCopilotService copilotService, KnowledgeService knowledgeService,
            AiToolAuditRepository auditRepository, AiAgentService agentService, OaToolSupport support,
            InsightsService insightsService, SmartFormService smartFormService, AiLlmUsageRepository llmUsageRepository,
            AiSubscriptionRepository subscriptionRepository, LlmGateway llmGateway) {
        this.toolRegistry = toolRegistry;
        this.userDao = userDao;
        this.briefingService = briefingService;
        this.reminderService = reminderService;
        this.copilotService = copilotService;
        this.knowledgeService = knowledgeService;
        this.auditRepository = auditRepository;
        this.agentService = agentService;
        this.support = support;
        this.insightsService = insightsService;
        this.smartFormService = smartFormService;
        this.llmUsageRepository = llmUsageRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.llmGateway = llmGateway;
    }

    @GetMapping("/me")
    public Map<String, Object> me(@SessionAttribute("userId") Long userId) {
        User user = support.user(userId);
        Map<String, Object> data = briefingService.collect(userId);
        Map<String, Object> tasks = castMap(data.get("tasks"));
        Map<String, Object> approvals = castMap(data.get("pendingApprovals"));
        Map<String, Object> notices = castMap(data.get("notices"));
        List<?> schedules = (List<?>) data.get("schedules");

        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("id", user.getUserId());
        profile.put("name", user.getRealName());
        profile.put("username", user.getUserName());
        profile.put("dept", user.getDept() == null ? "" : user.getDept().getDeptName());
        profile.put("position", user.getPosition() == null ? "" : user.getPosition().getName());
        profile.put("role", user.getRole() == null ? "" : user.getRole().getRoleName());
        profile.put("leader", user.getFatherId() == null ? "" : support.userName(user.getFatherId()));
        profile.put("email", user.getEamil());
        profile.put("phone", user.getUserTel());
        profile.put("holidayBalance", user.getHoliday());

        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("pendingTasks", tasks.get("openCount"));
        counts.put("overdueTasks", tasks.get("overdueCount"));
        counts.put("pendingApprovals", approvals.get("count"));
        counts.put("unreadNotices", notices.get("unread"));
        counts.put("unreadMessages", notices.get("unread"));
        int pendingTaskCount = tasks.get("openCount") instanceof Number ? ((Number) tasks.get("openCount")).intValue() : 0;
        int pendingApprovalCount = approvals.get("count") instanceof Number ? ((Number) approvals.get("count")).intValue() : 0;
        counts.put("pendingTodo", pendingTaskCount + pendingApprovalCount);
        counts.put("todaySchedules", schedules == null ? 0 : schedules.size());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("user", profile);
        result.put("counts", counts);
        result.put("aiConfigured", agentService.isConfigured());
        return result;
    }

    @GetMapping("/overview")
    public Map<String, Object> overview(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("data", briefingService.collect(userId));
        result.put("reminders", reminderService.collect(userId));
        return result;
    }

    @GetMapping("/reminders")
    public Map<String, Object> reminders(@SessionAttribute("userId") Long userId) {
        List<Map<String, Object>> reminders = reminderService.collect(userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("count", reminders.size());
        result.put("reminders", reminders);
        return result;
    }

    @GetMapping("/tasks")
    public Map<String, Object> tasks(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false, defaultValue = "20") Integer limit) {
        Map<String, Object> args = new LinkedHashMap<>();
        if (status != null) {
            args.put("status", status);
        }
        args.put("limit", limit);
        return toolResponse(invoke("get_my_tasks", userId, args));
    }

    @PostMapping("/tasks")
    public Map<String, Object> createTask(@SessionAttribute("userId") Long userId,
            @RequestBody Map<String, Object> body) {
        return toolResponse(invoke("create_task", userId, body));
    }

    @GetMapping("/approvals")
    public Map<String, Object> approvals(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false, defaultValue = "pending") String scope,
            @RequestParam(required = false) String status) {
        if ("mine".equals(scope)) {
            Map<String, Object> args = new LinkedHashMap<>();
            if (status != null) {
                args.put("status", status);
            }
            args.put("limit", 30);
            return toolResponse(invoke("get_my_processes", userId, args));
        }
        return toolResponse(invoke("get_pending_approvals", userId, new LinkedHashMap<>()));
    }

    @GetMapping("/approvals/{processId}/copilot")
    public Map<String, Object> approvalCopilot(@SessionAttribute("userId") Long userId,
            @PathVariable("processId") Long processId) {
        Map<String, Object> result = copilotService.analyze(userId, processId);
        if (Boolean.TRUE.equals(result.get("success")) && result.get("analysis") instanceof Map) {
            Map<String, Object> analysis = castMap(result.get("analysis"));
            try {
                jdbc.update("INSERT INTO ai_copilot_log (process_id, user_id, risk_level, recommendation, created_at) "
                        + "VALUES (?, ?, ?, ?, NOW())",
                        processId, userId, analysis.get("riskLevel"), analysis.get("recommendation"));
            } catch (Exception ignored) {
                // metrics logging must never break the copilot response
            }
        }
        return result;
    }

    @PostMapping("/approvals/{processId}/decision")
    public Map<String, Object> decide(@SessionAttribute("userId") Long userId,
            @PathVariable("processId") Long processId, @RequestBody Map<String, Object> body) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("process_id", processId);
        args.put("decision", body.get("decision"));
        if (body.get("advice") != null) {
            args.put("advice", body.get("advice"));
        }
        Map<String, Object> result = toolResponse(invoke("approve_process", userId, args));
        if (Boolean.TRUE.equals(result.get("success"))) {
            markCopilotDecision(processId, userId, String.valueOf(body.get("decision")));
        }
        return result;
    }

    @PostMapping("/approvals/batch-decision")
    public Map<String, Object> batchDecision(@SessionAttribute("userId") Long userId,
            @RequestBody Map<String, Object> body) {
        String decision = body == null || body.get("decision") == null ? "" : String.valueOf(body.get("decision"));
        String advice = body == null || body.get("advice") == null ? decision : String.valueOf(body.get("advice"));
        List<Long> processIds = new ArrayList<>();
        if (body != null && body.get("processIds") instanceof List) {
            for (Object id : (List<?>) body.get("processIds")) {
                if (id instanceof Number) {
                    processIds.add(((Number) id).longValue());
                } else if (id != null) {
                    try {
                        processIds.add(Long.parseLong(String.valueOf(id)));
                    } catch (NumberFormatException ignored) {
                        // skip invalid ids
                    }
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        if (!"批准".equals(decision) && !"驳回".equals(decision)) {
            result.put("success", false);
            result.put("message", "decision 只能是 批准 或 驳回");
            return result;
        }
        if (processIds.isEmpty()) {
            result.put("success", false);
            result.put("message", "请选择要处理的申请");
            return result;
        }
        List<Map<String, Object>> results = new ArrayList<>();
        int successCount = 0;
        for (Long processId : processIds) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("process_id", processId);
            args.put("decision", decision);
            args.put("advice", advice);
            ToolResult tr = invoke("approve_process", userId, args);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("processId", processId);
            item.put("success", tr.isSuccess());
            item.put("summary", tr.getSummary());
            item.put("error", tr.getError());
            results.add(item);
            if (tr.isSuccess()) {
                successCount++;
                markCopilotDecision(processId, userId, decision);
            }
        }
        result.put("success", true);
        result.put("total", processIds.size());
        result.put("successCount", successCount);
        result.put("failedCount", processIds.size() - successCount);
        result.put("results", results);
        result.put("message", "已处理 " + successCount + "/" + processIds.size() + " 条申请");
        return result;
    }

    @GetMapping("/ai-metrics")
    public Map<String, Object> aiMetrics(@SessionAttribute("userId") Long userId) {
        boolean manager = isManager(userId);
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            String auditWhere = manager ? "" : " WHERE user_id = " + userId;
            Map<String, Object> auditRow = jdbc.queryForMap(
                    "SELECT COUNT(*) AS total, COALESCE(SUM(success), 0) AS success FROM ai_tool_audit" + auditWhere);
            long toolTotal = num(auditRow.get("total"));
            long toolSuccess = num(auditRow.get("success"));
            List<Map<String, Object>> topTools = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT tool_name, COUNT(*) AS calls, COALESCE(SUM(success), 0) AS success FROM ai_tool_audit"
                            + auditWhere + " GROUP BY tool_name ORDER BY calls DESC LIMIT 8")) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", row.get("tool_name"));
                item.put("calls", num(row.get("calls")));
                item.put("success", num(row.get("success")));
                topTools.add(item);
            }

            String copilotWhere = manager ? "" : " WHERE user_id = " + userId;
            Map<String, Object> copilotRow = jdbc.queryForMap(
                    "SELECT COUNT(*) AS total, COALESCE(SUM(decided), 0) AS decided, COALESCE(SUM(adopted), 0) AS adopted "
                            + "FROM ai_copilot_log" + copilotWhere);
            long copilotTotal = num(copilotRow.get("total"));
            long copilotDecided = num(copilotRow.get("decided"));
            long copilotAdopted = num(copilotRow.get("adopted"));

            long taskTotal;
            long taskCompleted;
            if (manager) {
                taskTotal = count("SELECT COUNT(*) FROM aoa_task_list");
                taskCompleted = count("SELECT COUNT(*) FROM aoa_task_list WHERE status_id = 7");
            } else {
                taskTotal = count("SELECT COUNT(DISTINCT t.task_id) FROM aoa_task_list t "
                        + "LEFT JOIN aoa_task_user tu ON tu.task_id = t.task_id "
                        + "WHERE t.task_push_user_id = ? OR tu.task_recive_user_id = ?", userId, userId);
                taskCompleted = count("SELECT COUNT(DISTINCT t.task_id) FROM aoa_task_list t "
                        + "LEFT JOIN aoa_task_user tu ON tu.task_id = t.task_id "
                        + "WHERE t.status_id = 7 AND (t.task_push_user_id = ? OR tu.task_recive_user_id = ?)", userId, userId);
            }

            String feedbackWhere = manager ? "" : " WHERE user_id = " + userId;
            Map<String, Object> feedbackRow = jdbc.queryForMap(
                    "SELECT COALESCE(SUM(CASE WHEN rating = 1 THEN 1 ELSE 0 END), 0) AS up, "
                            + "COALESCE(SUM(CASE WHEN rating = -1 THEN 1 ELSE 0 END), 0) AS down FROM ai_message_feedback"
                            + feedbackWhere);
            long feedbackUp = num(feedbackRow.get("up"));
            long feedbackDown = num(feedbackRow.get("down"));

            long conversations;
            long messages;
            if (manager) {
                conversations = count("SELECT COUNT(*) FROM ai_conversation");
                messages = count("SELECT COUNT(*) FROM ai_message");
            } else {
                conversations = count("SELECT COUNT(*) FROM ai_conversation WHERE user_id = ?", userId);
                messages = count("SELECT COUNT(*) FROM ai_message m JOIN ai_conversation c ON c.id = m.conversation_id WHERE c.user_id = ?", userId);
            }

            result.put("success", true);
            result.put("scope", manager ? "all" : "mine");
            result.put("toolCalls", toolTotal);
            result.put("toolSuccess", toolSuccess);
            result.put("toolSuccessRate", rate(toolSuccess, toolTotal));
            result.put("topTools", topTools);
            result.put("copilotTotal", copilotTotal);
            result.put("copilotDecided", copilotDecided);
            result.put("copilotAdopted", copilotAdopted);
            result.put("copilotAdoptionRate", rate(copilotAdopted, copilotDecided));
            result.put("taskTotal", taskTotal);
            result.put("taskCompleted", taskCompleted);
            result.put("taskClosureRate", rate(taskCompleted, taskTotal));
            result.put("feedbackUp", feedbackUp);
            result.put("feedbackDown", feedbackDown);
            result.put("satisfactionRate", rate(feedbackUp, feedbackUp + feedbackDown));
            result.put("conversations", conversations);
            result.put("messages", messages);
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "加载评测指标失败: " + e.getMessage());
        }
        return result;
    }

    @GetMapping("/schedule")
    public Map<String, Object> schedule(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String start_date,
            @RequestParam(required = false) String end_date) {
        Map<String, Object> args = new LinkedHashMap<>();
        if (start_date != null) {
            args.put("start_date", start_date);
        }
        if (end_date != null) {
            args.put("end_date", end_date);
        }
        return toolResponse(invoke("get_my_schedule", userId, args));
    }

    @PostMapping("/schedule")
    public Map<String, Object> createSchedule(@SessionAttribute("userId") Long userId,
            @RequestBody Map<String, Object> body) {
        return toolResponse(invoke("create_schedule", userId, body));
    }

    @GetMapping("/attendance")
    public Map<String, Object> attendance(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String start_date,
            @RequestParam(required = false) String end_date) {
        Map<String, Object> args = new LinkedHashMap<>();
        if (start_date != null) {
            args.put("start_date", start_date);
        }
        if (end_date != null) {
            args.put("end_date", end_date);
        }
        return toolResponse(invoke("get_my_attendance", userId, args));
    }

    @GetMapping("/notices")
    public Map<String, Object> notices(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false, defaultValue = "20") Integer limit) {
        Map<String, Object> args = new LinkedHashMap<>();
        if (keyword != null) {
            args.put("keyword", keyword);
        }
        args.put("limit", limit);
        return toolResponse(invoke("search_notices", userId, args));
    }

    @PostMapping("/notices/{id}/read")
    public Map<String, Object> readNotice(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        int updated = jdbc.update(
                "UPDATE aoa_notice_user_relation SET is_read = 1 WHERE relatin_notice_id = ? AND relatin_user_id = ?",
                id, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", updated > 0);
        return result;
    }

    @PostMapping("/notices/read-all")
    public Map<String, Object> readAllNotices(@SessionAttribute("userId") Long userId) {
        int updated = jdbc.update(
                "UPDATE aoa_notice_user_relation SET is_read = 1 WHERE relatin_user_id = ? AND is_read = 0", userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("updated", updated);
        result.put("message", "已全部标记为已读");
        return result;
    }

    @GetMapping("/search")
    public Map<String, Object> search(@SessionAttribute("userId") Long userId, @RequestParam("q") String query) {
        String q = query == null ? "" : query.trim();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("query", q);
        List<Map<String, Object>> groups = new ArrayList<>();
        if (q.isEmpty()) {
            result.put("groups", groups);
            return result;
        }
        String like = "%" + q + "%";
        try {
            List<Map<String, Object>> items = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT t.task_id AS id, t.title, t.end_time, s.status_name FROM aoa_task_list t "
                            + "LEFT JOIN aoa_status_list s ON s.status_id = t.status_id "
                            + "WHERE t.title LIKE ? OR t.task_describe LIKE ? ORDER BY t.task_id DESC LIMIT 5",
                    like, like)) {
                items.add(searchItem(toLong(row.get("id")), row.get("title"),
                        (row.get("status_name") == null ? "" : row.get("status_name")) + " · " + fmt(row.get("end_time"))));
            }
            addGroup(groups, "tasks", "任务", "/tasks", items);

            items = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT p.process_id AS id, p.process_name AS title, p.type_name, s.status_name, u.real_name AS applicant "
                            + "FROM aoa_process_list p LEFT JOIN aoa_status_list s ON s.status_id = p.status_id "
                            + "LEFT JOIN aoa_user u ON u.user_id = p.process_user_id "
                            + "WHERE p.process_name LIKE ? OR p.process_des LIKE ? ORDER BY p.process_id DESC LIMIT 5",
                    like, like)) {
                items.add(searchItem(toLong(row.get("id")), row.get("title"),
                        (row.get("type_name") == null ? "" : row.get("type_name")) + " · "
                                + (row.get("applicant") == null ? "" : row.get("applicant")) + " · "
                                + (row.get("status_name") == null ? "" : row.get("status_name"))));
            }
            addGroup(groups, "approvals", "审批", "/approvals", items);

            items = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT n.notice_id AS id, n.title, n.modify_time, u.is_read FROM aoa_notice_list n "
                            + "JOIN aoa_notice_user_relation u ON n.notice_id = u.relatin_notice_id "
                            + "WHERE u.relatin_user_id = ? AND (n.title LIKE ? OR n.content LIKE ?) ORDER BY n.modify_time DESC LIMIT 5",
                    userId, like, like)) {
                items.add(searchItem(toLong(row.get("id")), row.get("title"),
                        (toBool(row.get("is_read")) ? "已读" : "未读") + " · " + fmt(row.get("modify_time"))));
            }
            addGroup(groups, "notices", "通知", "/notices", items);

            items = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT user_id AS id, real_name AS title, user_name, eamil, user_tel FROM aoa_user "
                            + "WHERE real_name LIKE ? OR user_name LIKE ? OR eamil LIKE ? OR user_tel LIKE ? LIMIT 5",
                    like, like, like, like)) {
                items.add(searchItem(toLong(row.get("id")), row.get("title"),
                        (row.get("user_name") == null ? "" : row.get("user_name")) + " · "
                                + (row.get("eamil") == null ? "" : row.get("eamil"))));
            }
            addGroup(groups, "contacts", "联系人", "/contacts", items);

            items = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT m.mail_id AS id, m.mail_title AS title, m.mail_create_time AS time FROM aoa_in_mail_list m "
                            + "JOIN aoa_mail_reciver r ON r.mail_id = m.mail_id WHERE r.mail_reciver_id = ? AND r.is_del = 0 AND m.mail_del = 0 "
                            + "AND (m.mail_title LIKE ? OR m.mail_content LIKE ?) ORDER BY m.mail_create_time DESC LIMIT 5",
                    userId, like, like)) {
                items.add(searchItem(toLong(row.get("id")), row.get("title"), fmt(row.get("time"))));
            }
            addGroup(groups, "mail", "邮件", "/mail", items);

            items = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT note_id AS id, title, create_time AS time FROM aoa_note_list WHERE createman_id = ? AND (title LIKE ? OR content LIKE ?) ORDER BY note_id DESC LIMIT 5",
                    userId, like, like)) {
                items.add(searchItem(toLong(row.get("id")), row.get("title"), fmt(row.get("time"))));
            }
            addGroup(groups, "notes", "便签", "/notes", items);

            items = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT discuss_id AS id, title, create_time AS time FROM aoa_discuss_list WHERE title LIKE ? OR content LIKE ? ORDER BY discuss_id DESC LIMIT 5",
                    like, like)) {
                items.add(searchItem(toLong(row.get("id")), row.get("title"), fmt(row.get("time"))));
            }
            addGroup(groups, "discuss", "讨论", "/discuss", items);

            items = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT plan_id AS id, title, start_time AS time FROM aoa_plan_list WHERE plan_user_id = ? AND (title LIKE ? OR plan_content LIKE ?) ORDER BY plan_id DESC LIMIT 5",
                    userId, like, like)) {
                items.add(searchItem(toLong(row.get("id")), row.get("title"), fmt(row.get("time"))));
            }
            addGroup(groups, "plans", "计划", "/plans", items);

            items = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT file_id AS id, file_name AS title, upload_time AS time FROM aoa_file_list WHERE file_user_id = ? AND file_istrash = 0 AND file_name LIKE ? ORDER BY file_id DESC LIMIT 5",
                    userId, like)) {
                items.add(searchItem(toLong(row.get("id")), row.get("title"), fmt(row.get("time"))));
            }
            addGroup(groups, "files", "文件", "/files", items);

            items = new ArrayList<>();
            for (Map<String, Object> match : knowledgeService.search(userId, q, 5)) {
                items.add(searchItem(null, match.get("title"),
                        (match.get("category") == null ? "" : match.get("category")) + " · "
                                + (match.get("source") == null ? "" : match.get("source"))));
            }
            addGroup(groups, "knowledge", "知识库", "/knowledge", items);

            items = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT m.id, m.title, m.start_time, m.status, r.name AS room FROM ai_meeting m "
                            + "LEFT JOIN ai_meeting_room r ON r.id = m.room_id "
                            + "WHERE m.title LIKE ? OR m.agenda LIKE ? ORDER BY m.start_time DESC LIMIT 5",
                    like, like)) {
                items.add(searchItem(toLong(row.get("id")), row.get("title"),
                        (row.get("room") == null ? "未指定会议室" : row.get("room")) + " · " + fmt(row.get("start_time"))));
            }
            addGroup(groups, "meetings", "会议", "/meetings", items);

            items = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT rc_id AS id, title, start_time FROM aoa_schedule_list WHERE user_id = ? "
                            + "AND (title LIKE ? OR filedescribe LIKE ?) ORDER BY start_time DESC LIMIT 5",
                    userId, like, like)) {
                items.add(searchItem(toLong(row.get("id")), row.get("title"), fmt(row.get("start_time"))));
            }
            addGroup(groups, "schedules", "日程", "/schedule", items);

            items = new ArrayList<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT id, name, category, description FROM ai_process_template "
                            + "WHERE name LIKE ? OR description LIKE ? ORDER BY id DESC LIMIT 5",
                    like, like)) {
                items.add(searchItem(toLong(row.get("id")), row.get("name"),
                        (row.get("category") == null ? "" : row.get("category")) + " · "
                                + (row.get("description") == null ? "" : row.get("description"))));
            }
            addGroup(groups, "templates", "流程模板", "/process-designer", items);
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "搜索失败: " + e.getMessage());
        }
        result.put("groups", groups);
        return result;
    }

    @GetMapping("/contacts")
    public Map<String, Object> contacts(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false, defaultValue = "20") Integer limit) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("keyword", keyword == null ? "" : keyword);
        args.put("limit", limit);
        return toolResponse(invoke("search_contacts", userId, args));
    }

    @PostMapping("/leave")
    public Map<String, Object> createLeave(@SessionAttribute("userId") Long userId,
            @RequestBody Map<String, Object> body) {
        return toolResponse(invoke("create_leave_request", userId, body));
    }

    @PostMapping("/expense")
    public Map<String, Object> createExpense(@SessionAttribute("userId") Long userId,
            @RequestBody Map<String, Object> body) {
        return toolResponse(invoke("create_expense_request", userId, body));
    }

    @GetMapping("/knowledge")
    public Map<String, Object> knowledge(@SessionAttribute("userId") Long userId,
            @RequestParam("q") String query,
            @RequestParam(required = false, defaultValue = "5") Integer limit) {
        List<Map<String, Object>> matches = knowledgeService.search(userId, query, limit);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("query", query);
        result.put("matches", matches);
        return result;
    }

    @GetMapping("/audit")
    public Map<String, Object> audit(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) Long roleId,
            @RequestParam(required = false) String scope) {
        boolean manager = isManager(userId);
        boolean filterAll = manager && (roleId != null || "all".equalsIgnoreCase(scope));
        List<Map<String, Object>> rows = new ArrayList<>();
        if (filterAll) {
            StringBuilder sql = new StringBuilder(
                    "SELECT a.id, a.tool_name, a.arguments_json, a.result_summary, a.success, a.duration_ms, a.created_at, "
                            + "u.real_name AS user_name, u.role_id, r.role_name "
                            + "FROM ai_tool_audit a LEFT JOIN aoa_user u ON u.user_id = a.user_id "
                            + "LEFT JOIN aoa_role_ r ON r.role_id = u.role_id ");
            List<Object> args = new ArrayList<>();
            if (roleId != null) {
                sql.append("WHERE u.role_id = ? ");
                args.add(roleId);
            }
            sql.append("ORDER BY a.created_at DESC LIMIT 100");
            for (Map<String, Object> row : jdbc.queryForList(sql.toString(), args.toArray())) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", toLong(row.get("id")));
                item.put("toolName", row.get("tool_name"));
                item.put("arguments", row.get("arguments_json"));
                item.put("summary", row.get("result_summary"));
                item.put("success", toBool(row.get("success")));
                item.put("durationMs", row.get("duration_ms"));
                item.put("createdAt", fmt(row.get("created_at")));
                item.put("userName", row.get("user_name"));
                item.put("roleId", toLong(row.get("role_id")));
                item.put("roleName", row.get("role_name"));
                rows.add(item);
            }
        } else {
            for (AiToolAudit audit : auditRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId)) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", audit.getId());
                row.put("toolName", audit.getToolName());
                row.put("arguments", audit.getArgumentsJson());
                row.put("summary", audit.getResultSummary());
                row.put("success", audit.getSuccess());
                row.put("durationMs", audit.getDurationMs());
                row.put("createdAt", OaToolSupport.formatDateTime(audit.getCreatedAt()));
                rows.add(row);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("audits", rows);
        result.put("canFilter", manager);
        result.put("roles", manager
                ? jdbc.queryForList("SELECT role_id AS id, role_name AS name FROM aoa_role_ ORDER BY role_id")
                : new ArrayList<>());
        return result;
    }

    @GetMapping("/insights/overview")
    public Map<String, Object> insightsOverview(@SessionAttribute("userId") Long userId) {
        return insightsService.overview(userId);
    }

    @PostMapping("/insights/ask")
    public Map<String, Object> insightsAsk(@SessionAttribute("userId") Long userId,
            @RequestBody Map<String, Object> body) {
        String question = body == null || body.get("question") == null ? "" : String.valueOf(body.get("question"));
        return insightsService.ask(userId, question);
    }

    @PostMapping("/smart-form")
    public Map<String, Object> smartForm(@SessionAttribute("userId") Long userId,
            @RequestBody Map<String, Object> body) {
        String text = body == null || body.get("text") == null ? "" : String.valueOf(body.get("text"));
        String type = body == null || body.get("type") == null ? "auto" : String.valueOf(body.get("type"));
        return smartFormService.extract(userId, text, type);
    }

    @GetMapping("/ai-usage")
    public Map<String, Object> aiUsage(@SessionAttribute("userId") Long userId) {
        List<AiLlmUsage> rows = llmUsageRepository.findTop100ByOrderByCreatedAtDesc();
        int calls = rows.size();
        int success = 0;
        long totalTokens = 0;
        long totalDuration = 0;
        double totalCost = 0;
        Map<String, int[]> byModel = new LinkedHashMap<>();
        Map<String, long[]> tokensByModel = new LinkedHashMap<>();
        Map<String, double[]> costByModel = new LinkedHashMap<>();
        Map<String, String> providerByModel = new LinkedHashMap<>();
        List<Map<String, Object>> recent = new ArrayList<>();
        for (AiLlmUsage row : rows) {
            boolean ok = Boolean.TRUE.equals(row.getSuccess());
            if (ok) {
                success++;
            }
            int tokens = row.getTotalTokens() == null ? 0 : row.getTotalTokens();
            int duration = row.getDurationMs() == null ? 0 : row.getDurationMs();
            double cost = row.getCost() == null ? 0 : row.getCost();
            totalTokens += tokens;
            totalDuration += duration;
            totalCost += cost;
            String model = row.getModel() == null ? "unknown" : row.getModel();
            String provider = row.getProvider();
            int[] counts = byModel.computeIfAbsent(model, k -> new int[2]);
            counts[0]++;
            if (ok) {
                counts[1]++;
            }
            tokensByModel.computeIfAbsent(model, k -> new long[1])[0] += tokens;
            costByModel.computeIfAbsent(model, k -> new double[1])[0] += cost;
            if (provider != null) {
                providerByModel.putIfAbsent(model, provider);
            }
            if (recent.size() < 20) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", row.getId());
                item.put("provider", provider);
                item.put("model", model);
                item.put("tokens", tokens);
                item.put("cost", round(cost));
                item.put("durationMs", duration);
                item.put("success", ok);
                item.put("error", row.getError());
                item.put("createdAt", OaToolSupport.formatDateTime(row.getCreatedAt()));
                recent.add(item);
            }
        }
        List<Map<String, Object>> models = new ArrayList<>();
        for (Map.Entry<String, int[]> entry : byModel.entrySet()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("model", entry.getKey());
            item.put("provider", providerByModel.get(entry.getKey()));
            item.put("calls", entry.getValue()[0]);
            item.put("success", entry.getValue()[1]);
            item.put("tokens", tokensByModel.get(entry.getKey())[0]);
            item.put("cost", round(costByModel.get(entry.getKey())[0]));
            models.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("configured", llmGateway.isConfigured());
        result.put("candidates", llmGateway.candidateModels());
        result.put("providers", llmGateway.providerStatus());
        result.put("calls", calls);
        result.put("successCalls", success);
        result.put("successRate", calls == 0 ? 0 : Math.round(success * 1000.0 / calls) / 10.0);
        result.put("totalTokens", totalTokens);
        result.put("totalCost", round(totalCost));
        result.put("avgDurationMs", calls == 0 ? 0 : totalDuration / calls);
        result.put("models", models);
        result.put("recent", recent);
        return result;
    }

    @GetMapping("/push/settings")
    public Map<String, Object> pushSettings(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("settings", pushService.settings(userId));
        result.put("webhookConfigured", pushService.webhookConfigured());
        result.put("webhookType", pushService.webhookType());
        return result;
    }

    @PutMapping("/push/settings")
    public Map<String, Object> savePushSettings(@SessionAttribute("userId") Long userId,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("settings", pushService.saveSettings(userId, body));
        result.put("message", "推送设置已保存");
        return result;
    }

    @PostMapping("/push/run")
    public Map<String, Object> runPush(@SessionAttribute("userId") Long userId,
            @RequestBody(required = false) Map<String, Object> body) {
        String type = body == null || body.get("type") == null ? "briefing" : String.valueOf(body.get("type"));
        List<String> channels = new ArrayList<>();
        if (body != null && body.get("channels") instanceof List) {
            for (Object channel : (List<?>) body.get("channels")) {
                if (channel != null) {
                    channels.add(String.valueOf(channel));
                }
            }
        }
        if ("reminder".equals(type)) {
            return pushService.pushReminders(userId, channels.isEmpty() ? null : channels, false);
        }
        return pushService.pushBriefing(userId, channels.isEmpty() ? null : channels, false);
    }

    @GetMapping("/push/logs")
    public Map<String, Object> pushLogs(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("logs", pushService.logs(userId, 30));
        return result;
    }

    @GetMapping("/subscriptions")
    public Map<String, Object> subscriptions(@SessionAttribute("userId") Long userId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (AiSubscription subscription : subscriptionRepository.findByUserIdOrderByIdDesc(userId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", subscription.getId());
            row.put("type", subscription.getType());
            row.put("keyword", subscription.getKeyword());
            row.put("createdAt", OaToolSupport.formatDateTime(subscription.getCreatedAt()));
            rows.add(row);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("subscriptions", rows);
        return result;
    }

    @PostMapping("/subscriptions")
    public Map<String, Object> createSubscription(@SessionAttribute("userId") Long userId,
            @RequestBody Map<String, Object> body) {
        String type = body == null || body.get("type") == null ? "" : String.valueOf(body.get("type")).trim();
        String keyword = body == null || body.get("keyword") == null ? "" : String.valueOf(body.get("keyword")).trim();
        Map<String, Object> result = new LinkedHashMap<>();
        if (!"approval_type".equals(type) && !"task_keyword".equals(type) && !"notice_keyword".equals(type)) {
            result.put("success", false);
            result.put("message", "不支持的订阅类型");
            return result;
        }
        if (keyword.isEmpty()) {
            result.put("success", false);
            result.put("message", "请输入关注关键词");
            return result;
        }
        if (keyword.length() > 60) {
            keyword = keyword.substring(0, 60);
        }
        AiSubscription saved = subscriptionRepository.save(new AiSubscription(userId, type, keyword));
        result.put("success", true);
        result.put("subscription", OaToolSupport.map("id", saved.getId(), "type", saved.getType(),
                "keyword", saved.getKeyword(), "createdAt", OaToolSupport.formatDateTime(saved.getCreatedAt())));
        return result;
    }

    @DeleteMapping("/subscriptions/{id}")
    public Map<String, Object> deleteSubscription(@SessionAttribute("userId") Long userId,
            @PathVariable("id") Long id) {
        AiSubscription subscription = subscriptionRepository.findByIdAndUserId(id, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        if (subscription == null) {
            result.put("success", false);
            result.put("message", "订阅不存在");
            return result;
        }
        subscriptionRepository.delete(subscription);
        result.put("success", true);
        return result;
    }

    private ToolResult invoke(String toolName, Long userId, Map<String, Object> args) {
        User user = userDao.findById(userId).orElse(null);
        ToolContext context = new ToolContext(userId, null, user == null ? "" : user.getRealName());
        return toolRegistry.invoke(toolName, context, new JSONObject(args));
    }

    private Map<String, Object> toolResponse(ToolResult result) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", result.isSuccess());
        response.put("summary", result.getSummary());
        response.put("data", result.getData());
        response.put("error", result.getError());
        return response;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<>();
    }

    private boolean isManager(Long userId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT role_id FROM aoa_user WHERE user_id = ?", userId);
            if (rows.isEmpty()) {
                return false;
            }
            Long roleId = toLong(rows.get(0).get("role_id"));
            return roleId != null && roleId <= 4L;
        } catch (Exception e) {
            return false;
        }
    }

    private Long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return null;
    }

    private boolean toBool(Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue() != 0;
        }
        return "true".equalsIgnoreCase(String.valueOf(value)) || "1".equals(String.valueOf(value));
    }

    private String fmt(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof java.util.Date) {
            return OaToolSupport.formatDateTime((java.util.Date) value);
        }
        if (value instanceof java.time.LocalDateTime) {
            return ((java.time.LocalDateTime) value).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        }
        return String.valueOf(value);
    }

    private double round(double value) {
        return Math.round(value * 1000000.0) / 1000000.0;
    }

    private void markCopilotDecision(Long processId, Long userId, String decision) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id, recommendation FROM ai_copilot_log WHERE process_id = ? AND user_id = ? AND decided = 0 ORDER BY id DESC LIMIT 1",
                    processId, userId);
            if (rows.isEmpty()) {
                return;
            }
            Map<String, Object> row = rows.get(0);
            String recommendation = row.get("recommendation") == null ? "" : String.valueOf(row.get("recommendation"));
            boolean approve = "批准".equals(decision);
            boolean adopted = (approve && recommendation.contains("批准"))
                    || (!approve && (recommendation.contains("驳回") || recommendation.contains("补充")));
            jdbc.update("UPDATE ai_copilot_log SET decided = 1, adopted = ?, decided_at = NOW() WHERE id = ?",
                    adopted ? 1 : 0, toLong(row.get("id")));
        } catch (Exception ignored) {
            // metrics logging must never break the decision response
        }
    }

    private long count(String sql, Object... args) {
        try {
            Long value = jdbc.queryForObject(sql, Long.class, args);
            return value == null ? 0 : value;
        } catch (Exception e) {
            return 0;
        }
    }

    private long num(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return 0;
    }

    private double rate(long part, long total) {
        return total <= 0 ? 0 : Math.round(part * 1000.0 / total) / 10.0;
    }

    private Map<String, Object> searchItem(Long id, Object title, String subtitle) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", id);
        item.put("title", title == null ? "" : String.valueOf(title));
        item.put("subtitle", subtitle == null ? "" : subtitle);
        return item;
    }

    private void addGroup(List<Map<String, Object>> groups, String type, String label, String route,
            List<Map<String, Object>> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        Map<String, Object> group = new LinkedHashMap<>();
        group.put("type", type);
        group.put("label", label);
        group.put("route", route);
        group.put("items", items);
        groups.add(group);
    }
}
