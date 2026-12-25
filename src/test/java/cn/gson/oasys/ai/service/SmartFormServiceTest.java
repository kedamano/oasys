package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.User;

class SmartFormServiceTest {

    private LlmClient llmClient;
    private UserDao userDao;
    private SmartFormService service;

    @BeforeEach
    void setUp() {
        llmClient = mock(LlmClient.class);
        userDao = mock(UserDao.class);
        service = new SmartFormService();
        ReflectionTestUtils.setField(service, "llmClient", llmClient);
        ReflectionTestUtils.setField(service, "userDao", userDao);

        User user = new User();
        user.setUserId(5L);
        user.setUserName("soli");
        user.setRealName("小罗");
        when(userDao.findById(5L)).thenReturn(Optional.of(user));
        when(llmClient.isConfigured()).thenReturn(false);
    }

    @Test
    void extractsExpenseFieldsWithRules() {
        Map<String, Object> result = service.extract(5L, "2026-12-20 打车去客户现场，花费 128 元，事由是客户拜访", "auto");

        assertEquals("expense", result.get("type"));
        assertEquals("rule", result.get("generatedBy"));
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) result.get("fields");
        assertEquals(128.0, fields.get("amount"));
        assertEquals("打车费报销", fields.get("title"));
        assertEquals("客户拜访", fields.get("reason"));
        assertEquals("现金", fields.get("expense_type"));
        assertEquals(1, fields.get("invoices"));
        assertTrue(((List<?>) result.get("missing")).isEmpty());
    }

    @Test
    void extractsHalfDayLeaveWithRelativeDate() {
        Map<String, Object> result = service.extract(5L, "帮我请明天上午的假，事由是个人事务", "auto");

        assertEquals("leave", result.get("type"));
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) result.get("fields");
        assertEquals("事假", fields.get("leave_type"));
        assertEquals(0.5, fields.get("days"));
        assertEquals("个人事务", fields.get("reason"));
        String start = String.valueOf(fields.get("start_time"));
        String end = String.valueOf(fields.get("end_time"));
        assertTrue(start.endsWith("09:00"));
        assertTrue(end.endsWith("12:00"));
    }

    @Test
    void extractsTaskWithDueDateAndAssignee() {
        Map<String, Object> result = service.extract(5L, "帮我创建任务：整理报销制度，截止 2026-12-30", "auto");

        assertEquals("task", result.get("type"));
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) result.get("fields");
        assertTrue(String.valueOf(fields.get("title")).contains("整理报销制度"));
        assertEquals("2026-12-30", fields.get("due_date"));
        assertEquals(List.of("soli"), fields.get("assignees"));
        assertEquals("公事", fields.get("type"));
    }

    @Test
    void llmFieldsOverrideRuleFields() {
        when(llmClient.isConfigured()).thenReturn(true);
        String json = "{\"title\":\"差旅报销\",\"amount\":888,\"reason\":\"出差两天\",\"expense_type\":\"银行卡\"}";
        when(llmClient.chat(anyList(), any(), any())).thenReturn(new LlmResponse(json, Collections.emptyList(), "stop"));

        Map<String, Object> result = service.extract(5L, "报销出差费用 888 元", "expense");

        assertEquals("ai", result.get("generatedBy"));
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) result.get("fields");
        assertEquals("差旅报销", fields.get("title"));
        assertEquals(888, ((Number) fields.get("amount")).intValue());
        assertEquals("银行卡", fields.get("expense_type"));
    }

    @Test
    void reportsMissingRequiredFields() {
        Map<String, Object> result = service.extract(5L, "帮我报销", "expense");

        @SuppressWarnings("unchecked")
        List<String> missing = (List<String>) result.get("missing");
        assertTrue(missing.contains("amount"));
        assertFalse(missing.contains("title"));
    }

    @Test
    void detectsRequestTypeFromText() {
        assertEquals("leave", service.detectType("我明天要请年假"));
        assertEquals("expense", service.detectType("报销打车费 50 元"));
        assertEquals("schedule", service.detectType("安排明天下午 3 点开会"));
        assertEquals("task", service.detectType("创建一个任务跟进合同"));
    }
}
