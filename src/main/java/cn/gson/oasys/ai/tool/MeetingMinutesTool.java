package cn.gson.oasys.ai.tool;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.MeetingService;

@Component
public class MeetingMinutesTool implements AiTool {

    @Autowired
    private MeetingService meetingService;

    @Override
    public String name() {
        return "generate_meeting_minutes";
    }

    @Override
    public String label() {
        return "生成会议纪要";
    }

    @Override
    public String description() {
        return "根据会议记录要点为某场会议生成结构化会议纪要并保存到会议（含结论、待办与责任人等），纪要生成后会议详情可查看，会议页还可一键创建落实任务。用 meeting_id 或 title 关键词定位会议；notes 必填（用户口述或粘贴的会议记录要点）。用户说「帮我给项目周会写纪要：……」时使用。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("notes", "!string", "meeting_id", "integer", "title", "string");
        OaToolSupport.prop(schema, "meeting_id", "integer", "会议 ID，已知时直接传");
        OaToolSupport.prop(schema, "title", "string", "会议主题关键词，未传 meeting_id 时按标题匹配唯一会议");
        OaToolSupport.prop(schema, "notes", "string", "会议记录或讨论要点原文");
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
        Map<String, Object> resolved = meetingService.resolveMeeting(context.getUserId(), meetingId,
                OaToolSupport.optString(arguments, "title", ""));
        if (!Boolean.TRUE.equals(resolved.get("success"))) {
            return ToolResult.error(String.valueOf(resolved.get("message")));
        }
        Long id = resolved.get("id") instanceof Number ? ((Number) resolved.get("id")).longValue() : null;
        if (id == null) {
            return ToolResult.error("会议不存在");
        }
        String notes = OaToolSupport.optString(arguments, "notes", "");
        Map<String, Object> result = meetingService.generateMinutes(context.getUserId(), id, notes);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        String title = result.get("title") == null ? "" : String.valueOf(result.get("title"));
        String minutes = result.get("minutes") == null ? "" : String.valueOf(result.get("minutes"));
        String summary = "已为会议「" + title + "」生成会议纪要（" + minutes.length() + " 字）";
        return ToolResult.success(summary, result);
    }
}
