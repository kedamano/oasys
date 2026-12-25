package cn.gson.oasys.ai.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import cn.gson.oasys.ai.entity.AiSubscription;

public interface AiSubscriptionRepository extends JpaRepository<AiSubscription, Long> {

    List<AiSubscription> findByUserIdOrderByIdDesc(Long userId);

    AiSubscription findByIdAndUserId(Long id, Long userId);
}
