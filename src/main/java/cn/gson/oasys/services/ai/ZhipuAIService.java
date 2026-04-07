package cn.gson.oasys.services.ai;

import cn.gson.oasys.model.entity.ai.AIChatMessage;
import cn.gson.oasys.model.entity.ai.AIChatResponse;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import javax.annotation.PostConstruct;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 智谱AI服务类
 * 提供与智谱AI大模型的交互功能
 */
@Service
public class ZhipuAIService {

    private static final Logger logger = LoggerFactory.getLogger(ZhipuAIService.class);

    @Value("${zhipu.api.key:}")
    private String apiKey;

    @Value("${zhipu.api.url:https://open.bigmodel.cn/api/paas/v4/chat/completions}")
    private String apiUrl;

    @Value("${zhipu.model:glm-4-flash}")
    private String model;

    private RestTemplate restTemplate;
    
    // 用户会话缓存 (简单实现，生产环境建议使用Redis)
    private Map<String, List<AIChatMessage>> userConversations = new ConcurrentHashMap<>();
    
    // 系统提示词，定义AI助手的角色
    private static final String SYSTEM_PROMPT = "你是OASYS智能办公助手，一个专业的OA系统AI助手。\n" +
            "你的职责是:\n" +
            "1. 帮助用户解答OA系统使用问题\n" +
            "2. 协助处理办公流程相关咨询\n" +
            "3. 提供日程管理、任务安排建议\n" +
            "4. 回答关于通讯录、邮件、公告等模块的问题\n" +
            "5. 协助用户快速找到所需功能\n" +
            "\n" +
            "系统功能模块包括:\n" +
            "- 用户管理: 个人信息、密码修改、登录日志\n" +
            "- 考勤管理: 签到签退、考勤统计、请假申请\n" +
            "- 流程管理: 费用报销、出差申请、加班申请、转正申请、离职申请\n" +
            "- 任务管理: 任务分配、任务跟踪、任务统计\n" +
            "- 邮件管理: 收发邮件、邮件模板\n" +
            "- 日程管理: 日程安排、日程提醒\n" +
            "- 通讯录: 内部通讯录、外部通讯录\n" +
            "- 文件管理: 文件上传、文件共享\n" +
            "- 讨论区: 内部交流、投票\n" +
            "- 公告通知: 系统公告、个人通知\n" +
            "\n" +
            "请用友好、专业的语气回答用户问题。如果用户问题与OA系统无关，礼貌地引导用户回到OA相关话题。";

    @PostConstruct
    public void init() {
        restTemplate = new RestTemplate();
        if (apiKey == null || apiKey.trim().isEmpty()) {
            logger.warn("智谱AI API密钥未配置，AI助手功能将不可用。请在application.properties中配置zhipu.api.key");
        } else {
            logger.info("智谱AI服务已初始化，使用模型: {}", model);
        }
    }

    /**
     * 发送聊天消息并获取回复
     * 
     * @param userId 用户ID
     * @param message 用户消息
     * @param conversationId 会话ID
     * @return AI响应
     */
    public AIChatResponse chat(Long userId, String message, String conversationId) {
        long startTime = System.currentTimeMillis();
        
        try {
            // 检查API密钥
            if (apiKey == null || apiKey.trim().isEmpty()) {
                return AIChatResponse.error("AI助手尚未配置，请联系管理员配置API密钥");
            }

            // 获取或创建会话历史
            List<AIChatMessage> conversation = getConversation(userId, conversationId);
            
            // 添加用户消息
            conversation.add(new AIChatMessage("user", message));
            
            // 构建请求体
            JSONObject requestBody = buildRequestBody(conversation);
            
            // 发送请求
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("Authorization", "Bearer " + apiKey);
            
            HttpEntity<String> entity = new HttpEntity<>(requestBody.toJSONString(), headers);
            
            ResponseEntity<String> response = restTemplate.exchange(
                apiUrl, 
                HttpMethod.POST, 
                entity, 
                String.class
            );
            
            // 解析响应
            if (response.getStatusCode() == HttpStatus.OK) {
                JSONObject jsonResponse = JSON.parseObject(response.getBody());
                JSONArray choices = jsonResponse.getJSONArray("choices");
                
                if (choices != null && !choices.isEmpty()) {
                    JSONObject choice = choices.getJSONObject(0);
                    JSONObject aiMessage = choice.getJSONObject("message");
                    String aiContent = aiMessage.getString("content");
                    
                    // 添加AI回复到会话历史
                    conversation.add(new AIChatMessage("assistant", aiContent));
                    
                    // 限制会话历史长度（保留最近20条）
                    if (conversation.size() > 22) { // 22 = 1 system + 20 messages
                        conversation = conversation.subList(conversation.size() - 22, conversation.size());
                    }
                    
                    // 保存会话
                    saveConversation(userId, conversationId, conversation);
                    
                    AIChatResponse aiResponse = AIChatResponse.success(aiContent, conversationId);
                    aiResponse.setResponseTime(System.currentTimeMillis() - startTime);
                    
                    logger.debug("AI响应成功，耗时: {}ms", aiResponse.getResponseTime());
                    return aiResponse;
                }
            }
            
            return AIChatResponse.error("AI服务响应异常，请稍后重试");
            
        } catch (Exception e) {
            logger.error("AI聊天请求失败", e);
            return AIChatResponse.error("AI服务暂时不可用: " + e.getMessage());
        }
    }

    /**
     * 构建请求体
     */
    private JSONObject buildRequestBody(List<AIChatMessage> conversation) {
        JSONObject requestBody = new JSONObject();
        requestBody.put("model", model);
        
        JSONArray messages = new JSONArray();
        
        // 添加系统提示词
        JSONObject systemMessage = new JSONObject();
        systemMessage.put("role", "system");
        systemMessage.put("content", SYSTEM_PROMPT);
        messages.add(systemMessage);
        
        // 添加会话历史
        for (AIChatMessage msg : conversation) {
            JSONObject msgObj = new JSONObject();
            msgObj.put("role", msg.getRole());
            msgObj.put("content", msg.getContent());
            messages.add(msgObj);
        }
        
        requestBody.put("messages", messages);
        requestBody.put("temperature", 0.7);
        requestBody.put("max_tokens", 2048);
        
        return requestBody;
    }

    /**
     * 获取用户会话
     */
    private List<AIChatMessage> getConversation(Long userId, String conversationId) {
        String key = userId + "_" + (conversationId != null ? conversationId : "default");
        return userConversations.getOrDefault(key, new ArrayList<>());
    }

    /**
     * 保存用户会话
     */
    private void saveConversation(Long userId, String conversationId, List<AIChatMessage> conversation) {
        String key = userId + "_" + (conversationId != null ? conversationId : "default");
        userConversations.put(key, conversation);
    }

    /**
     * 清除用户会话历史
     */
    public void clearConversation(Long userId, String conversationId) {
        String key = userId + "_" + (conversationId != null ? conversationId : "default");
        userConversations.remove(key);
        logger.info("已清除用户 {} 的会话历史", userId);
    }

    /**
     * 检查AI服务是否可用
     */
    public boolean isAvailable() {
        return apiKey != null && !apiKey.trim().isEmpty();
    }
}