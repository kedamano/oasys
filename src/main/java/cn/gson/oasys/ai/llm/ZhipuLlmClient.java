package cn.gson.oasys.ai.llm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.security.SecretResolver;

/**
 * OpenAI-compatible streaming client for Zhipu GLM models.
 */
@Component
public class ZhipuLlmClient implements LlmClient {

    private static final Logger logger = LoggerFactory.getLogger(ZhipuLlmClient.class);

    @Value("${zhipu.api.key:}")
    private String apiKey;

    @Autowired(required = false)
    private SecretResolver secretResolver;

    @Value("${zhipu.api.url:https://open.bigmodel.cn/api/paas/v4/chat/completions}")
    private String apiUrl;

    @Value("${zhipu.model:glm-4-flash}")
    private String model;

    @Value("${ai.llm.connect-timeout-ms:10000}")
    private int connectTimeoutMs;

    @Value("${ai.llm.read-timeout-ms:120000}")
    private int readTimeoutMs;

    @Override
    public boolean isConfigured() {
        String key = resolvedApiKey();
        return key != null && !key.trim().isEmpty();
    }

    public String getDefaultModel() {
        return model;
    }

    @Override
    public LlmResponse chat(List<Map<String, Object>> messages, List<Map<String, Object>> tools, Consumer<String> onDelta) {
        return chat(model, messages, tools, onDelta);
    }

    public LlmResponse chat(String modelName, List<Map<String, Object>> messages, List<Map<String, Object>> tools,
            Consumer<String> onDelta) {
        String key = resolvedApiKey();
        if (key == null || key.trim().isEmpty()) {
            throw new LlmException("AI 服务未配置，请设置环境变量 ZHIPU_API_KEY 后重启应用");
        }
        return chat(apiUrl, key, modelName, messages, tools, onDelta);
    }

    private String resolvedApiKey() {
        if (secretResolver == null) {
            return apiKey;
        }
        return secretResolver.resolve(apiKey);
    }

    public LlmResponse chat(String baseUrl, String key, String modelName, List<Map<String, Object>> messages,
            List<Map<String, Object>> tools, Consumer<String> onDelta) {
        if (key == null || key.trim().isEmpty()) {
            throw new LlmException("AI 服务未配置，请设置 API Key 后重启应用");
        }
        if (baseUrl == null || baseUrl.trim().isEmpty()) {
            throw new LlmException("AI 服务地址未配置");
        }
        String targetModel = modelName == null || modelName.trim().isEmpty() ? model : modelName.trim();
        JSONObject body = new JSONObject(true);
        body.put("model", targetModel);
        body.put("messages", messages);
        body.put("stream", true);
        body.put("temperature", 0.3);
        body.put("max_tokens", 2048);
        if (tools != null && !tools.isEmpty()) {
            body.put("tools", tools);
            body.put("tool_choice", "auto");
        }

        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(baseUrl.trim()).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(connectTimeoutMs);
            conn.setReadTimeout(readTimeoutMs);
            conn.setDoOutput(true);
            conn.setRequestProperty("Authorization", "Bearer " + key.trim());
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "text/event-stream");

            byte[] payload = JSON.toJSONString(body).getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(payload);
            }

            int status = conn.getResponseCode();
            if (status >= 400) {
                String error = readAll(conn.getErrorStream());
                throw new LlmException("AI 服务返回错误(" + status + "): " + extractError(error));
            }

            return parseStream(conn.getInputStream(), onDelta);
        } catch (LlmException e) {
            throw e;
        } catch (IOException e) {
            logger.error("Failed to call LLM endpoint {}", baseUrl, e);
            throw new LlmException("调用 AI 服务失败: " + e.getMessage(), e);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private LlmResponse parseStream(InputStream inputStream, Consumer<String> onDelta) throws IOException {
        StringBuilder content = new StringBuilder();
        StringBuilder raw = new StringBuilder();
        Map<Integer, ToolAccumulator> toolAccs = new TreeMap<>();
        String finishReason = null;
        boolean sawData = false;
        int promptTokens = 0;
        int completionTokens = 0;
        int totalTokens = 0;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                if (trimmed.startsWith("data:")) {
                    sawData = true;
                    String data = trimmed.substring(5).trim();
                    if ("[DONE]".equals(data)) {
                        break;
                    }
                    JSONObject chunk = JSON.parseObject(data);
                    JSONObject usage = chunk.getJSONObject("usage");
                    if (usage != null) {
                        promptTokens = usage.getIntValue("prompt_tokens");
                        completionTokens = usage.getIntValue("completion_tokens");
                        totalTokens = usage.getIntValue("total_tokens");
                    }
                    JSONArray choices = chunk.getJSONArray("choices");
                    if (choices == null || choices.isEmpty()) {
                        continue;
                    }
                    JSONObject choice = choices.getJSONObject(0);
                    if (choice.getString("finish_reason") != null) {
                        finishReason = choice.getString("finish_reason");
                    }
                    JSONObject delta = choice.getJSONObject("delta");
                    if (delta == null) {
                        continue;
                    }
                    String piece = delta.getString("content");
                    if (piece != null && !piece.isEmpty()) {
                        content.append(piece);
                        if (onDelta != null) {
                            onDelta.accept(piece);
                        }
                    }
                    JSONArray toolCalls = delta.getJSONArray("tool_calls");
                    if (toolCalls != null) {
                        for (int i = 0; i < toolCalls.size(); i++) {
                            JSONObject tc = toolCalls.getJSONObject(i);
                            int index = tc.containsKey("index") ? tc.getIntValue("index") : i;
                            ToolAccumulator acc = toolAccs.computeIfAbsent(index, k -> new ToolAccumulator());
                            if (tc.getString("id") != null) {
                                acc.id = tc.getString("id");
                            }
                            JSONObject fn = tc.getJSONObject("function");
                            if (fn != null) {
                                if (fn.getString("name") != null && (acc.name == null || acc.name.isEmpty())) {
                                    acc.name = fn.getString("name");
                                }
                                if (fn.getString("arguments") != null) {
                                    acc.arguments.append(fn.getString("arguments"));
                                }
                            }
                        }
                    }
                } else {
                    raw.append(trimmed);
                }
            }
        }

        if (!sawData && raw.length() > 0) {
            return parseNonStream(raw.toString(), onDelta);
        }

        List<LlmToolCall> calls = new ArrayList<>();
        for (Map.Entry<Integer, ToolAccumulator> entry : toolAccs.entrySet()) {
            ToolAccumulator acc = entry.getValue();
            if (acc.name == null || acc.name.isEmpty()) {
                continue;
            }
            String id = acc.id == null || acc.id.isEmpty() ? "call_" + entry.getKey() + "_" + System.currentTimeMillis() : acc.id;
            calls.add(new LlmToolCall(id, acc.name, acc.arguments.toString()));
        }
        return new LlmResponse(content.toString(), calls, finishReason, promptTokens, completionTokens, totalTokens);
    }

    private LlmResponse parseNonStream(String raw, Consumer<String> onDelta) {
        JSONObject json = JSON.parseObject(raw);
        JSONObject usage = json.getJSONObject("usage");
        int promptTokens = usage == null ? 0 : usage.getIntValue("prompt_tokens");
        int completionTokens = usage == null ? 0 : usage.getIntValue("completion_tokens");
        int totalTokens = usage == null ? 0 : usage.getIntValue("total_tokens");
        JSONArray choices = json.getJSONArray("choices");
        if (choices == null || choices.isEmpty()) {
            return new LlmResponse("", new ArrayList<>(), null, promptTokens, completionTokens, totalTokens);
        }
        JSONObject choice = choices.getJSONObject(0);
        JSONObject message = choice.getJSONObject("message");
        String content = message == null ? "" : message.getString("content");
        if (content != null && !content.isEmpty() && onDelta != null) {
            onDelta.accept(content);
        }
        List<LlmToolCall> calls = new ArrayList<>();
        if (message != null) {
            JSONArray toolCalls = message.getJSONArray("tool_calls");
            if (toolCalls != null) {
                for (int i = 0; i < toolCalls.size(); i++) {
                    JSONObject tc = toolCalls.getJSONObject(i);
                    JSONObject fn = tc.getJSONObject("function");
                    if (fn != null) {
                        calls.add(new LlmToolCall(tc.getString("id"), fn.getString("name"), fn.getString("arguments")));
                    }
                }
            }
        }
        return new LlmResponse(content, calls, choice.getString("finish_reason"), promptTokens, completionTokens, totalTokens);
    }

    private String readAll(InputStream stream) {
        if (stream == null) {
            return "";
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
            return sb.toString();
        } catch (IOException e) {
            return "";
        }
    }

    private String extractError(String body) {
        try {
            JSONObject json = JSON.parseObject(body);
            JSONObject error = json.getJSONObject("error");
            if (error != null && error.getString("message") != null) {
                return error.getString("message");
            }
        } catch (Exception ignored) {
            // fall through
        }
        return body == null || body.isEmpty() ? "未知错误" : body;
    }

    private static class ToolAccumulator {
        String id;
        String name;
        final StringBuilder arguments = new StringBuilder();
    }
}
