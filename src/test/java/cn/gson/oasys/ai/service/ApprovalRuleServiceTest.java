package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;

class ApprovalRuleServiceTest {

    private LlmClient llmClient;
    private ApprovalRuleService service;

    @BeforeEach
    void setUp() {
        llmClient = mock(LlmClient.class);
        service = new ApprovalRuleService();
        ReflectionTestUtils.setField(service, "llmClient", llmClient);
    }

    @Test
    void parsesAmountRuleFromNaturalLanguage() {
        when(llmClient.isConfigured()).thenReturn(false);
        Map<String, Object> result = service.suggestRule("500元以下的费用报销自动批准");
        assertEquals(true, result.get("success"));
        assertEquals("rule", result.get("generatedBy"));
        @SuppressWarnings("unchecked")
        Map<String, Object> rule = (Map<String, Object>) result.get("rule");
        assertEquals("费用报销", rule.get("typeName"));
        assertEquals("amount", rule.get("conditionField"));
        assertEquals("<=", rule.get("operator"));
        assertEquals("500", rule.get("conditionValue"));
    }

    @Test
    void parsesDaysRuleFromNaturalLanguage() {
        when(llmClient.isConfigured()).thenReturn(false);
        Map<String, Object> result = service.suggestRule("请假1天以内自动批准");
        @SuppressWarnings("unchecked")
        Map<String, Object> rule = (Map<String, Object>) result.get("rule");
        assertEquals("请假申请", rule.get("typeName"));
        assertEquals("days", rule.get("conditionField"));
        assertEquals("<=", rule.get("operator"));
        assertEquals("1", rule.get("conditionValue"));
    }

    @Test
    void parsesTitleContainsRule() {
        when(llmClient.isConfigured()).thenReturn(false);
        Map<String, Object> result = service.suggestRule("标题包含采购的申请自动批准");
        @SuppressWarnings("unchecked")
        Map<String, Object> rule = (Map<String, Object>) result.get("rule");
        assertEquals("title", rule.get("conditionField"));
        assertEquals("contains", rule.get("operator"));
        assertEquals("采购的申请自动批准", rule.get("conditionValue"));
    }

    @Test
    void returnsFailureWhenNoConditionFound() {
        when(llmClient.isConfigured()).thenReturn(false);
        Map<String, Object> result = service.suggestRule("帮我自动批准所有申请");
        assertEquals(false, result.get("success"));
        assertTrue(result.get("message") != null);
    }

    @Test
    void usesLlmRuleWhenAvailable() {
        when(llmClient.isConfigured()).thenReturn(true);
        String json = "{\"name\":\"小额报销自动批准\",\"typeName\":\"费用报销\",\"conditionField\":\"amount\","
                + "\"operator\":\"<=\",\"conditionValue\":\"300\",\"advice\":\"小额报销自动批准\"}";
        when(llmClient.chat(anyList(), any(), any())).thenReturn(new LlmResponse(json, Collections.emptyList(), "stop"));
        Map<String, Object> result = service.suggestRule("300 元以内的报销直接通过");
        assertEquals(true, result.get("success"));
        assertEquals("ai", result.get("generatedBy"));
        @SuppressWarnings("unchecked")
        Map<String, Object> rule = (Map<String, Object>) result.get("rule");
        assertEquals("小额报销自动批准", rule.get("name"));
        assertEquals("300", rule.get("conditionValue"));
        assertFalse(String.valueOf(rule.get("advice")).isEmpty());
    }
}
