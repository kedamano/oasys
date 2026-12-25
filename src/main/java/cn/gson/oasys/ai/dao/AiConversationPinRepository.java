package cn.gson.oasys.ai.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import cn.gson.oasys.ai.entity.AiConversationPin;

public interface AiConversationPinRepository extends JpaRepository<AiConversationPin, Long> {

    List<AiConversationPin> findByUserId(Long userId);

    void deleteByConversationIdAndUserId(Long conversationId, Long userId);
}
