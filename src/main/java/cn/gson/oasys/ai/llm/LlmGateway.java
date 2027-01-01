package cn.gson.oasys.ai.llm;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import cn.gson.oasys.ai.dao.AiLlmUsageRepository;
import cn.gson.oasys.ai.entity.AiLlmUsage;
import cn.gson.oasys.ai.security.SecretResolver;

/**
 * Model gateway: routes calls across configured OpenAI-compatible providers in
 * priority order, enforces per-provider rate limits and daily token budgets,
 * falls back to the next route when a call fails before streaming any content,
 * and records token usage, cost and latency for the AI usage dashboard.
 */
@Component
@Primary
public class LlmGateway implements LlmClient {

    private static final Logger logger = LoggerFactory.getLogger(LlmGateway.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final ZhipuLlmClient client;
    private final AiLlmUsageRepository usageRepository;

    @Autowired(required = false)
    private Environment environment;

    @Autowired(required = false)
    private SecretResolver secretResolver;

    @Value("${ai.llm.models:${zhipu.model:glm-4-flash}}")
    private String models;

    @Value("${ai.llm.providers:}")
    private String providers;

    @Value("${ai.llm.fallback-enabled:true}")
    private boolean fallbackEnabled;

    private final Map<String, Deque<Long>> rateWindows = new ConcurrentHashMap<>();

    public LlmGateway(ZhipuLlmClient client, AiLlmUsageRepository usageRepository) {
        this.client = client;
        this.usageRepository = usageRepository;
    }

    @Override
    public boolean isConfigured() {
        List<LlmProvider> list = providerList();
        if (list.isEmpty()) {
            return client.isConfigured();
        }
        for (LlmProvider provider : list) {
            if (provider.isConfigured()) {
                return true;
            }
        }
        return false;
    }

    public List<String> candidateModels() {
        List<LlmProvider> list = providerList();
        if (list.isEmpty()) {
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
        List<String> result = new ArrayList<>();
        for (LlmProvider provider : list) {
            if (!provider.isEnabled()) {
                continue;
            }
            for (String model : provider.getModels()) {
                result.add(provider.getId() + "/" + model);
            }
        }
        return result;
    }

    @Override
    public LlmResponse chat(List<Map<String, Object>> messages, List<Map<String, Object>> tools, Consumer<String> onDelta) {
        List<LlmProvider> list = providerList();
        if (list.isEmpty()) {
            return chatLegacy(messages, tools, onDelta);
        }
        List<Route> routes = new ArrayList<>();
        for (LlmProvider provider : list) {
            if (!provider.isEnabled()) {
                continue;
            }
            for (String model : provider.getModels()) {
                routes.add(new Route(provider, model));
            }
        }
        if (routes.isEmpty()) {
            throw new LlmException("没有可用的 AI 模型");
        }
        LlmException lastError = null;
        for (int i = 0; i < routes.size(); i++) {
            Route route = routes.get(i);
            LlmProvider provider = route.provider;
            String model = route.model;
            long start = System.currentTimeMillis();
            if (!provider.isConfigured()) {
                lastError = new LlmException("模型供应商 " + provider.getName() + " 未配置 API Key");
                record(provider.getId(), model, null, 0, false, lastError.getMessage(), 0);
                continue;
            }
            if (rateLimited(provider)) {
                lastError = new LlmException("模型供应商 " + provider.getName() + " 触发限流（" + provider.getRpm() + " 次/分钟）");
                record(provider.getId(), model, null, 0, false, lastError.getMessage(), 0);
                continue;
            }
            if (budgetExceeded(provider)) {
                lastError = new LlmException("模型供应商 " + provider.getName() + " 今日 Token 预算已用完");
                record(provider.getId(), model, null, 0, false, lastError.getMessage(), 0);
                continue;
            }
            AtomicInteger emitted = new AtomicInteger();
            Consumer<String> wrapped = onDelta == null ? null : delta -> {
                emitted.incrementAndGet();
                onDelta.accept(delta);
            };
            try {
                LlmResponse response = client.chat(provider.getBaseUrl(), provider.getApiKey(), model, messages, tools, wrapped);
                markRequest(provider.getId());
                record(provider.getId(), model, response, System.currentTimeMillis() - start, true, null, cost(provider, response));
                return response;
            } catch (LlmException e) {
                record(provider.getId(), model, null, System.currentTimeMillis() - start, false, e.getMessage(), 0);
                lastError = e;
                boolean canFallback = fallbackEnabled && i + 1 < routes.size() && emitted.get() == 0;
                if (!canFallback) {
                    throw e;
                }
                logger.warn("Provider {} model {} failed ({}), falling back to next route", provider.getId(), model, e.getMessage());
            }
        }
        throw lastError == null ? new LlmException("没有可用的 AI 模型") : lastError;
    }

    private LlmResponse chatLegacy(List<Map<String, Object>> messages, List<Map<String, Object>> tools,
            Consumer<String> onDelta) {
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
                record(null, model, response, System.currentTimeMillis() - start, true, null, 0);
                return response;
            } catch (LlmException e) {
                record(null, model, null, System.currentTimeMillis() - start, false, e.getMessage(), 0);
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

    /** Provider status rows for the AI usage dashboard. */
    public List<Map<String, Object>> providerStatus() {
        List<Map<String, Object>> rows = new ArrayList<>();
        List<LlmProvider> list = providerList();
        if (list.isEmpty()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", "zhipu");
            row.put("name", "智谱 GLM");
            row.put("configured", client.isConfigured());
            row.put("enabled", true);
            row.put("models", candidateModels());
            row.put("rpm", 0);
            row.put("dailyTokenBudget", 0);
            row.put("todayTokens", 0);
            row.put("todayCost", 0);
            row.put("costPer1kInput", 0);
            row.put("costPer1kOutput", 0);
            row.put("status", client.isConfigured() ? "ok" : "unconfigured");
            rows.add(row);
            return rows;
        }
        for (LlmProvider provider : list) {
            long todayTokens = 0;
            double todayCost = 0;
            try {
                todayTokens = usageRepository.sumTokensByProviderSince(provider.getId(), startOfToday());
            } catch (Exception ignored) {
                // usage table may not be ready yet
            }
            try {
                todayCost = usageRepository.sumCostByProviderSince(provider.getId(), startOfToday());
            } catch (Exception ignored) {
                // usage table may not be ready yet
            }
            String status;
            if (!provider.isEnabled()) {
                status = "disabled";
            } else if (!provider.isConfigured()) {
                status = "unconfigured";
            } else if (budgetExceeded(provider)) {
                status = "budget_exceeded";
            } else if (rateLimited(provider)) {
                status = "rate_limited";
            } else {
                status = "ok";
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", provider.getId());
            row.put("name", provider.getName());
            row.put("configured", provider.isConfigured());
            row.put("enabled", provider.isEnabled());
            row.put("models", provider.getModels());
            row.put("rpm", provider.getRpm());
            row.put("dailyTokenBudget", provider.getDailyTokenBudget());
            row.put("todayTokens", todayTokens);
            row.put("todayCost", round(todayCost));
            row.put("costPer1kInput", provider.getCostPer1kInput());
            row.put("costPer1kOutput", provider.getCostPer1kOutput());
            row.put("status", status);
            rows.add(row);
        }
        return rows;
    }

    private List<LlmProvider> providerList() {
        if (environment == null || providers == null || providers.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<LlmProvider> list = new ArrayList<>();
        int index = 0;
        for (String raw : providers.split(",")) {
            String id = raw.trim();
            if (id.isEmpty()) {
                continue;
            }
            String prefix = "ai.llm.provider." + id + ".";
            boolean zhipu = "zhipu".equals(id);
            LlmProvider provider = new LlmProvider();
            provider.setId(id);
            provider.setName(environment.getProperty(prefix + "name", id));
            provider.setBaseUrl(environment.getProperty(prefix + "base-url",
                    zhipu ? environment.getProperty("zhipu.api.url", "https://open.bigmodel.cn/api/paas/v4/chat/completions") : ""));
            String rawKey = environment.getProperty(prefix + "api-key",
                    zhipu ? environment.getProperty("zhipu.api.key", "") : "");
            provider.setApiKey(secretResolver == null ? rawKey : secretResolver.resolve(rawKey));
            String modelList = environment.getProperty(prefix + "models",
                    zhipu ? environment.getProperty("zhipu.model", "glm-4-flash") : "");
            List<String> parsedModels = new ArrayList<>();
            for (String part : modelList.split(",")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    parsedModels.add(trimmed);
                }
            }
            provider.setModels(parsedModels);
            provider.setEnabled(Boolean.parseBoolean(environment.getProperty(prefix + "enabled", "true")));
            provider.setRpm(parseInt(environment.getProperty(prefix + "rpm", "0")));
            provider.setDailyTokenBudget(parseLong(environment.getProperty(prefix + "daily-token-budget", "0")));
            provider.setCostPer1kInput(parseDouble(environment.getProperty(prefix + "cost-per-1k-input", "0")));
            provider.setCostPer1kOutput(parseDouble(environment.getProperty(prefix + "cost-per-1k-output", "0")));
            provider.setPriority(parseInt(environment.getProperty(prefix + "priority", String.valueOf(index))));
            list.add(provider);
            index++;
        }
        list.sort(Comparator.comparingInt(LlmProvider::getPriority));
        return list;
    }

    private boolean rateLimited(LlmProvider provider) {
        if (provider.getRpm() <= 0) {
            return false;
        }
        Deque<Long> window = rateWindows.computeIfAbsent(provider.getId(), k -> new ArrayDeque<>());
        synchronized (window) {
            long cutoff = System.currentTimeMillis() - 60000L;
            while (!window.isEmpty() && window.peekFirst() < cutoff) {
                window.pollFirst();
            }
            return window.size() >= provider.getRpm();
        }
    }

    private void markRequest(String providerId) {
        Deque<Long> window = rateWindows.computeIfAbsent(providerId, k -> new ArrayDeque<>());
        synchronized (window) {
            window.addLast(System.currentTimeMillis());
        }
    }

    private boolean budgetExceeded(LlmProvider provider) {
        if (provider.getDailyTokenBudget() <= 0) {
            return false;
        }
        try {
            long used = usageRepository.sumTokensByProviderSince(provider.getId(), startOfToday());
            return used >= provider.getDailyTokenBudget();
        } catch (Exception e) {
            return false;
        }
    }

    private double cost(LlmProvider provider, LlmResponse response) {
        if (response == null) {
            return 0;
        }
        double input = response.getPromptTokens() / 1000.0 * provider.getCostPer1kInput();
        double output = response.getCompletionTokens() / 1000.0 * provider.getCostPer1kOutput();
        return round(input + output);
    }

    private Date startOfToday() {
        return Date.from(LocalDate.now(ZONE).atStartOfDay(ZONE).toInstant());
    }

    private void record(String provider, String model, LlmResponse response, long durationMs, boolean success,
            String error, double cost) {
        try {
            AiLlmUsage usage = new AiLlmUsage();
            usage.setProvider(provider);
            usage.setModel(model);
            usage.setDurationMs((int) durationMs);
            usage.setSuccess(success);
            usage.setError(error == null ? null : (error.length() > 480 ? error.substring(0, 480) : error));
            usage.setCost(cost);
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

    private int parseInt(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private long parseLong(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (Exception e) {
            return 0L;
        }
    }

    private double parseDouble(String value) {
        try {
            return Double.parseDouble(value.trim());
        } catch (Exception e) {
            return 0D;
        }
    }

    private double round(double value) {
        return Math.round(value * 1000000.0) / 1000000.0;
    }

    private static class Route {
        final LlmProvider provider;
        final String model;

        Route(LlmProvider provider, String model) {
            this.provider = provider;
            this.model = model;
        }
    }
}
