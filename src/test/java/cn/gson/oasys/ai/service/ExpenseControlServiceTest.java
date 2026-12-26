package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

class ExpenseControlServiceTest {

    private JdbcTemplate jdbc;
    private ExpenseControlService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        service = new ExpenseControlService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
    }

    private List<Map<String, Object>> policies() {
        List<Map<String, Object>> list = new ArrayList<>();
        Map<String, Object> p1 = new LinkedHashMap<>();
        p1.put("id", 1L);
        p1.put("name", "单笔报销上限");
        p1.put("category", null);
        p1.put("limit_amount", 5000.0);
        p1.put("period", "single");
        list.add(p1);
        Map<String, Object> p2 = new LinkedHashMap<>();
        p2.put("id", 2L);
        p2.put("name", "业务招待费单笔上限");
        p2.put("category", "业务招待");
        p2.put("limit_amount", 2000.0);
        p2.put("period", "single");
        list.add(p2);
        return list;
    }

    @Test
    void parsesInvoiceText() {
        String text = "增值税电子普通发票\n发票代码：031002300111\n发票号码：12345678\n开票日期：2026年12月20日\n"
                + "购买方名称：星辰科技有限公司\n销售方名称：锦江之星酒店\n货物或应税劳务名称：差旅住宿\n价税合计（小写）：¥580.00";
        Map<String, Object> parsed = service.parseInvoiceText(text);
        assertEquals("12345678", parsed.get("invoiceNo"));
        assertEquals("031002300111", parsed.get("invoiceCode"));
        assertEquals(580.0, (Double) parsed.get("amount"), 0.001);
        assertEquals("2026-12-20", parsed.get("invoiceDate"));
        assertEquals("锦江之星酒店", parsed.get("seller"));
        assertEquals("星辰科技有限公司", parsed.get("buyer"));
        assertEquals("差旅住宿", parsed.get("category"));
    }

    @Test
    void flagsSingleLimitAndRoundAmount() {
        when(jdbc.queryForList(contains("ai_expense_policy"))).thenReturn(policies());
        when(jdbc.queryForList(contains("ai_invoice"), (Object) any())).thenReturn(Collections.emptyList());
        Map<String, Object> result = service.checkExpense(5L, 6000.0, "其他", Collections.emptyList(), null);
        assertEquals("高风险", result.get("level"));
        assertEquals(false, result.get("passed"));
        List<?> violations = (List<?>) result.get("violations");
        assertEquals(2, violations.size());
    }

    @Test
    void flagsCategoryLimit() {
        when(jdbc.queryForList(contains("ai_expense_policy"))).thenReturn(policies());
        when(jdbc.queryForList(contains("ai_invoice"), (Object) any())).thenReturn(Collections.emptyList());
        Map<String, Object> result = service.checkExpense(5L, 2500.0, "业务招待", Collections.emptyList(), null);
        assertEquals("高风险", result.get("level"));
        List<?> violations = (List<?>) result.get("violations");
        assertEquals(1, violations.size());
        assertTrue(String.valueOf(((Map<?, ?>) violations.get(0)).get("message")).contains("业务招待费单笔上限"));
    }

    @Test
    void flagsDuplicateInvoice() {
        when(jdbc.queryForList(contains("ai_expense_policy"))).thenReturn(policies());
        Map<String, Object> existing = new LinkedHashMap<>();
        existing.put("id", 7L);
        existing.put("process_id", 99L);
        when(jdbc.queryForList(contains("ai_invoice"), (Object) any())).thenReturn(Collections.singletonList(existing));
        Map<String, Object> result = service.checkExpense(5L, 500.0, "其他", Collections.singletonList("12345678"), 12L);
        assertEquals("高风险", result.get("level"));
        List<?> violations = (List<?>) result.get("violations");
        assertEquals(1, violations.size());
        assertTrue(String.valueOf(((Map<?, ?>) violations.get(0)).get("rule")).contains("重复发票"));
    }

    @Test
    void flagsSequentialInvoices() {
        when(jdbc.queryForList(contains("ai_expense_policy"))).thenReturn(policies());
        when(jdbc.queryForList(contains("ai_invoice"), (Object) any())).thenReturn(Collections.emptyList());
        Map<String, Object> result = service.checkExpense(5L, 500.0, "其他", Arrays.asList("12345678", "12345679"), null);
        assertEquals("中风险", result.get("level"));
        List<?> violations = (List<?>) result.get("violations");
        assertEquals(1, violations.size());
        assertTrue(String.valueOf(((Map<?, ?>) violations.get(0)).get("rule")).contains("连号发票"));
    }

    @Test
    void passesCleanExpense() {
        when(jdbc.queryForList(contains("ai_expense_policy"))).thenReturn(policies());
        when(jdbc.queryForList(contains("ai_invoice"), (Object) any())).thenReturn(Collections.emptyList());
        Map<String, Object> result = service.checkExpense(5L, 580.5, "差旅住宿", Collections.singletonList("12345678"), null);
        assertEquals("通过", result.get("level"));
        assertEquals(true, result.get("passed"));
        assertFalse(((List<?>) result.get("violations")).iterator().hasNext());
    }
}
