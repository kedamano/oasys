package cn.gson.oasys.ai.tool;

public class ToolContext {

    private final Long userId;
    private final Long conversationId;
    private final String userName;

    public ToolContext(Long userId, Long conversationId, String userName) {
        this.userId = userId;
        this.conversationId = conversationId;
        this.userName = userName;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getConversationId() {
        return conversationId;
    }

    public String getUserName() {
        return userName;
    }
}
