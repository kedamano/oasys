package cn.gson.oasys.ai.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.dao.AiToolAuditRepository;
import cn.gson.oasys.ai.entity.AiToolAudit;
import cn.gson.oasys.ai.service.ToolPermissionService;

class ToolPermissionTest {

    private AiTool tool(String name) {
        return new AiTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String label() {
                return name;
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
            public ToolResult execute(ToolContext context, JSONObject arguments) {
                return ToolResult.success("ok", null);
            }
        };
    }

    @Test
    void filtersDefinitionsAndBlocksDisallowedTools() {
        AiToolAuditRepository audit = mock(AiToolAuditRepository.class);
        ToolPermissionService permissions = mock(ToolPermissionService.class);
        when(permissions.isAllowed(5L, "get_my_tasks")).thenReturn(true);
        when(permissions.isAllowed(5L, "approve_process")).thenReturn(false);

        AiToolRegistry registry = new AiToolRegistry(
                Arrays.asList(tool("get_my_tasks"), tool("approve_process")), audit);
        ReflectionTestUtils.setField(registry, "permissionService", permissions);

        List<Map<String, Object>> defs = registry.definitions(5L);
        assertEquals(1, defs.size());
        @SuppressWarnings("unchecked")
        Map<String, Object> fn = (Map<String, Object>) defs.get(0).get("function");
        assertEquals("get_my_tasks", fn.get("name"));

        ToolResult blocked = registry.execute("approve_process", new ToolContext(5L, 1L, "小罗", 5L), new JSONObject());
        assertFalse(blocked.isSuccess());
        assertTrue(blocked.getError().contains("无权"));
        verify(audit).save(any(AiToolAudit.class));

        ToolResult allowed = registry.execute("get_my_tasks", new ToolContext(5L, 1L, "小罗", 5L), new JSONObject());
        assertTrue(allowed.isSuccess());
    }
}
