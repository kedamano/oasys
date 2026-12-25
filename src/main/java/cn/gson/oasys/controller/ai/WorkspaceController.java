package cn.gson.oasys.controller.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
        return copilotService.analyze(userId, processId);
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
        return toolResponse(invoke("approve_process", userId, args));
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
    public Map<String, Object> audit(@SessionAttribute("userId") Long userId) {
        List<Map<String, Object>> rows = new ArrayList<>();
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
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("audits", rows);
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
        Map<String, int[]> byModel = new LinkedHashMap<>();
        Map<String, long[]> tokensByModel = new LinkedHashMap<>();
        List<Map<String, Object>> recent = new ArrayList<>();
        for (AiLlmUsage row : rows) {
            boolean ok = Boolean.TRUE.equals(row.getSuccess());
            if (ok) {
                success++;
            }
            int tokens = row.getTotalTokens() == null ? 0 : row.getTotalTokens();
            int duration = row.getDurationMs() == null ? 0 : row.getDurationMs();
            totalTokens += tokens;
            totalDuration += duration;
            String model = row.getModel() == null ? "unknown" : row.getModel();
            int[] counts = byModel.computeIfAbsent(model, k -> new int[2]);
            counts[0]++;
            if (ok) {
                counts[1]++;
            }
            long[] tokenSum = tokensByModel.computeIfAbsent(model, k -> new long[1]);
            tokenSum[0] += tokens;
            if (recent.size() < 20) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", row.getId());
                item.put("model", model);
                item.put("tokens", tokens);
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
            item.put("calls", entry.getValue()[0]);
            item.put("success", entry.getValue()[1]);
            item.put("tokens", tokensByModel.get(entry.getKey())[0]);
            models.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("configured", llmGateway.isConfigured());
        result.put("candidates", llmGateway.candidateModels());
        result.put("calls", calls);
        result.put("successCalls", success);
        result.put("successRate", calls == 0 ? 0 : Math.round(success * 1000.0 / calls) / 10.0);
        result.put("totalTokens", totalTokens);
        result.put("avgDurationMs", calls == 0 ? 0 : totalDuration / calls);
        result.put("models", models);
        result.put("recent", recent);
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
}
