package cn.gson.oasys.model.entity.ai;

/**
 * AI聊天请求实体类
 */
public class AIChatRequest {
    
    private String message;
    private String conversationId;
    private String context; // 可选的上下文信息，如当前页面信息
    
    public AIChatRequest() {
    }
    
    public AIChatRequest(String message) {
        this.message = message;
    }
    
    // Getters and Setters
    public String getMessage() {
        return message;
    }
    
    public void setMessage(String message) {
        this.message = message;
    }
    
    public String getConversationId() {
        return conversationId;
    }
    
    public void setConversationId(String conversationId) {
        this.conversationId = conversationId;
    }
    
    public String getContext() {
        return context;
    }
    
    public void setContext(String context) {
        this.context = context;
    }
}