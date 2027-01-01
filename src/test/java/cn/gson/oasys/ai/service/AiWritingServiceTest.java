package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.llm.LlmClient;

class AiWritingServiceTest {

    private AiWritingService service;

    @BeforeEach
    void setUp() {
        service = new AiWritingService();
        LlmClient llmClient = mock(LlmClient.class);
        when(llmClient.isConfigured()).thenReturn(false);
        ReflectionTestUtils.setField(service, "llmClient", llmClient);
        ReflectionTestUtils.setField(service, "promptService", null);
    }

    @Test
    void noteSceneFallsBackToBulletList() {
        Map<String, Object> result = service.write("note", "今天联系客户确认需求\n\n明天准备周会材料", "简洁", "便签标题：今日待办");
        assertEquals(Boolean.TRUE, result.get("success"));
        assertEquals("note", result.get("scene"));
        assertEquals("便签整理", result.get("sceneLabel"));
        assertEquals("rule", result.get("generatedBy"));
        String text = String.valueOf(result.get("text"));
        assertTrue(text.startsWith("便签要点\n"));
        assertTrue(text.contains("- 今天联系客户确认需求"));
        assertTrue(text.contains("- 明天准备周会材料"));
        assertEquals(4, text.split("\n").length);
    }

    @Test
    void noteSceneHandlesEmptyPrompt() {
        Map<String, Object> result = service.write("note", "   ", "简洁", "");
        assertEquals("便签整理", result.get("sceneLabel"));
        assertEquals("rule", result.get("generatedBy"));
        assertTrue(String.valueOf(result.get("text")).contains("请补充具体内容"));
    }
}
