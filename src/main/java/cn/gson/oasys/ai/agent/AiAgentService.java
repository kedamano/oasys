package cn.gson.oasys.ai.agent;

import java.io.IOException;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.dao.AiConversationPinRepository;
import cn.gson.oasys.ai.dao.AiConversationRepository;
import cn.gson.oasys.ai.dao.AiMessageRepository;
import cn.gson.oasys.ai.dao.AiPendingActionRepository;
import cn.gson.oasys.ai.entity.AiConversation;
import cn.gson.oasys.ai.entity.AiConversationPin;
import cn.gson.oasys.ai.entity.AiMessage;
import cn.gson.oasys.ai.entity.AiPendingAction;
import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmException;
import cn.gson.oasys.ai.llm.LlmResponse;
import cn.gson.oasys.ai.llm.LlmToolCall;
import cn.gson.oasys.ai.service.BriefingService;
import cn.gson.oasys.ai.service.PromptService;
import cn.gson.oasys.ai.tool.AiTool;
import cn.gson.oasys.ai.tool.AiToolRegistry;
import cn.gson.oasys.ai.tool.OaToolSupport;
import cn.gson.oasys.ai.tool.SensitiveMasker;
import cn.gson.oasys.ai.tool.ToolContext;
import cn.gson.oasys.ai.tool.ToolResult;
import cn.gson.oasys.model.entity.user.User;

/**
 * AI-native agent runtime: plans with the LLM, executes permission-scoped OA
 * tools, pauses for confirmation on writes, persists conversations and streams
 * progress events to the browser.
 */
@Service
public class AiAgentService {

    private static final Logger logger = LoggerFactory.getLogger(AiAgentService.class);
    private static final int MAX_STEPS = 6;
    private static final int HISTORY_LIMIT = 40;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final LlmClient llmClient;
    private final AiToolRegistry toolRegistry;
    private final AiConversationRepository conversationRepository;
    private final AiMessageRepository messageRepository;
    private final AiPendingActionRepository pendingActionRepository;
    private final AiConversationPinRepository pinRepository;
    private final BriefingService briefingService;
    private final OaToolSupport support;

    @Autowired(required = false)
    private JdbcTemplate jdbc;

    @Autowired(required = false)
    private PromptService promptService;

    @Autowired(required = false)
    private cn.gson.oasys.ai.service.MemoryService memoryService;

    private final ExecutorService executor = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "ai-agent");
        t.setDaemon(true);
        return t;
    });

    public AiAgentService(LlmClient llmClient, AiToolRegistry toolRegistry,
            AiConversationRepository conversationRepository, AiMessageRepository messageRepository,
            AiPendingActionRepository pendingActionRepository, AiConversationPinRepository pinRepository,
            BriefingService briefingService, OaToolSupport support) {
        this.llmClient = llmClient;
        this.toolRegistry = toolRegistry;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.pendingActionRepository = pendingActionRepository;
        this.pinRepository = pinRepository;
        this.briefingService = briefingService;
        this.support = support;
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public boolean isConfigured() {
        return llmClient.isConfigured();
    }

    public SseEmitter streamChat(Long userId, String conversationId, String message) {
        SseEmitter emitter = new SseEmitter(180000L);
        executor.submit(() -> {
            try {
                AiConversation conversation = resolveConversation(userId, conversationId, message);
                send(emitter, "meta", OaToolSupport.map("conversationId", conversation.getId()));
                saveUserMessage(conversation, message);
                AgentEventSink sink = (event, data) -> send(emitter, event, data);
                String reply = runLoop(userId, conversation, sink);
                send(emitter, "done", OaToolSupport.map("conversationId", conversation.getId(), "pending", reply == null));
                emitter.complete();
            } catch (Exception e) {
                logger.error("AI stream chat failed for user {}", userId, e);
                try {
                    send(emitter, "error", OaToolSupport.map("message", friendlyError(e)));
                    emitter.complete();
                } catch (Exception ignored) {
                    emitter.completeWithError(e);
                }
            }
        });
        return emitter;
    }

    public Map<String, Object> chat(Long userId, String conversationId, String message) {
        AiConversation conversation = resolveConversation(userId, conversationId, message);
        saveUserMessage(conversation, message);
        List<Map<String, Object>> events = new ArrayList<>();
        AgentEventSink sink = (event, data) -> events.add(OaToolSupport.map("event", event, "data", data));
        String reply = runLoop(userId, conversation, sink);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", reply != null && !reply.isEmpty());
        result.put("content", reply == null ? "" : reply);
        result.put("conversationId", conversation.getId());
        result.put("events", events);
        if (reply == null) {
            result.put("message", "操作等待确认");
        } else if (reply.isEmpty()) {
            result.put("message", "AI 服务调用失败，请稍后重试");
        }
        return result;
    }

    public Map<String, Object> confirm(Long userId, Long actionId, boolean confirmed) {
        AiPendingAction action = pendingActionRepository.findById(actionId).orElse(null);
        if (action == null || !action.getUserId().equals(userId)) {
            return OaToolSupport.map("success", false, "message", "待确认操作不存在");
        }
        if (!AiPendingAction.PENDING.equals(action.getStatus())) {
            return OaToolSupport.map("success", false, "message", "该操作已处理，无需重复确认");
        }
        AiConversation conversation = conversationRepository.findById(action.getConversationId()).orElse(null);
        if (conversation == null) {
            return OaToolSupport.map("success", false, "message", "会话不存在");
        }
        AiTool tool = toolRegistry.get(action.getToolName());
        JSONObject args = parseArgs(action.getArgumentsJson());
        User user = support.user(userId);
        ToolContext context = new ToolContext(userId, conversation.getId(), user.getRealName(), roleId(user));
        AiMessage toolMessage = messageRepository
                .findFirstByConversationIdAndToolCallIdOrderByIdDesc(conversation.getId(), action.getToolCallId());

        Map<String, Object> resultData;
        String toolContent;
        if (confirmed && tool != null) {
            ToolResult tr = toolRegistry.execute(tool.name(), context, args);
            action.setStatus(tr.isSuccess() ? AiPendingAction.EXECUTED : AiPendingAction.FAILED);
            String maskedContent = SensitiveMasker.maskText(tr.toLlmContent());
            action.setResultJson(maskedContent);
            toolContent = maskedContent;
            resultData = OaToolSupport.map("success", tr.isSuccess(), "summary", SensitiveMasker.maskText(tr.getSummary()),
                    "data", SensitiveMasker.maskValue("data", tr.getData()), "error", tr.getError());
        } else {
            action.setStatus(AiPendingAction.CANCELLED);
            toolContent = JSON.toJSONString(OaToolSupport.map("status", "cancelled", "message", "用户取消了该操作"));
            resultData = OaToolSupport.map("success", false, "cancelled", true, "summary", "已取消该操作");
        }
        action.setResolvedAt(new Date());
        pendingActionRepository.save(action);
        if (toolMessage != null) {
            toolMessage.setContent(toolContent);
            messageRepository.save(toolMessage);
        }

        String reply = runLoop(userId, conversation, AgentEventSink.NOOP);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", true);
        response.put("actionId", actionId);
        response.put("status", action.getStatus());
        response.put("result", resultData);
        response.put("content", reply == null ? "" : reply);
        response.put("conversationId", conversation.getId());
        return response;
    }

    public Map<String, Object> briefing(Long userId) {
        return briefing(userId, false);
    }

    public Map<String, Object> briefing(Long userId, boolean refresh) {
        if (!refresh && jdbc != null) {
            Map<String, Object> cached = cachedBriefing(userId);
            if (cached != null) {
                return cached;
            }
        }
        Map<String, Object> data = briefingService.collect(userId);
        String summary = null;
        String generatedBy = "rule";
        if (llmClient.isConfigured()) {
            for (int attempt = 0; attempt < 2 && summary == null; attempt++) {
                try {
                    List<Map<String, Object>> messages = new ArrayList<>();
                    messages.add(message("system", "你是 OASYS 的 AI 办公助理。请根据提供的 JSON 数据，用简体中文为当前用户生成一份简洁、可执行的今日工作简报。"
                            + "要求：1) 开头一句话问候并点明日期；2) 按「待办任务 / 待我审批 / 日程 / 通知 / 考勤」分点，没有内容的项可省略；"
                            + "3) 突出逾期和紧急事项；4) 结尾给出一条最优先的行动建议；5) 使用 Markdown，不要编造数据中没有的信息。"));
                    messages.add(message("user", "请根据以下数据生成今日简报：\n" + JSON.toJSONString(data)));
                    LlmResponse response = llmClient.chat(messages, null, null);
                    if (response.getContent() != null && !response.getContent().trim().isEmpty()) {
                        summary = response.getContent().trim();
                        generatedBy = "ai";
                    }
                } catch (Exception e) {
                    logger.warn("AI briefing generation attempt {} failed: {}", attempt + 1, e.getMessage());
                }
            }
        }
        if (summary == null) {
            summary = ruleBasedBriefing(data);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("summary", summary);
        result.put("data", data);
        result.put("generatedBy", generatedBy);
        result.put("cached", false);
        cacheBriefing(userId, summary, generatedBy, data);
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> cachedBriefing(Long userId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT summary, generated_by, data_json FROM ai_briefing_cache WHERE user_id = ? AND brief_date = CURDATE()",
                    userId);
            if (rows.isEmpty()) {
                return null;
            }
            Map<String, Object> row = rows.get(0);
            String summary = row.get("summary") == null ? null : String.valueOf(row.get("summary"));
            String dataJson = row.get("data_json") == null ? null : String.valueOf(row.get("data_json"));
            if (summary == null || dataJson == null) {
                return null;
            }
            Map<String, Object> data = (Map<String, Object>) JSON.parse(dataJson);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("summary", summary);
            result.put("data", data);
            result.put("generatedBy", row.get("generated_by") == null ? "rule" : String.valueOf(row.get("generated_by")));
            result.put("cached", true);
            return result;
        } catch (Exception e) {
            return null;
        }
    }

    private void cacheBriefing(Long userId, String summary, String generatedBy, Map<String, Object> data) {
        if (jdbc == null) {
            return;
        }
        try {
            jdbc.update("INSERT INTO ai_briefing_cache (user_id, brief_date, summary, generated_by, data_json, created_at) "
                    + "VALUES (?, CURDATE(), ?, ?, ?, NOW()) ON DUPLICATE KEY UPDATE summary = VALUES(summary), "
                    + "generated_by = VALUES(generated_by), data_json = VALUES(data_json), created_at = NOW()",
                    userId, summary, generatedBy, JSON.toJSONString(data));
        } catch (Exception e) {
            logger.warn("Failed to cache briefing: {}", e.getMessage());
        }
    }

    public List<Map<String, Object>> conversations(Long userId) {
        return conversations(userId, null);
    }

    public List<Map<String, Object>> conversations(Long userId, String keyword) {
        java.util.Set<Long> pinnedIds = new java.util.HashSet<>();
        for (AiConversationPin pin : pinRepository.findByUserId(userId)) {
            pinnedIds.add(pin.getConversationId());
        }
        String q = keyword == null ? "" : keyword.trim().toLowerCase();
        List<AiConversation> conversations = conversationRepository.findByUserIdOrderByUpdatedAtDesc(userId);
        List<Map<String, Object>> rows = new ArrayList<>();
        List<Map<String, Object>> pinnedRows = new ArrayList<>();
        for (AiConversation c : conversations) {
            if (!q.isEmpty() && (c.getTitle() == null || !c.getTitle().toLowerCase().contains(q))) {
                continue;
            }
            boolean pinned = pinnedIds.contains(c.getId());
            Map<String, Object> row = OaToolSupport.map("id", c.getId(), "title", c.getTitle(),
                    "pinned", pinned, "updatedAt", OaToolSupport.formatDateTime(c.getUpdatedAt()));
            if (pinned) {
                pinnedRows.add(row);
            } else {
                rows.add(row);
            }
        }
        List<Map<String, Object>> result = new ArrayList<>(pinnedRows);
        result.addAll(rows);
        return result;
    }

    public boolean renameConversation(Long userId, Long conversationId, String title) {
        AiConversation conversation = conversationRepository.findByIdAndUserId(conversationId, userId);
        if (conversation == null) {
            return false;
        }
        String next = title == null ? "" : title.trim();
        if (next.isEmpty()) {
            return false;
        }
        conversation.setTitle(next.length() > 60 ? next.substring(0, 60) : next);
        conversationRepository.save(conversation);
        return true;
    }

    public boolean pinConversation(Long userId, Long conversationId, boolean pinned) {
        AiConversation conversation = conversationRepository.findByIdAndUserId(conversationId, userId);
        if (conversation == null) {
            return false;
        }
        if (pinned) {
            if (!pinRepository.existsById(conversationId)) {
                pinRepository.save(new AiConversationPin(conversationId, userId));
            }
        } else {
            pinRepository.deleteByConversationIdAndUserId(conversationId, userId);
        }
        return true;
    }

    public List<Map<String, Object>> messages(Long userId, Long conversationId) {
        AiConversation conversation = conversationRepository.findByIdAndUserId(conversationId, userId);
        if (conversation == null) {
            return new ArrayList<>();
        }
        Map<Long, Integer> feedback = new java.util.HashMap<>();
        if (jdbc != null) {
            try {
                for (Map<String, Object> row : jdbc.queryForList(
                        "SELECT message_id, rating FROM ai_message_feedback WHERE user_id = ?", userId)) {
                    Object id = row.get("message_id");
                    Object rating = row.get("rating");
                    if (id instanceof Number && rating instanceof Number) {
                        feedback.put(((Number) id).longValue(), ((Number) rating).intValue());
                    }
                }
            } catch (Exception ignored) {
                // feedback table may not exist yet
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (AiMessage m : messageRepository.findByConversationIdOrderByIdAsc(conversationId)) {
            if (!"user".equals(m.getRole()) && !"assistant".equals(m.getRole())) {
                continue;
            }
            if ("assistant".equals(m.getRole()) && (m.getContent() == null || m.getContent().trim().isEmpty())) {
                continue;
            }
            Map<String, Object> row = OaToolSupport.map("id", m.getId(), "role", m.getRole(), "content", m.getContent(),
                    "createdAt", OaToolSupport.formatDateTime(m.getCreatedAt()));
            if ("assistant".equals(m.getRole()) && feedback.containsKey(m.getId())) {
                row.put("feedback", feedback.get(m.getId()));
            }
            rows.add(row);
        }
        return rows;
    }

    public String exportConversation(Long userId, Long conversationId, String format) {
        AiConversation conversation = conversationRepository.findByIdAndUserId(conversationId, userId);
        if (conversation == null) {
            return null;
        }
        List<Map<String, Object>> rows = messages(userId, conversationId);
        if ("json".equalsIgnoreCase(format)) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("id", conversation.getId());
            data.put("title", conversation.getTitle());
            data.put("exportedAt", OaToolSupport.formatDateTime(new Date()));
            data.put("messages", rows);
            return JSON.toJSONString(data, true);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(conversation.getTitle() == null || conversation.getTitle().trim().isEmpty()
                ? "AI 对话" : conversation.getTitle()).append("\n\n");
        sb.append("> 导出时间：").append(OaToolSupport.formatDateTime(new Date())).append("\n\n");
        for (Map<String, Object> row : rows) {
            boolean isUser = "user".equals(row.get("role"));
            sb.append("## ").append(isUser ? "我" : "AI 助理").append("\n\n");
            sb.append(row.get("content") == null ? "" : row.get("content")).append("\n\n");
        }
        return sb.toString();
    }

    public boolean feedback(Long userId, Long messageId, int rating, String comment) {
        if (jdbc == null || messageId == null || (rating != 1 && rating != -1)) {
            return false;
        }
        try {
            Integer owned = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ai_message m JOIN ai_conversation c ON c.id = m.conversation_id "
                            + "WHERE m.id = ? AND c.user_id = ? AND m.role = 'assistant'",
                    Integer.class, messageId, userId);
            if (owned == null || owned == 0) {
                return false;
            }
            String safeComment = comment == null ? null : (comment.length() > 480 ? comment.substring(0, 480) : comment);
            jdbc.update("INSERT INTO ai_message_feedback (message_id, user_id, rating, comment, created_at) "
                    + "VALUES (?, ?, ?, ?, NOW()) ON DUPLICATE KEY UPDATE rating = VALUES(rating), comment = VALUES(comment), created_at = NOW()",
                    messageId, userId, rating, safeComment);
            return true;
        } catch (Exception e) {
            logger.warn("Failed to save message feedback: {}", e.getMessage());
            return false;
        }
    }

    @Transactional
    public boolean clearConversation(Long userId, Long conversationId) {
        AiConversation conversation = conversationRepository.findByIdAndUserId(conversationId, userId);
        if (conversation == null) {
            return false;
        }
        messageRepository.deleteByConversationId(conversationId);
        for (AiPendingAction action : pendingActionRepository.findByConversationIdOrderByIdDesc(conversationId)) {
            if (AiPendingAction.PENDING.equals(action.getStatus())) {
                action.setStatus(AiPendingAction.CANCELLED);
                action.setResolvedAt(new Date());
                pendingActionRepository.save(action);
            }
        }
        pinRepository.deleteByConversationIdAndUserId(conversationId, userId);
        conversationRepository.delete(conversation);
        return true;
    }

    // ------------------------------------------------------------------
    // Agent loop
    // ------------------------------------------------------------------

    private String runLoop(Long userId, AiConversation conversation, AgentEventSink sink) {
        User user = support.user(userId);
        Long roleId = roleId(user);
        ToolContext context = new ToolContext(userId, conversation.getId(), user.getRealName(), roleId);
        String defaultPrompt = defaultSystemPrompt(user);
        PromptService.Choice agentPrompt = promptService == null ? null : promptService.choose("agent", defaultPrompt);
        String systemPrompt = agentPrompt == null ? defaultPrompt : agentPrompt.getContent();
        String memoryBlock = memoryService == null ? "" : memoryService.promptBlock(userId);
        if (memoryBlock != null && !memoryBlock.isEmpty()) {
            systemPrompt = systemPrompt + "\n\n" + memoryBlock;
        }
        for (int step = 0; step < MAX_STEPS; step++) {
            List<Map<String, Object>> messages = buildLlmMessages(conversation, user, systemPrompt);
            sink.emit("status", OaToolSupport.map("stage", "thinking",
                    "text", step == 0 ? "正在理解你的问题..." : "正在整理结果..."));
            LlmResponse response;
            try {
                response = llmClient.chat(messages, toolRegistry.definitions(roleId),
                        delta -> sink.emit("delta", OaToolSupport.map("content", delta)));
            } catch (LlmException e) {
                logger.warn("LLM call failed for user {}: {}", userId, e.getMessage());
                if (agentPrompt != null) {
                    promptService.record("agent", agentPrompt.getVersion(), userId, false);
                }
                sink.emit("error", OaToolSupport.map("message", e.getMessage()));
                return "";
            }

            if (response.hasToolCalls()) {
                saveAssistantToolCalls(conversation, response);
                boolean pending = false;
                for (LlmToolCall call : response.getToolCalls()) {
                    AiTool tool = toolRegistry.get(call.getName());
                    JSONObject args = parseArgs(call.getArguments());
                    if (tool == null) {
                        String content = ToolResult.error("未知工具: " + call.getName()).toLlmContent();
                        saveToolMessage(conversation, call.getId(), call.getName(), content);
                        sink.emit("tool_result", OaToolSupport.map("id", call.getId(), "name", call.getName(),
                                "label", call.getName(), "success", false, "summary", "未知工具"));
                        continue;
                    }
                    sink.emit("tool_call", OaToolSupport.map("id", call.getId(), "name", tool.name(),
                            "label", tool.label(), "arguments", args));
                    if (tool.requiresConfirmation()) {
                        AiPendingAction action = createPendingAction(conversation, userId, tool, call, args);
                        saveToolMessage(conversation, call.getId(), tool.name(), pendingContent(action));
                        sink.emit("confirmation", OaToolSupport.map("actionId", action.getId(),
                                "toolName", tool.name(), "label", tool.label(),
                                "summary", action.getSummary(), "arguments", args));
                        pending = true;
                    } else {
                        ToolResult result = toolRegistry.execute(tool.name(), context, args);
                        saveToolMessage(conversation, call.getId(), tool.name(), SensitiveMasker.maskText(result.toLlmContent()));
                        sink.emit("tool_result", OaToolSupport.map("id", call.getId(), "name", tool.name(),
                                "label", tool.label(), "success", result.isSuccess(), "summary", result.getSummary()));
                    }
                }
                if (pending) {
                    return null;
                }
                continue;
            }

            String content = response.getContent();
            if (content == null || content.trim().isEmpty()) {
                content = "抱歉，我没有生成有效回复，请换个说法再试一次。";
            }
            AiMessage saved = saveAssistantMessage(conversation, content);
            if (agentPrompt != null) {
                promptService.record("agent", agentPrompt.getVersion(), userId, true);
            }
            sink.emit("message", OaToolSupport.map("content", content, "messageId", saved == null ? null : saved.getId()));
            return content;
        }
        String fallback = "这个请求需要的步骤比较多，我先停在这里。你可以把问题拆小一点再问我。";
        AiMessage savedFallback = saveAssistantMessage(conversation, fallback);
        sink.emit("message", OaToolSupport.map("content", fallback, "messageId", savedFallback == null ? null : savedFallback.getId()));
        return fallback;
    }

    private List<Map<String, Object>> buildLlmMessages(AiConversation conversation, User user, String systemPrompt) {
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(message("system", systemPrompt));

        List<AiMessage> history = messageRepository.findByConversationIdOrderByIdAsc(conversation.getId());
        int start = Math.max(0, history.size() - HISTORY_LIMIT);
        while (start < history.size() && !"user".equals(history.get(start).getRole())) {
            start++;
        }
        for (int i = start; i < history.size(); i++) {
            AiMessage m = history.get(i);
            if ("user".equals(m.getRole())) {
                messages.add(message("user", m.getContent() == null ? "" : m.getContent()));
            } else if ("assistant".equals(m.getRole())) {
                Map<String, Object> msg = new LinkedHashMap<>();
                msg.put("role", "assistant");
                msg.put("content", m.getContent() == null ? "" : m.getContent());
                if (m.getToolCallsJson() != null && !m.getToolCallsJson().isEmpty()) {
                    msg.put("tool_calls", JSON.parseArray(m.getToolCallsJson()));
                }
                messages.add(msg);
            } else if ("tool".equals(m.getRole())) {
                Map<String, Object> msg = new LinkedHashMap<>();
                msg.put("role", "tool");
                msg.put("tool_call_id", m.getToolCallId());
                msg.put("content", m.getContent() == null ? "" : m.getContent());
                messages.add(msg);
            }
        }
        return messages;
    }

    private String defaultSystemPrompt(User user) {
        ZonedDateTime now = Instant.now().atZone(OaToolSupport.ZONE);
        String weekday = now.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.CHINA);
        String leader = user.getFatherId() == null ? "未设置" : support.userName(user.getFatherId());
        return "你是 OASYS 的 AI 办公助理，服务于当前登录用户。你可以调用工具查询和操作 OA 系统中的真实数据。\n\n"
                + "当前用户：" + user.getRealName() + "（账号 " + user.getUserName()
                + "，部门 " + (user.getDept() == null ? "未知" : user.getDept().getDeptName())
                + "，职位 " + (user.getPosition() == null ? "未知" : user.getPosition().getName())
                + "，角色 " + (user.getRole() == null ? "未知" : user.getRole().getRoleName())
                + "，直属上级 " + leader + "）\n"
                + "当前时间：" + TIME_FMT.format(now) + "（" + weekday + "，Asia/Shanghai）\n\n"
                + "工作规则：\n"
                + "1. 涉及个人或公司数据（任务、日程、考勤、审批、通知、通讯录）时，必须先调用工具获取，绝不编造。\n"
                + "2. 只读工具可以直接调用；写操作（请假、报销、创建任务/日程、审批、撤回/转办/加签/催办/委托）调用后系统会弹出确认卡片，用户确认后才真正执行。调用写工具前先用一句话说明将要做什么。\n"
                + "3. 只能操作当前用户有权限的数据；审批只能处理待你审批的申请。\n"
                + "4. 涉及公司制度、流程规则、政策说明（如请假天数上限、报销审批权限、考勤规则）时，必须先调用 search_knowledge 检索，并在回答末尾注明来源；来源标题必须与工具返回的 title 原文一致（如「来源：《费用报销制度》」），不要改写或编造条款编号。\n"
                + "5. 涉及统计、排行、趋势、部门数据（如「本月各部门报销排行」「流程状态分布」「任务完成情况」）时，必须调用 query_insights 获取真实统计结果，并基于返回数据作答，不要编造数字。\n"
                + "6. 时间使用 yyyy-MM-dd HH:mm 格式；用户说“明天上午”等相对时间时，请结合当前时间换算成具体时间。\n"
                + "7. 回答使用简体中文，简洁清晰，适当使用 Markdown 列表。不要向用户暴露工具名称、JSON 或内部实现细节。\n"
                + "8. 如果工具返回错误，向用户说明原因并给出可行建议。";
    }

    private Long roleId(User user) {
        return user == null || user.getRole() == null ? null : user.getRole().getRoleId();
    }

    private Map<String, Object> message(String role, String content) {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("role", role);
        msg.put("content", content);
        return msg;
    }

    // ------------------------------------------------------------------
    // Persistence helpers
    // ------------------------------------------------------------------

    private AiConversation resolveConversation(Long userId, String conversationId, String message) {
        if (conversationId != null && !conversationId.trim().isEmpty()) {
            try {
                Long id = Long.parseLong(conversationId.trim());
                AiConversation existing = conversationRepository.findByIdAndUserId(id, userId);
                if (existing != null) {
                    return existing;
                }
            } catch (NumberFormatException ignored) {
                // fall through to create a new conversation
            }
        }
        String title = message == null ? "新对话" : message.trim();
        if (title.length() > 30) {
            title = title.substring(0, 30) + "...";
        }
        return conversationRepository.save(new AiConversation(userId, title.isEmpty() ? "新对话" : title));
    }

    private void saveUserMessage(AiConversation conversation, String content) {
        messageRepository.save(new AiMessage(conversation.getId(), "user", content));
        touch(conversation);
    }

    private AiMessage saveAssistantMessage(AiConversation conversation, String content) {
        AiMessage saved = messageRepository.save(new AiMessage(conversation.getId(), "assistant", content));
        touch(conversation);
        return saved;
    }

    private void saveAssistantToolCalls(AiConversation conversation, LlmResponse response) {
        AiMessage message = new AiMessage(conversation.getId(), "assistant", response.getContent());
        JSONArray calls = new JSONArray();
        for (LlmToolCall call : response.getToolCalls()) {
            JSONObject fn = new JSONObject(true);
            fn.put("name", call.getName());
            fn.put("arguments", call.getArguments() == null ? "{}" : call.getArguments());
            JSONObject tc = new JSONObject(true);
            tc.put("id", call.getId());
            tc.put("type", "function");
            tc.put("function", fn);
            calls.add(tc);
        }
        message.setToolCallsJson(calls.toJSONString());
        messageRepository.save(message);
        touch(conversation);
    }

    private void saveToolMessage(AiConversation conversation, String toolCallId, String toolName, String content) {
        AiMessage message = new AiMessage(conversation.getId(), "tool", content);
        message.setToolCallId(toolCallId);
        message.setToolName(toolName);
        messageRepository.save(message);
        touch(conversation);
    }

    private void touch(AiConversation conversation) {
        conversation.setUpdatedAt(new Date());
        conversationRepository.save(conversation);
    }

    private AiPendingAction createPendingAction(AiConversation conversation, Long userId, AiTool tool,
            LlmToolCall call, JSONObject args) {
        AiPendingAction action = new AiPendingAction();
        action.setConversationId(conversation.getId());
        action.setUserId(userId);
        action.setToolName(tool.name());
        action.setToolCallId(call.getId());
        action.setArgumentsJson(args == null ? "{}" : args.toJSONString());
        action.setSummary(describeAction(tool, args));
        action.setStatus(AiPendingAction.PENDING);
        action.setCreatedAt(new Date());
        return pendingActionRepository.save(action);
    }

    private String pendingContent(AiPendingAction action) {
        return JSON.toJSONString(OaToolSupport.map("status", "pending_confirmation",
                "actionId", action.getId(), "message", "等待用户确认后执行"));
    }

    private String describeAction(AiTool tool, JSONObject args) {
        JSONObject a = args == null ? new JSONObject() : args;
        switch (tool.name()) {
            case "create_leave_request": {
                Object days = a.get("days");
                if (days == null) {
                    try {
                        Date start = OaToolSupport.parseDateTime(a.getString("start_time"), false);
                        Date end = OaToolSupport.parseDateTime(a.getString("end_time"), false);
                        if (start != null && end != null && end.after(start)) {
                            days = Math.round(((end.getTime() - start.getTime()) / 86400000.0 + 1) * 2) / 2.0;
                        }
                    } catch (Exception ignored) {
                        // leave days unknown; summary still shows the time range
                    }
                }
                return "提交请假申请：" + a.getString("leave_type") + " " + (days == null ? "" : days) + " 天（"
                        + a.getString("start_time") + " ~ " + a.getString("end_time") + "），事由："
                        + a.getString("reason");
            }
            case "create_expense_request":
                return "提交费用报销：" + a.getString("title") + "，金额 ¥" + a.get("amount") + "，事由："
                        + a.getString("reason");
            case "create_task":
                return "创建任务：" + a.getString("title") + "，接收人：" + a.get("assignees")
                        + "，截止：" + (a.getString("due_date") == null ? "3 天后" : a.getString("due_date"));
            case "create_schedule":
                return "创建日程：" + a.getString("title") + "（" + a.getString("start_time") + " ~ "
                        + a.getString("end_time") + "）";
            case "approve_process":
                return a.getString("decision") + "流程申请 #" + a.get("process_id") + "，意见："
                        + (a.getString("advice") == null ? a.getString("decision") : a.getString("advice"));
            case "save_memory":
                return "保存长期记忆：" + a.getString("content");
            case "withdraw_process":
                return "撤回流程申请：" + targetLabel(a);
            case "transfer_process": {
                String advice = a.getString("advice");
                return "转办流程申请：" + targetLabel(a) + " 转办给 " + a.getString("to_user")
                        + (advice == null || advice.isEmpty() ? "" : "，说明：" + advice);
            }
            case "add_approver":
                return "加签审批人：" + targetLabel(a) + " 加签 " + a.getString("to_user");
            case "urge_process":
                return "催办流程申请：" + targetLabel(a);
            case "delegate_approval":
                return "设置审批委托：" + a.getString("delegate_user") + "（" + a.getString("start_time") + " ~ "
                        + a.getString("end_time") + "）"
                        + (a.getString("type_name") == null || a.getString("type_name").isEmpty()
                                ? "，全部类型" : "，类型：" + a.getString("type_name"));
            case "cancel_delegation":
                return "取消审批委托 #" + a.get("delegation_id");
            default:
                return tool.label() + "：" + a.toJSONString();
        }
    }

    private String targetLabel(JSONObject a) {
        Object processId = a.get("process_id");
        if (processId != null && !String.valueOf(processId).trim().isEmpty()) {
            return "申请 #" + processId;
        }
        String title = a.getString("title");
        return title == null || title.isEmpty() ? "申请" : "「" + title + "」";
    }

    private JSONObject parseArgs(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new JSONObject();
        }
        try {
            JSONObject parsed = JSON.parseObject(json);
            return parsed == null ? new JSONObject() : parsed;
        } catch (Exception e) {
            logger.warn("Failed to parse tool arguments: {}", json);
            return new JSONObject();
        }
    }

    private void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(JSON.toJSONString(data)));
        } catch (IOException e) {
            throw new RuntimeException("SSE connection closed", e);
        }
    }

    private String friendlyError(Exception e) {
        if (e instanceof LlmException) {
            return e.getMessage();
        }
        return "处理失败，请稍后重试：" + e.getMessage();
    }

    private String ruleBasedBriefing(Map<String, Object> data) {
        StringBuilder sb = new StringBuilder();
        Map<String, Object> user = castMap(data.get("user"));
        sb.append("你好，").append(user.getOrDefault("name", "")).append("。今天是 ").append(data.get("date")).append("。\n\n");

        Map<String, Object> tasks = castMap(data.get("tasks"));
        int openCount = toInt(tasks.get("openCount"));
        int overdue = toInt(tasks.get("overdueCount"));
        sb.append("- **待办任务**：").append(openCount).append(" 项");
        if (overdue > 0) {
            sb.append("，其中 ").append(overdue).append(" 项已逾期");
        }
        sb.append("\n");

        Map<String, Object> approvals = castMap(data.get("pendingApprovals"));
        sb.append("- **待我审批**：").append(toInt(approvals.get("count"))).append(" 项\n");

        List<?> schedules = (List<?>) data.get("schedules");
        sb.append("- **近期日程**：").append(schedules == null ? 0 : schedules.size()).append(" 项\n");

        Map<String, Object> notices = castMap(data.get("notices"));
        sb.append("- **未读通知**：").append(toInt(notices.get("unread"))).append(" 条\n");

        Map<String, Object> attendance = castMap(data.get("attendance"));
        List<?> todayRecords = (List<?>) attendance.get("todayRecords");
        sb.append("- **今日考勤**：").append(todayRecords == null || todayRecords.isEmpty() ? "暂无打卡记录" : todayRecords.size() + " 条记录").append("\n\n");

        if (overdue > 0) {
            sb.append("建议优先处理逾期的 ").append(overdue).append(" 项任务。");
        } else if (toInt(approvals.get("count")) > 0) {
            sb.append("建议先处理 ").append(toInt(approvals.get("count"))).append(" 条待审批申请，避免阻塞同事。");
        } else if (openCount > 0) {
            sb.append("建议从截止时间最近的任务开始推进。");
        } else {
            sb.append("今天没有紧急事项，可以规划一下接下来的工作。");
        }
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<>();
    }

    private int toInt(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }
}
