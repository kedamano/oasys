package cn.gson.oasys.ai.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.dao.AiToolAuditRepository;
import cn.gson.oasys.ai.entity.AiToolAudit;

class AiToolRegistryTest {

    private AiTool tool(String name, boolean requiresConfirmation, ToolResult result) {
        return new AiTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String label() {
                return "测试工具";
            }

            @Override
            public String description() {
                return "用于测试的工具";
            }

            @Override
            public JSONObject parameters() {
                return OaToolSupport.schema();
            }

            @Override
            public boolean requiresConfirmation() {
                return requiresConfirmation;
            }

            @Override
            public ToolResult execute(ToolContext context, JSONObject arguments) {
                if (result == null) {
                    throw new IllegalStateException("boom");
                }
                return result;
            }
        };
    }

    @Test
    void registersToolsAndBuildsOpenAiDefinitions() {
        AiToolAuditRepository audit = mock(AiToolAuditRepository.class);
        AiToolRegistry registry = new AiToolRegistry(
                Collections.singletonList(tool("get_my_tasks", false, ToolResult.success("ok", null))), audit);

        assertEquals(1, registry.all().size());
        List<Map<String, Object>> defs = registry.definitions();
        assertEquals(1, defs.size());
        assertEquals("function", defs.get(0).get("type"));
        @SuppressWarnings("unchecked")
        Map<String, Object> fn = (Map<String, Object>) defs.get(0).get("function");
        assertEquals("get_my_tasks", fn.get("name"));
        assertEquals("object", ((JSONObject) fn.get("parameters")).getString("type"));
    }

    @Test
    void executesToolAndWritesAudit() {
        AiToolAuditRepository audit = mock(AiToolAuditRepository.class);
        AiToolRegistry registry = new AiToolRegistry(
                Collections.singletonList(tool("get_my_tasks", false, ToolResult.success("找到 2 条", null))), audit);

        ToolResult result = registry.execute("get_my_tasks", new ToolContext(5L, 1L, "小罗"), new JSONObject());

        assertTrue(result.isSuccess());
        assertEquals("找到 2 条", result.getSummary());
        verify(audit).save(any(AiToolAudit.class));
    }

    @Test
    void returnsErrorForUnknownTool() {
        AiToolAuditRepository audit = mock(AiToolAuditRepository.class);
        AiToolRegistry registry = new AiToolRegistry(Collections.emptyList(), audit);

        ToolResult result = registry.execute("missing", new ToolContext(5L, 1L, "小罗"), new JSONObject());

        assertFalse(result.isSuccess());
        assertTrue(result.getError().contains("未知工具"));
    }

    @Test
    void catchesToolExceptionsAndAuditsFailure() {
        AiToolAuditRepository audit = mock(AiToolAuditRepository.class);
        AiToolRegistry registry = new AiToolRegistry(
                Collections.singletonList(tool("broken", false, null)), audit);

        ToolResult result = registry.execute("broken", new ToolContext(5L, 1L, "小罗"), new JSONObject());

        assertFalse(result.isSuccess());
        assertTrue(result.getError().contains("boom"));
        verify(audit).save(any(AiToolAudit.class));
    }
}
