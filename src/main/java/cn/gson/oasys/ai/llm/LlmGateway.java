package cn.gson.oasys.ai.llm;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import cn.gson.oasys.ai.dao.AiLlmUsageRepository;
import cn.gson.oasys.ai.entity.AiLlmUsage;

/**
 * Model gateway: routes calls to the configured models in order, falls back to
 * the next model when the primary fails before streaming any content, and
 * records token usage and latency for the AI usage dashboard.
 */
@Component
@Primary
public class LlmGateway implements LlmClient {

    private static final Logger logger = LoggerFactory.getLogger(LlmGateway.class);

    private final ZhipuLlmClient client;
    private final AiLlmUsageRepository usageRepository;

    @Value("${ai.llm.models:${zhipu.model:glm-4-flash}}")
    private String models;

    @Value("${ai.llm.fallback-enabled:true}")
    private boolean fallbackEnabled;

    public LlmGateway(ZhipuLlmClient client, AiLlmUsageRepository usageRepository) {
        this.client = client;
        this.usageRepository = usageRepository;
    }

    @Override
    public boolean isConfigured() {
        return client.isConfigured();
    }

    public List<String> candidateModels() {
        Set<String> candidates = new LinkedHashSet<>();
        if (models != null) {
            for (String part : models.split(",")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    candidates.add(trimmed);
                }
            }
        }
        if (candidates.isEmpty()) {
            candidates.add(client.getDefaultModel());
        }
        return new ArrayList<>(candidates);
    }

    @Override
    public LlmResponse chat(List<Map<String, Object>> messages, List<Map<String, Object>> tools, Consumer<String> onDelta) {
        List<String> candidates = candidateModels();
        LlmException lastError = null;
        for (int i = 0; i < candidates.size(); i++) {
            String model = candidates.get(i);
            long start = System.currentTimeMillis();
            AtomicInteger emitted = new AtomicInteger();
            Consumer<String> wrapped = onDelta == null ? null : delta -> {
                emitted.incrementAndGet();
                onDelta.accept(delta);
            };
            try {
                LlmResponse response = client.chat(model, messages, tools, wrapped);
                record(model, response, System.currentTimeMillis() - start, true, null);
                return response;
            } catch (LlmException e) {
                record(model, null, System.currentTimeMillis() - start, false, e.getMessage());
                lastError = e;
                boolean canFallback = fallbackEnabled && i + 1 < candidates.size() && emitted.get() == 0;
                if (!canFallback) {
                    throw e;
                }
                logger.warn("Model {} failed ({}), falling back to {}", model, e.getMessage(), candidates.get(i + 1));
            }
        }
        throw lastError == null ? new LlmException("没有可用的 AI 模型") : lastError;
    }

    private void record(String model, LlmResponse response, long durationMs, boolean success, String error) {
        try {
            AiLlmUsage usage = new AiLlmUsage();
            usage.setModel(model);
            usage.setDurationMs((int) durationMs);
            usage.setSuccess(success);
            usage.setError(error == null ? null : (error.length() > 480 ? error.substring(0, 480) : error));
            usage.setCreatedAt(new Date());
            if (response != null) {
                int prompt = response.getPromptTokens();
                int completion = response.getCompletionTokens();
                int total = response.getTotalTokens();
                if (total <= 0) {
                    completion = estimateTokens(response.getContent());
                    total = prompt + completion;
                }
                usage.setPromptTokens(prompt);
                usage.setCompletionTokens(completion);
                usage.setTotalTokens(total);
            } else {
                usage.setPromptTokens(0);
                usage.setCompletionTokens(0);
                usage.setTotalTokens(0);
            }
            usageRepository.save(usage);
        } catch (Exception e) {
            logger.warn("Failed to record LLM usage: {}", e.getMessage());
        }
    }

    private int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        return Math.max(1, text.length() / 2);
    }
}
