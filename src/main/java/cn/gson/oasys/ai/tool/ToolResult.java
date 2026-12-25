package cn.gson.oasys.ai.tool;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

public class ToolResult {

    private final boolean success;
    private final String summary;
    private final Object data;
    private final String error;

    private ToolResult(boolean success, String summary, Object data, String error) {
        this.success = success;
        this.summary = summary;
        this.data = data;
        this.error = error;
    }

    public static ToolResult success(String summary, Object data) {
        return new ToolResult(true, summary, data, null);
    }

    public static ToolResult error(String error) {
        return new ToolResult(false, error, null, error);
    }

    public boolean isSuccess() {
        return success;
    }

    public String getSummary() {
        return summary;
    }

    public Object getData() {
        return data;
    }

    public String getError() {
        return error;
    }

    /** Compact JSON payload fed back to the model as the tool message. */
    public String toLlmContent() {
        JSONObject json = new JSONObject();
        json.put("success", success);
        if (success) {
            json.put("summary", summary);
            if (data != null) {
                json.put("data", data);
            }
        } else {
            json.put("error", error);
        }
        String text = JSON.toJSONString(json);
        if (text.length() > 12000) {
            text = text.substring(0, 12000) + "...(truncated)";
        }
        return text;
    }
}
