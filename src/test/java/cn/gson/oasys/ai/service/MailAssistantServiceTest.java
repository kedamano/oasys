package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;

class MailAssistantServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        List<Map<String, Object>> rows = new ArrayList<>();

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            return rows;
        }
    }

    private FakeJdbc jdbc;
    private LlmClient llmClient;
    private MailAssistantService service;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        llmClient = mock(LlmClient.class);
        when(llmClient.isConfigured()).thenReturn(false);
        service = new MailAssistantService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        ReflectionTestUtils.setField(service, "llmClient", llmClient);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> todos(Map<String, Object> result) {
        return (List<Map<String, Object>>) result.get("todos");
    }

    @Test
    void extractsSummaryTodosAndDueDatesWithRules() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("mail_id", 101L);
        row.put("mail_title", "关于年度总结的通知");
        row.put("mail_content", "各位同事：\n请各部门于2026-12-30前提交年度总结。\n请财务部核对预算，12月31日前反馈。\n谢谢！");
        jdbc.rows.add(row);

        Map<String, Object> result = service.assist(101L, 5L);

        assertEquals(true, result.get("success"));
        assertEquals("rule", result.get("generatedBy"));
        assertTrue(String.valueOf(result.get("summary")).contains("年度总结"));
        List<Map<String, Object>> todos = todos(result);
        assertEquals(2, todos.size());
        assertTrue(String.valueOf(todos.get(0).get("title")).contains("提交年度总结"));
        assertEquals("2026-12-30", todos.get(0).get("dueDate"));
        assertTrue(String.valueOf(todos.get(1).get("title")).contains("核对预算"));
        assertEquals(java.time.LocalDate.now().getYear() + "-12-31", todos.get(1).get("dueDate"));
        assertTrue(String.valueOf(result.get("reply")).contains("收到"));
    }

    @Test
    void returnsEmptyTodosForInformationalMail() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("mail_id", 102L);
        row.put("mail_title", "放假通知");
        row.put("mail_content", "春节放假安排如下，祝大家节日快乐。");
        jdbc.rows.add(row);

        Map<String, Object> result = service.assist(102L, 5L);

        assertEquals(true, result.get("success"));
        assertTrue(todos(result).isEmpty());
        assertEquals("收到，谢谢！", result.get("reply"));
    }

    @Test
    void usesLlmAnalysisWhenConfigured() {
        when(llmClient.isConfigured()).thenReturn(true);
        String json = "{\"summary\":\"客户要求周五前提交报价单\",\"todos\":[{\"title\":\"提交报价单\",\"dueDate\":\"2026-12-31\"}],\"reply\":\"收到，我们会按时提交报价单。\"}";
        when(llmClient.chat(anyList(), any(), any())).thenReturn(new LlmResponse(json, Collections.emptyList(), "stop"));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("mail_id", 103L);
        row.put("mail_title", "报价单需求");
        row.put("mail_content", "请贵司尽快提交报价单。");
        jdbc.rows.add(row);

        Map<String, Object> result = service.assist(103L, 5L);

        assertEquals(true, result.get("success"));
        assertEquals("ai", result.get("generatedBy"));
        assertEquals("客户要求周五前提交报价单", result.get("summary"));
        assertEquals(1, todos(result).size());
        assertEquals("提交报价单", todos(result).get(0).get("title"));
        assertEquals("2026-12-31", todos(result).get(0).get("dueDate"));
        assertEquals("收到，我们会按时提交报价单。", result.get("reply"));
    }

    @Test
    void fallsBackToRulesWhenLlmFails() {
        when(llmClient.isConfigured()).thenReturn(true);
        when(llmClient.chat(anyList(), any(), any())).thenThrow(new RuntimeException("timeout"));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("mail_id", 104L);
        row.put("mail_title", "会议安排");
        row.put("mail_content", "请明天前确认参会人员名单。");
        jdbc.rows.add(row);

        Map<String, Object> result = service.assist(104L, 5L);

        assertEquals(true, result.get("success"));
        assertEquals("rule", result.get("generatedBy"));
        assertFalse(todos(result).isEmpty());
        assertTrue(String.valueOf(todos(result).get(0).get("title")).contains("确认参会人员名单"));
    }

    @Test
    void reportsMissingMail() {
        Map<String, Object> result = service.assist(999L, 5L);

        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("不存在"));
    }
}
