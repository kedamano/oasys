package cn.gson.oasys.ai.tool;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.MeetingService;

@Component
public class CancelMeetingTool implements AiTool {

    @Autowired
    private MeetingService meetingService;

    @Override
    public String name() {
        return "cancel_meeting";
    }

    @Override
    public String label() {
        return "取消会议";
    }

    @Override
    public String description() {
        return "取消当前用户自己组织的会议：用 meeting_id 或 title 关键词定位唯一未取消会议；取消后会向参会人发送「【会议取消】」站内通知。只能取消自己组织的会议。用户说「把明天的项目周会取消」时使用。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("meeting_id", "integer", "title", "string");
        OaToolSupport.prop(schema, "meeting_id", "integer", "会议 ID，已知时直接传");
        OaToolSupport.prop(schema, "title", "string", "会议主题关键词，未传 meeting_id 时按标题匹配唯一会议");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Long meetingId = null;
        Object rawId = arguments.get("meeting_id");
        if (rawId != null && !String.valueOf(rawId).trim().isEmpty()) {
            try {
                meetingId = Long.parseLong(String.valueOf(rawId).trim());
            } catch (Exception e) {
                return ToolResult.error("会议 ID 格式不正确");
            }
        }
        Map<String, Object> resolved = meetingService.resolveOwnMeeting(context.getUserId(), meetingId,
                OaToolSupport.optString(arguments, "title", ""));
        if (!Boolean.TRUE.equals(resolved.get("success"))) {
            return ToolResult.error(String.valueOf(resolved.get("message")));
        }
        Long id = resolved.get("id") instanceof Number ? ((Number) resolved.get("id")).longValue() : null;
        if (id == null) {
            return ToolResult.error("会议不存在");
        }
        Map<String, Object> result = meetingService.cancel(context.getUserId(), id);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        String title = resolved.get("title") == null ? "" : String.valueOf(resolved.get("title"));
        String start = resolved.get("startTime") == null ? "" : String.valueOf(resolved.get("startTime"));
        return ToolResult.success("已取消会议：「" + title + "」" + (start.isEmpty() ? "" : "（" + start + "）"), result);
    }
}
