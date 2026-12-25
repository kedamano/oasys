package cn.gson.oasys.ai.agent;

public interface AgentEventSink {

    void emit(String event, Object data);

    AgentEventSink NOOP = (event, data) -> {
    };
}
