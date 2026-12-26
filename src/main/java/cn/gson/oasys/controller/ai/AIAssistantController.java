package cn.gson.oasys.controller.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpSession;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.alibaba.fastjson.JSON;

import cn.gson.oasys.ai.agent.AiAgentService;
import cn.gson.oasys.ai.dto.AiChatRequest;
import cn.gson.oasys.ai.dto.AiConfirmRequest;
import cn.gson.oasys.ai.tool.AiTool;
import cn.gson.oasys.ai.tool.AiToolRegistry;

/**
 * AI agent endpoints: streaming chat, confirmation of write actions, daily
 * briefing and conversation history.
 */
@RestController
@RequestMapping("/ai")
public class AIAssistantController {

    private static final Logger logger = LoggerFactory.getLogger(AIAssistantController.class);

    private final AiAgentService agentService;
    private final AiToolRegistry toolRegistry;

    public AIAssistantController(AiAgentService agentService, AiToolRegistry toolRegistry) {
        this.agentService = agentService;
        this.toolRegistry = toolRegistry;
    }

    @PostMapping("/chat")
    public ResponseEntity<Map<String, Object>> chat(@RequestBody AiChatRequest request, HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return ResponseEntity.ok(error("请先登录"));
        }
        String message = normalizeMessage(request);
        if (message == null) {
            return ResponseEntity.ok(error("消息内容不能为空"));
        }
        try {
            Map<String, Object> result = agentService.chat(userId, request.getConversationId(), message);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            logger.error("AI chat failed for user {}", userId, e);
            return ResponseEntity.ok(error("服务异常，请稍后重试"));
        }
    }

    @PostMapping("/chat/stream")
    public SseEmitter chatStream(@RequestBody AiChatRequest request, HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) {
            SseEmitter emitter = new SseEmitter(10000L);
            try {
                emitter.send(SseEmitter.event().name("error").data(JSON.toJSONString(error("请先登录"))));
            } catch (Exception ignored) {
                // client already gone
            }
            emitter.complete();
            return emitter;
        }
        String message = normalizeMessage(request);
        if (message == null) {
            SseEmitter emitter = new SseEmitter(10000L);
            try {
                emitter.send(SseEmitter.event().name("error").data(JSON.toJSONString(error("消息内容不能为空"))));
            } catch (Exception ignored) {
                // client already gone
            }
            emitter.complete();
            return emitter;
        }
        return agentService.streamChat(userId, request.getConversationId(), message);
    }

    @PostMapping("/confirm")
    public ResponseEntity<Map<String, Object>> confirm(@RequestBody AiConfirmRequest request, HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return ResponseEntity.ok(error("请先登录"));
        }
        if (request.getActionId() == null) {
            return ResponseEntity.ok(error("缺少 actionId"));
        }
        try {
            Map<String, Object> result = agentService.confirm(userId, request.getActionId(),
                    Boolean.TRUE.equals(request.getConfirmed()));
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            logger.error("AI confirm failed for user {}", userId, e);
            return ResponseEntity.ok(error("操作失败，请稍后重试"));
        }
    }

    @GetMapping("/briefing")
    public ResponseEntity<Map<String, Object>> briefing(@RequestParam(required = false, defaultValue = "false") boolean refresh,
            HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return ResponseEntity.ok(error("请先登录"));
        }
        try {
            return ResponseEntity.ok(agentService.briefing(userId, refresh));
        } catch (Exception e) {
            logger.error("AI briefing failed for user {}", userId, e);
            return ResponseEntity.ok(error("生成简报失败，请稍后重试"));
        }
    }

    @GetMapping("/conversations")
    public ResponseEntity<Map<String, Object>> conversations(@RequestParam(required = false) String q,
            HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return ResponseEntity.ok(error("请先登录"));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("conversations", agentService.conversations(userId, q));
        return ResponseEntity.ok(result);
    }

    @PatchMapping("/conversations/{id}")
    public ResponseEntity<Map<String, Object>> updateConversation(@PathVariable("id") Long id,
            @RequestBody Map<String, Object> body, HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return ResponseEntity.ok(error("请先登录"));
        }
        boolean updated = false;
        if (body != null && body.get("title") != null) {
            updated = agentService.renameConversation(userId, id, String.valueOf(body.get("title")));
        }
        if (body != null && body.get("pinned") != null) {
            boolean pinned = Boolean.TRUE.equals(body.get("pinned")) || "true".equals(String.valueOf(body.get("pinned")));
            updated = agentService.pinConversation(userId, id, pinned) || updated;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", updated);
        result.put("message", updated ? "会话已更新" : "会话不存在或参数无效");
        return ResponseEntity.ok(result);
    }

    @GetMapping("/conversations/{id}/messages")
    public ResponseEntity<Map<String, Object>> messages(@PathVariable("id") Long id, HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return ResponseEntity.ok(error("请先登录"));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("messages", agentService.messages(userId, id));
        return ResponseEntity.ok(result);
    }

    @GetMapping("/conversations/{id}/export")
    public ResponseEntity<String> exportConversation(@PathVariable("id") Long id,
            @RequestParam(required = false, defaultValue = "md") String format, HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return ResponseEntity.status(401).body("请先登录");
        }
        String content = agentService.exportConversation(userId, id, format);
        if (content == null) {
            return ResponseEntity.status(404).body("会话不存在");
        }
        boolean json = "json".equalsIgnoreCase(format);
        String filename = "conversation-" + id + (json ? ".json" : ".md");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(json ? MediaType.APPLICATION_JSON : MediaType.parseMediaType("text/markdown;charset=UTF-8"))
                .body(content);
    }

    @DeleteMapping("/conversations/{id}")
    public ResponseEntity<Map<String, Object>> deleteConversation(@PathVariable("id") Long id, HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return ResponseEntity.ok(error("请先登录"));
        }
        boolean removed = agentService.clearConversation(userId, id);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", removed);
        result.put("message", removed ? "会话已清除" : "会话不存在");
        return ResponseEntity.ok(result);
    }

    @PostMapping("/clear")
    public ResponseEntity<Map<String, Object>> clear(@RequestParam(required = false) String conversationId,
            HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return ResponseEntity.ok(error("请先登录"));
        }
        boolean removed = false;
        if (conversationId != null && !conversationId.trim().isEmpty()) {
            try {
                removed = agentService.clearConversation(userId, Long.parseLong(conversationId.trim()));
            } catch (NumberFormatException ignored) {
                // nothing to clear
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("message", removed ? "会话已清除" : "没有可清除的会话");
        return ResponseEntity.ok(result);
    }

    @PostMapping("/messages/{id}/feedback")
    public ResponseEntity<Map<String, Object>> feedback(@PathVariable("id") Long id,
            @RequestBody Map<String, Object> body, HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return ResponseEntity.ok(error("请先登录"));
        }
        int rating = 0;
        if (body != null && body.get("rating") != null) {
            try {
                rating = Integer.parseInt(String.valueOf(body.get("rating")));
            } catch (NumberFormatException ignored) {
                rating = 0;
            }
        }
        String comment = body == null || body.get("comment") == null ? null : String.valueOf(body.get("comment"));
        boolean saved = agentService.feedback(userId, id, rating, comment);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", saved);
        result.put("message", saved ? "感谢反馈" : "反馈失败");
        return ResponseEntity.ok(result);
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> status() {
        boolean configured = agentService.isConfigured();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", configured);
        result.put("message", configured ? "AI 服务正常" : "AI 服务未配置，请设置环境变量 ZHIPU_API_KEY");
        return ResponseEntity.ok(result);
    }

    @GetMapping("/tools")
    public ResponseEntity<Map<String, Object>> tools() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (AiTool tool : toolRegistry.all()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", tool.name());
            row.put("label", tool.label());
            row.put("description", tool.description());
            row.put("requiresConfirmation", tool.requiresConfirmation());
            rows.add(row);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("tools", rows);
        return ResponseEntity.ok(result);
    }

    private String normalizeMessage(AiChatRequest request) {
        if (request == null || request.getMessage() == null || request.getMessage().trim().isEmpty()) {
            return null;
        }
        String message = request.getMessage().trim();
        return message.length() > 2000 ? message.substring(0, 2000) : message;
    }

    private Long currentUserId(HttpSession session) {
        Object value = session.getAttribute("userId");
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Map<String, Object> error(String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", false);
        result.put("message", message);
        return result;
    }
}
