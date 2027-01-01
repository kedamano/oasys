package cn.gson.oasys.ai.tool;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.ScheduleService;

@Component
public class CancelScheduleTool implements AiTool {

    @Autowired
    private ScheduleService scheduleService;

    @Override
    public String name() {
        return "cancel_schedule";
    }

    @Override
    public String label() {
        return "取消日程";
    }

    @Override
    public String description() {
        return "取消（删除）当前用户自己的日程：用 schedule_id 或 title 关键词定位唯一日程；删除后共享成员也不再看到该日程。用户说「取消明天的日程 / 删掉周会」时使用。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("schedule_id", "integer", "title", "string");
        OaToolSupport.prop(schema, "schedule_id", "integer", "日程 ID，已知时直接传");
        OaToolSupport.prop(schema, "title", "string", "日程标题关键词，未传 schedule_id 时按标题匹配唯一日程");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Long scheduleId = null;
        Object rawId = arguments.get("schedule_id");
        if (rawId != null && !String.valueOf(rawId).trim().isEmpty()) {
            try {
                scheduleId = Long.parseLong(String.valueOf(rawId).trim());
            } catch (Exception e) {
                return ToolResult.error("日程 ID 格式不正确");
            }
        }
        Map<String, Object> resolved = scheduleService.resolveOwnSchedule(context.getUserId(), scheduleId,
                OaToolSupport.optString(arguments, "title", ""));
        if (!Boolean.TRUE.equals(resolved.get("success"))) {
            return ToolResult.error(String.valueOf(resolved.get("message")));
        }
        Long id = resolved.get("id") instanceof Number ? ((Number) resolved.get("id")).longValue() : null;
        if (id == null) {
            return ToolResult.error("日程不存在");
        }
        Map<String, Object> result = scheduleService.delete(context.getUserId(), id);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        String title = resolved.get("title") == null ? "" : String.valueOf(resolved.get("title"));
        String start = resolved.get("startTime") == null ? "" : String.valueOf(resolved.get("startTime"));
        return ToolResult.success("已取消日程：「" + title + "」" + (start.isEmpty() ? "" : "（" + start + "）"), result);
    }
}
