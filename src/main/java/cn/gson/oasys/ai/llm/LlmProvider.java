package cn.gson.oasys.ai.llm;

import java.util.ArrayList;
import java.util.List;

/**
 * One OpenAI-compatible model provider configured through application.properties.
 */
public class LlmProvider {

    private String id;
    private String name;
    private String baseUrl;
    private String apiKey;
    private List<String> models = new ArrayList<>();
    private boolean enabled = true;
    private int rpm;
    private long dailyTokenBudget;
    private double costPer1kInput;
    private double costPer1kOutput;
    private int priority;

    public boolean isConfigured() {
        return enabled && apiKey != null && !apiKey.trim().isEmpty() && baseUrl != null && !baseUrl.trim().isEmpty();
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public List<String> getModels() {
        return models;
    }

    public void setModels(List<String> models) {
        this.models = models;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getRpm() {
        return rpm;
    }

    public void setRpm(int rpm) {
        this.rpm = rpm;
    }

    public long getDailyTokenBudget() {
        return dailyTokenBudget;
    }

    public void setDailyTokenBudget(long dailyTokenBudget) {
        this.dailyTokenBudget = dailyTokenBudget;
    }

    public double getCostPer1kInput() {
        return costPer1kInput;
    }

    public void setCostPer1kInput(double costPer1kInput) {
        this.costPer1kInput = costPer1kInput;
    }

    public double getCostPer1kOutput() {
        return costPer1kOutput;
    }

    public void setCostPer1kOutput(double costPer1kOutput) {
        this.costPer1kOutput = costPer1kOutput;
    }

    public int getPriority() {
        return priority;
    }

    public void setPriority(int priority) {
        this.priority = priority;
    }
}
