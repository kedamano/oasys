package cn.gson.oasys.ai.entity;

import java.util.Date;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;

@Entity
@Table(name = "ai_conversation_pin")
public class AiConversationPin {

    @Id
    @Column(name = "conversation_id")
    private Long conversationId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "pinned_at", nullable = false)
    private Date pinnedAt;

    public AiConversationPin() {
    }

    public AiConversationPin(Long conversationId, Long userId) {
        this.conversationId = conversationId;
        this.userId = userId;
        this.pinnedAt = new Date();
    }

    public Long getConversationId() {
        return conversationId;
    }

    public void setConversationId(Long conversationId) {
        this.conversationId = conversationId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Date getPinnedAt() {
        return pinnedAt;
    }

    public void setPinnedAt(Date pinnedAt) {
        this.pinnedAt = pinnedAt;
    }
}
