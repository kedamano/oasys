package cn.gson.oasys.ai.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import cn.gson.oasys.ai.entity.AiToolAudit;

public interface AiToolAuditRepository extends JpaRepository<AiToolAudit, Long> {

    List<AiToolAudit> findTop50ByUserIdOrderByCreatedAtDesc(Long userId);
}
