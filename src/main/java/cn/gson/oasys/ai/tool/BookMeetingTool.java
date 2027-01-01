package cn.gson.oasys.ai.tool;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.MeetingService;

@Component
public class BookMeetingTool implements AiTool {

    @Autowired
    private MeetingService meetingService;

    @Override
    public String name() {
        return "book_meeting";
    }

    @Override
    public String label() {
        return "预定会议";
    }

    @Override
    public String description() {
        return "以当前用户身份预定会议：需要会议主题与开始时间（yyyy-MM-dd HH:mm），结束时间不传时默认 1 小时；可选会议室（名称或 ID，自动做时间冲突检测）、参会人（姓名或用户名，逗号分隔）与议题。预定成功后会向参会人发送「【会议邀请】」站内通知。用户说「帮我订明天下午 3 点 3 号会议室开项目周会」时使用。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("title", "!string", "start_time", "!string",
                "end_time", "string", "room", "string", "attendees", "string", "agenda", "string");
        OaToolSupport.prop(schema, "title", "string", "会议主题");
        OaToolSupport.prop(schema, "start_time", "string", "开始时间，格式 yyyy-MM-dd HH:mm");
        OaToolSupport.prop(schema, "end_time", "string", "结束时间，格式 yyyy-MM-dd HH:mm，默认开始时间后 1 小时");
        OaToolSupport.prop(schema, "room", "string", "会议室名称或 ID，例如 3 号会议室；不传表示未指定会议室");
        OaToolSupport.prop(schema, "attendees", "string", "参会人姓名或用户名，多个用逗号分隔");
        OaToolSupport.prop(schema, "agenda", "string", "会议议题或说明");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", OaToolSupport.optString(arguments, "title", ""));
        body.put("startTime", OaToolSupport.optString(arguments, "start_time", ""));
        body.put("endTime", OaToolSupport.optString(arguments, "end_time", ""));
        body.put("room", OaToolSupport.optString(arguments, "room", ""));
        body.put("attendees", OaToolSupport.optString(arguments, "attendees", ""));
        body.put("agenda", OaToolSupport.optString(arguments, "agenda", ""));
        Map<String, Object> result = meetingService.book(context.getUserId(), body);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        return ToolResult.success(String.valueOf(result.get("message")), result);
    }
}
