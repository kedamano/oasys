package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.MeetingService;

@Component
public class MeetingQueryTool implements AiTool {

    @Autowired
    private MeetingService meetingService;

    @Override
    public String name() {
        return "get_my_meetings";
    }

    @Override
    public String label() {
        return "查询我的会议";
    }

    @Override
    public String description() {
        return "查询当前用户组织或参加的会议（含会议室、组织者、参会人、议题与状态）。可指定开始/结束日期（yyyy-MM-dd），不传时默认查询今天起 7 天内；也支持按标题/议题/参会人关键词过滤。用户问「我明天有什么会 / 接下来有哪些会议」时使用。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("start_date", "string", "end_date", "string", "keyword", "string", "limit", "integer");
        OaToolSupport.prop(schema, "start_date", "string", "开始日期，格式 yyyy-MM-dd，默认今天");
        OaToolSupport.prop(schema, "end_date", "string", "结束日期，格式 yyyy-MM-dd，默认开始日期后 7 天");
        OaToolSupport.prop(schema, "keyword", "string", "关键词，匹配会议主题、议题或参会人");
        OaToolSupport.prop(schema, "limit", "integer", "最多返回条数，默认 20，最大 50");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Map<String, Object> result = meetingService.listMine(
                context.getUserId(),
                OaToolSupport.optString(arguments, "start_date", ""),
                OaToolSupport.optString(arguments, "end_date", ""),
                OaToolSupport.optString(arguments, "keyword", ""),
                OaToolSupport.optInt(arguments, "limit", 20));
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> meetings = result.get("meetings") instanceof List
                ? (List<Map<String, Object>>) result.get("meetings")
                : new ArrayList<>();
        if (meetings.isEmpty()) {
            return ToolResult.success("所选时间范围内没有会议", result);
        }
        StringBuilder summary = new StringBuilder("共 " + meetings.size() + " 场会议：");
        for (int i = 0; i < meetings.size() && i < 5; i++) {
            Map<String, Object> m = meetings.get(i);
            if (i > 0) {
                summary.append("；");
            }
            summary.append(str(m.get("startTime"))).append(" 「").append(str(m.get("title"))).append("」");
            String room = str(m.get("room"));
            if (!room.isEmpty() && !"未指定会议室".equals(room)) {
                summary.append(" @").append(room);
            }
            if ("cancelled".equals(str(m.get("status")))) {
                summary.append("（已取消）");
            }
        }
        if (meetings.size() > 5) {
            summary.append(" 等");
        }
        return ToolResult.success(summary.toString(), result);
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
