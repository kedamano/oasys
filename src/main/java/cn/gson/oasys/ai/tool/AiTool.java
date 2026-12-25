package cn.gson.oasys.ai.tool;

import com.alibaba.fastjson.JSONObject;

/**
 * A capability the AI agent can invoke on behalf of the current user.
 * Tools are the single integration point between the agent runtime and the OA domain.
 */
public interface AiTool {

    String name();

    /** Short Chinese label shown in the UI while the tool runs. */
    String label();

    String description();

    /** JSON Schema describing the arguments object. */
    JSONObject parameters();

    /** Write operations must be confirmed by the user before execution. */
    default boolean requiresConfirmation() {
        return false;
    }

    ToolResult execute(ToolContext context, JSONObject arguments);
}
