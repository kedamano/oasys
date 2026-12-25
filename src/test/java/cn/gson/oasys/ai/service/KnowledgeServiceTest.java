package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class KnowledgeServiceTest {

    private JdbcTemplate jdbcTemplate;
    private KnowledgeService knowledgeService;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        knowledgeService = new KnowledgeService();
        org.springframework.test.util.ReflectionTestUtils.setField(knowledgeService, "jdbcTemplate", jdbcTemplate);

        Map<String, Object> doc = Map.of(
                "id", 2,
                "title", "费用报销制度",
                "category", "财务制度",
                "content", "单笔 5000 元以上需总经理审批；1000 元至 5000 元需财务经理复核。",
                "source", "财务管理制度");
        Map<String, Object> notice = Map.of(
                "notice_id", 24,
                "title", "报销系统升级通知",
                "content", "本周五报销系统升级，请提前提交报销单。");
        when(jdbcTemplate.queryForList(contains("ai_knowledge_doc"))).thenReturn(List.of(doc));
        when(jdbcTemplate.queryForList(contains("aoa_notice_list"), any(Object[].class))).thenReturn(List.of(notice));
    }

    @Test
    void findsRelevantPolicyAndNotice() {
        List<Map<String, Object>> matches = knowledgeService.search(5L, "报销超过5000元需要谁审批", 3);

        assertTrue(matches.size() >= 1);
        assertEquals("费用报销制度", matches.get(0).get("title"));
        assertTrue(String.valueOf(matches.get(0).get("snippet")).contains("5000"));
        assertTrue((Integer) matches.get(0).get("score") > 0);
    }

    @Test
    void returnsEmptyForBlankOrUnrelatedQuery() {
        assertTrue(knowledgeService.search(5L, "", 3).isEmpty());
        assertTrue(knowledgeService.search(5L, "zzzzqqqq", 3).isEmpty());
    }

    @Test
    void respectsLimit() {
        List<Map<String, Object>> matches = knowledgeService.search(5L, "报销", 1);
        assertEquals(1, matches.size());
    }
}
