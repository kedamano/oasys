package cn.gson.oasys.ai.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import cn.gson.oasys.ai.entity.AiPendingAction;

public interface AiPendingActionRepository extends JpaRepository<AiPendingAction, Long> {

    List<AiPendingAction> findByUserIdAndStatusOrderByIdDesc(Long userId, String status);

    List<AiPendingAction> findByConversationIdOrderByIdDesc(Long conversationId);
}
