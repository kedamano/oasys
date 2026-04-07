package cn.gson.oasys.controller.ai;

import cn.gson.oasys.model.entity.ai.AIChatRequest;
import cn.gson.oasys.model.entity.ai.AIChatResponse;
import cn.gson.oasys.model.entity.user.User;
import cn.gson.oasys.services.ai.ZhipuAIService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

/**
 * AI助手控制器
 * 处理AI聊天相关请求
 */
@Controller
@RequestMapping("/ai")
public class AIAssistantController {

    private static final Logger logger = LoggerFactory.getLogger(AIAssistantController.class);

    @Autowired
    private ZhipuAIService zhipuAIService;

    /**
     * AI聊天接口
     * 
     * @param request 聊天请求
     * @param session HTTP会话
     * @return AI响应
     */
    @PostMapping("/chat")
    @ResponseBody
    public ResponseEntity<AIChatResponse> chat(@RequestBody AIChatRequest request, HttpSession session) {
        try {
            // 获取当前登录用户
            Long userId = getCurrentUserId(session);
            if (userId == null) {
                return ResponseEntity.ok(AIChatResponse.error("请先登录"));
            }

            // 验证请求
            if (request.getMessage() == null || request.getMessage().trim().isEmpty()) {
                return ResponseEntity.ok(AIChatResponse.error("消息内容不能为空"));
            }

            // 限制消息长度
            String message = request.getMessage().trim();
            if (message.length() > 2000) {
                message = message.substring(0, 2000);
            }

            logger.debug("用户 {} 发送AI消息: {}", userId, message.substring(0, Math.min(50, message.length())));

            // 调用AI服务
            AIChatResponse response = zhipuAIService.chat(userId, message, request.getConversationId());
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            logger.error("AI聊天请求处理失败", e);
            return ResponseEntity.ok(AIChatResponse.error("服务异常，请稍后重试"));
        }
    }

    /**
     * 清除会话历史
     * 
     * @param conversationId 会话ID
     * @param session HTTP会话
     * @return 操作结果
     */
    @PostMapping("/clear")
    @ResponseBody
    public ResponseEntity<AIChatResponse> clearConversation(
            @RequestParam(required = false) String conversationId, 
            HttpSession session) {
        try {
            Long userId = getCurrentUserId(session);
            if (userId == null) {
                return ResponseEntity.ok(AIChatResponse.error("请先登录"));
            }

            zhipuAIService.clearConversation(userId, conversationId);
            
            AIChatResponse response = new AIChatResponse();
            response.setSuccess(true);
            response.setMessage("会话已清除");
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            logger.error("清除会话失败", e);
            return ResponseEntity.ok(AIChatResponse.error("操作失败"));
        }
    }

    /**
     * 检查AI服务状态
     * 
     * @return 服务状态
     */
    @GetMapping("/status")
    @ResponseBody
    public ResponseEntity<AIChatResponse> checkStatus() {
        AIChatResponse response = new AIChatResponse();
        response.setSuccess(zhipuAIService.isAvailable());
        response.setMessage(zhipuAIService.isAvailable() ? "AI服务正常" : "AI服务未配置");
        return ResponseEntity.ok(response);
    }

    /**
     * 获取当前登录用户ID
     */
    private Long getCurrentUserId(HttpSession session) {
        Object userIdObj = session.getAttribute("userId");
        if (userIdObj != null) {
            try {
                return Long.parseLong(userIdObj.toString());
            } catch (NumberFormatException e) {
                logger.warn("无效的用户ID格式: {}", userIdObj);
            }
        }
        return null;
    }
}