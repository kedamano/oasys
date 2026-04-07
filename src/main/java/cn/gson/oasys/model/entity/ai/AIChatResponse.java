package cn.gson.oasys.model.entity.ai;

/**
 * AI聊天响应实体类
 */
public class AIChatResponse {
    
    private boolean success;
    private String message;
    private String content;
    private String conversationId;
    private long responseTime;
    
    public AIChatResponse() {
    }
    
    public static AIChatResponse success(String content, String conversationId) {
        AIChatResponse response = new AIChatResponse();
        response.setSuccess(true);
        response.setContent(content);
        response.setConversationId(conversationId);
        return response;
    }
    
    public static AIChatResponse error(String message) {
        AIChatResponse response = new AIChatResponse();
        response.setSuccess(false);
        response.setMessage(message);
        return response;
    }
    
    // Getters and Setters
    public boolean isSuccess() {
        return success;
    }
    
    public void setSuccess(boolean success) {
        this.success = success;
    }
    
    public String getMessage() {
        return message;
    }
    
    public void setMessage(String message) {
        this.message = message;
    }
    
    public String getContent() {
        return content;
    }
    
    public void setContent(String content) {
        this.content = content;
    }
    
    public String getConversationId() {
        return conversationId;
    }
    
    public void setConversationId(String conversationId) {
        this.conversationId = conversationId;
    }
    
    public long getResponseTime() {
        return responseTime;
    }
    
    public void setResponseTime(long responseTime) {
        this.responseTime = responseTime;
    }
}