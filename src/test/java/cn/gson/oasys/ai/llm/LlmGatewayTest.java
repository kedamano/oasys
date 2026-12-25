package cn.gson.oasys.ai.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.dao.AiLlmUsageRepository;
import cn.gson.oasys.ai.entity.AiLlmUsage;

class LlmGatewayTest {

    private ZhipuLlmClient client;
    private AiLlmUsageRepository usageRepository;
    private LlmGateway gateway;

    @BeforeEach
    void setUp() {
        client = mock(ZhipuLlmClient.class);
        usageRepository = mock(AiLlmUsageRepository.class);
        gateway = new LlmGateway(client, usageRepository);
        ReflectionTestUtils.setField(gateway, "models", "glm-4-flash,glm-4-plus");
        ReflectionTestUtils.setField(gateway, "fallbackEnabled", true);
        when(client.getDefaultModel()).thenReturn("glm-4-flash");
        when(client.isConfigured()).thenReturn(true);
    }

    @Test
    void fallsBackToNextModelWhenPrimaryFails() {
        when(client.chat(eq("glm-4-flash"), anyList(), any(), any())).thenThrow(new LlmException("timeout"));
        LlmResponse expected = new LlmResponse("ok", Collections.emptyList(), "stop", 10, 5, 15);
        when(client.chat(eq("glm-4-plus"), anyList(), any(), any())).thenReturn(expected);

        LlmResponse response = gateway.chat(List.of(Map.of("role", "user", "content", "hi")), null, null);

        assertEquals("ok", response.getContent());
        assertEquals(15, response.getTotalTokens());
        verify(usageRepository, times(2)).save(any(AiLlmUsage.class));
    }

    @Test
    void doesNotFallbackAfterStreamingStarted() {
        when(client.chat(eq("glm-4-flash"), anyList(), any(), any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            java.util.function.Consumer<String> onDelta = invocation.getArgument(3);
            if (onDelta != null) {
                onDelta.accept("partial");
            }
            throw new LlmException("connection reset");
        });

        assertThrows(LlmException.class,
                () -> gateway.chat(List.of(Map.of("role", "user", "content", "hi")), null, delta -> {
                }));
        verify(usageRepository, times(1)).save(any(AiLlmUsage.class));
    }

    @Test
    void parsesCandidateModelsAndDeduplicates() {
        ReflectionTestUtils.setField(gateway, "models", " glm-4-flash , glm-4-plus , glm-4-flash ");
        assertEquals(List.of("glm-4-flash", "glm-4-plus"), gateway.candidateModels());
    }

    @Test
    void recordsEstimatedTokensWhenUsageMissing() {
        when(client.chat(eq("glm-4-flash"), anyList(), any(), any()))
                .thenReturn(new LlmResponse("hello world", Collections.emptyList(), "stop"));

        gateway.chat(List.of(Map.of("role", "user", "content", "hi")), null, null);

        org.mockito.ArgumentCaptor<AiLlmUsage> captor = org.mockito.ArgumentCaptor.forClass(AiLlmUsage.class);
        verify(usageRepository).save(captor.capture());
        AiLlmUsage usage = captor.getValue();
        assertEquals("glm-4-flash", usage.getModel());
        assertEquals(true, usage.getSuccess());
        assertEquals(5, usage.getTotalTokens());
    }
}
