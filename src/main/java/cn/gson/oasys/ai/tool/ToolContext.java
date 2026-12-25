package cn.gson.oasys.ai.tool;

public class ToolContext {

    private final Long userId;
    private final Long conversationId;
    private final String userName;
    private final Long roleId;

    public ToolContext(Long userId, Long conversationId, String userName) {
        this(userId, conversationId, userName, null);
    }

    public ToolContext(Long userId, Long conversationId, String userName, Long roleId) {
        this.userId = userId;
        this.conversationId = conversationId;
        this.userName = userName;
        this.roleId = roleId;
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

    public Long getRoleId() {
        return roleId;
    }
}
