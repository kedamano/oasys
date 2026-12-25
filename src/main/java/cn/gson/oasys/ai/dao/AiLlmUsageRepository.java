package cn.gson.oasys.ai.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import cn.gson.oasys.ai.entity.AiLlmUsage;

public interface AiLlmUsageRepository extends JpaRepository<AiLlmUsage, Long> {

    List<AiLlmUsage> findTop100ByOrderByCreatedAtDesc();
}
