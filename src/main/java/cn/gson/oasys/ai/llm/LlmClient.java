package cn.gson.oasys.ai.llm;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public interface LlmClient {

    boolean isConfigured();

    /**
     * Calls the model with OpenAI-compatible messages and optional tool definitions.
     * Content deltas are forwarded to onDelta as they arrive.
     */
    LlmResponse chat(List<Map<String, Object>> messages, List<Map<String, Object>> tools, Consumer<String> onDelta);
}
