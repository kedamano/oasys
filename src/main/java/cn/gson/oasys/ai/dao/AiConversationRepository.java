package cn.gson.oasys.ai.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import cn.gson.oasys.ai.entity.AiConversation;

public interface AiConversationRepository extends JpaRepository<AiConversation, Long> {

    List<AiConversation> findByUserIdOrderByUpdatedAtDesc(Long userId);

    AiConversation findByIdAndUserId(Long id, Long userId);
}
