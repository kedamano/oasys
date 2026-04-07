package cn.gson.oasys.model.entity.ai;

import java.util.Date;

/**
 * AI聊天消息实体类
 */
public class AIChatMessage {
    
    private Long id;
    private Long userId;
    private String role; // user, assistant, system
    private String content;
    private Date createTime;
    private String conversationId;
    
    public AIChatMessage() {
        this.createTime = new Date();
    }
    
    public AIChatMessage(String role, String content) {
        this();
        this.role = role;
        this.content = content;
    }
    
    // Getters and Setters
    public Long getId() {
        return id;
    }
    
    public void setId(Long id) {
        this.id = id;
    }
    
    public Long getUserId() {
        return userId;
    }
    
    public void setUserId(Long userId) {
        this.userId = userId;
    }
    
    public String getRole() {
        return role;
    }
    
    public void setRole(String role) {
        this.role = role;
    }
    
    public String getContent() {
        return content;
    }
    
    public void setContent(String content) {
        this.content = content;
    }
    
    public Date getCreateTime() {
        return createTime;
    }
    
    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }
    
    public String getConversationId() {
        return conversationId;
    }
    
    public void setConversationId(String conversationId) {
        this.conversationId = conversationId;
    }
}