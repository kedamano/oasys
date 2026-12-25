package cn.gson.oasys.ai.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import cn.gson.oasys.ai.entity.AiMessage;

public interface AiMessageRepository extends JpaRepository<AiMessage, Long> {

    List<AiMessage> findByConversationIdOrderByIdAsc(Long conversationId);

    AiMessage findFirstByConversationIdAndToolCallIdOrderByIdDesc(Long conversationId, String toolCallId);

    void deleteByConversationId(Long conversationId);
}
