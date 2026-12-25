package cn.gson.oasys.ai.llm;

import java.util.ArrayList;
import java.util.List;

public class LlmResponse {

    private final String content;
    private final List<LlmToolCall> toolCalls;
    private final String finishReason;
    private final int promptTokens;
    private final int completionTokens;
    private final int totalTokens;

    public LlmResponse(String content, List<LlmToolCall> toolCalls, String finishReason) {
        this(content, toolCalls, finishReason, 0, 0, 0);
    }

    public LlmResponse(String content, List<LlmToolCall> toolCalls, String finishReason,
            int promptTokens, int completionTokens, int totalTokens) {
        this.content = content == null ? "" : content;
        this.toolCalls = toolCalls == null ? new ArrayList<>() : toolCalls;
        this.finishReason = finishReason;
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
        this.totalTokens = totalTokens;
    }

    public String getContent() {
        return content;
    }

    public List<LlmToolCall> getToolCalls() {
        return toolCalls;
    }

    public boolean hasToolCalls() {
        return !toolCalls.isEmpty();
    }

    public String getFinishReason() {
        return finishReason;
    }

    public int getPromptTokens() {
        return promptTokens;
    }

    public int getCompletionTokens() {
        return completionTokens;
    }

    public int getTotalTokens() {
        return totalTokens;
    }
}
