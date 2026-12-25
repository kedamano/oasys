package cn.gson.oasys.ai.dao;

import java.util.Date;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import cn.gson.oasys.ai.entity.AiLlmUsage;

public interface AiLlmUsageRepository extends JpaRepository<AiLlmUsage, Long> {

    List<AiLlmUsage> findTop100ByOrderByCreatedAtDesc();

    @Query("select coalesce(sum(u.totalTokens), 0) from AiLlmUsage u where u.provider = ?1 and u.createdAt >= ?2")
    long sumTokensByProviderSince(String provider, Date since);

    @Query("select coalesce(sum(u.cost), 0) from AiLlmUsage u where u.provider = ?1 and u.createdAt >= ?2")
    double sumCostByProviderSince(String provider, Date since);
}
