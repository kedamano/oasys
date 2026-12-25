package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;

class InsightsServiceTest {

    private JdbcTemplate jdbcTemplate;
    private LlmClient llmClient;
    private InsightsService service;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        llmClient = mock(LlmClient.class);
        service = new InsightsService();
        ReflectionTestUtils.setField(service, "jdbcTemplate", jdbcTemplate);
        ReflectionTestUtils.setField(service, "llmClient", llmClient);

        when(jdbcTemplate.queryForObject(anyString(), eq(Number.class))).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            if (sql.contains("SUM(all_money)")) {
                return 12345.5;
            }
            if (sql.contains("status_id = 23")) {
                return 6;
            }
            return 10;
        });
        when(jdbcTemplate.queryForList(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            if (sql.contains("dept_name AS label") && sql.contains("aoa_bursement")) {
                return List.of(
                        Map.of("label", "财务部", "value", 5000.0),
                        Map.of("label", "技术部", "value", 3000.0));
            }
            if (sql.contains("type_name AS label")) {
                return List.of(Map.of("label", "费用报销", "value", 6), Map.of("label", "请假申请", "value", 2));
            }
            if (sql.contains("processId")) {
                return List.of(Map.of("processId", 3, "title", "车费", "type", "费用报销", "status", "未处理",
                        "applicant", "盛如思", "applyTime", "2026-12-20 10:00"));
            }
            return List.of(Map.of("label", "其他", "value", 1));
        });
        when(llmClient.isConfigured()).thenReturn(false);
    }

    @Test
    void overviewReturnsKpisAndCharts() {
        Map<String, Object> overview = service.overview(5L);

        @SuppressWarnings("unchecked")
        Map<String, Object> kpis = (Map<String, Object>) overview.get("kpis");
        assertEquals(10, kpis.get("totalProcesses"));
        assertEquals(6, kpis.get("pendingProcesses"));
        assertEquals(12345.5, kpis.get("totalExpense"));

        @SuppressWarnings("unchecked")
        Map<String, Object> charts = (Map<String, Object>) overview.get("charts");
        assertTrue(charts.containsKey("expenseByDept"));
        assertTrue(charts.containsKey("processByType"));
        assertTrue(charts.containsKey("taskByStatus"));
        assertTrue(charts.containsKey("attendanceByStatus"));
    }

    @Test
    void askExpenseRankingUsesRuleSummary() {
        Map<String, Object> answer = service.ask(5L, "本月各部门报销金额排行");

        assertEquals("expense", answer.get("intent"));
        assertEquals("各部门报销金额", answer.get("title"));
        assertEquals("rule", answer.get("generatedBy"));
        String summary = String.valueOf(answer.get("summary"));
        assertTrue(summary.contains("财务部"));
        assertTrue(summary.contains("5000"));
        @SuppressWarnings("unchecked")
        Map<String, Object> chart = (Map<String, Object>) answer.get("chart");
        assertEquals("元", chart.get("unit"));
        assertEquals(2, ((List<?>) chart.get("items")).size());
    }

    @Test
    void askUsesLlmNarrativeWhenConfigured() {
        when(llmClient.isConfigured()).thenReturn(true);
        when(llmClient.chat(anyList(), any(), any()))
                .thenReturn(new LlmResponse("财务部报销金额最高，为 5000 元。", Collections.emptyList(), "stop"));

        Map<String, Object> answer = service.ask(5L, "各部门报销金额");

        assertEquals("ai", answer.get("generatedBy"));
        assertEquals("财务部报销金额最高，为 5000 元。", answer.get("summary"));
    }

    @Test
    void detectsIntentFromQuestion() {
        assertEquals("task", service.ask(5L, "任务完成情况").get("intent"));
        assertEquals("attendance", service.ask(5L, "考勤统计").get("intent"));
        assertEquals("dept", service.ask(5L, "各部门人数").get("intent"));
        assertEquals("process", service.ask(5L, "流程状态分布").get("intent"));
        assertEquals("expense", service.ask(5L, "每月报销金额趋势").get("intent"));
    }
}
