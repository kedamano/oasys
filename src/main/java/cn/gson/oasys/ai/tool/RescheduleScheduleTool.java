package cn.gson.oasys.ai.tool;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.ScheduleService;

@Component
public class RescheduleScheduleTool implements AiTool {

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Set<String> VALID_PRIORITY = new LinkedHashSet<>(Arrays.asList("一般", "重要", "紧急"));

    @Autowired
    private ScheduleService scheduleService;

    @Override
    public String name() {
        return "reschedule_schedule";
    }

    @Override
    public String label() {
        return "调整日程时间";
    }

    @Override
    public String description() {
        return "调整当前用户自己的日程：用 schedule_id 或 title 关键词定位唯一日程，可修改 start_time（yyyy-MM-dd HH:mm）、end_time（不传则保持原时长）、description、priority（一般/重要/紧急）。用户说「把明天的周会改到下午 3 点」时使用。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("schedule_id", "integer", "title", "string", "start_time", "string",
                "end_time", "string", "description", "string", "priority", "string");
        OaToolSupport.prop(schema, "schedule_id", "integer", "日程 ID，已知时直接传");
        OaToolSupport.prop(schema, "title", "string", "日程标题关键词，未传 schedule_id 时按标题匹配唯一日程");
        OaToolSupport.prop(schema, "start_time", "string", "新的开始时间，格式 yyyy-MM-dd HH:mm");
        OaToolSupport.prop(schema, "end_time", "string", "新的结束时间，格式 yyyy-MM-dd HH:mm；不传则保持原时长");
        OaToolSupport.prop(schema, "description", "string", "新的日程描述");
        OaToolSupport.enumProp(schema, "priority", "string", "优先级", "一般", "重要", "紧急");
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
        String startText = OaToolSupport.optString(arguments, "start_time", "").trim();
        String endText = OaToolSupport.optString(arguments, "end_time", "").trim();
        String description = OaToolSupport.optString(arguments, "description", "").trim();
        String priority = OaToolSupport.optString(arguments, "priority", "").trim();
        if (startText.isEmpty() && endText.isEmpty() && description.isEmpty() && priority.isEmpty()) {
            return ToolResult.error("请提供要修改的时间、描述或优先级");
        }
        if (!priority.isEmpty() && !VALID_PRIORITY.contains(priority)) {
            return ToolResult.error("优先级只能是 一般 / 重要 / 紧急");
        }
        LocalDateTime newStart = null;
        if (!startText.isEmpty()) {
            newStart = parseDateTime(startText);
            if (newStart == null) {
                return ToolResult.error("开始时间格式应为 yyyy-MM-dd HH:mm");
            }
        }
        LocalDateTime newEnd = null;
        if (!endText.isEmpty()) {
            newEnd = parseDateTime(endText);
            if (newEnd == null) {
                return ToolResult.error("结束时间格式应为 yyyy-MM-dd HH:mm");
            }
        }
        Map<String, Object> resolved = scheduleService.resolveOwnSchedule(context.getUserId(), scheduleId,
                OaToolSupport.optString(arguments, "title", ""));
        if (!Boolean.TRUE.equals(resolved.get("success"))) {
            return ToolResult.error(String.valueOf(resolved.get("message")));
        }
        Long id = toLong(resolved.get("id"));
        if (id == null) {
            return ToolResult.error("日程不存在");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        if (newStart != null) {
            body.put("startTime", newStart.format(DATETIME));
            if (newEnd == null) {
                LocalDateTime originalStart = parseDateTime(str(resolved.get("startTime")));
                LocalDateTime originalEnd = parseDateTime(str(resolved.get("endTime")));
                long minutes = originalStart != null && originalEnd != null
                        ? Duration.between(originalStart, originalEnd).toMinutes()
                        : 60;
                newEnd = newStart.plusMinutes(minutes > 0 ? minutes : 60);
                body.put("endTime", newEnd.format(DATETIME));
            }
        }
        if (newEnd != null) {
            body.put("endTime", newEnd.format(DATETIME));
        }
        if (!description.isEmpty()) {
            body.put("description", description);
        }
        if (!priority.isEmpty()) {
            body.put("priority", priority);
        }
        Map<String, Object> result = scheduleService.update(context.getUserId(), id, body);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> schedule = result.get("schedule") instanceof Map ? (Map<String, Object>) result.get("schedule")
                : new LinkedHashMap<>();
        String title = str(schedule.get("title")).isEmpty() ? str(resolved.get("title")) : str(schedule.get("title"));
        String start = str(schedule.get("startTime")).isEmpty() ? str(body.get("startTime")) : str(schedule.get("startTime"));
        String end = str(schedule.get("endTime")).isEmpty() ? str(body.get("endTime")) : str(schedule.get("endTime"));
        return ToolResult.success("日程已调整：「" + title + "」" + start + " ~ " + end, result);
    }

    private LocalDateTime parseDateTime(String text) {
        if (text == null) {
            return null;
        }
        String normalized = text.trim().replace('T', ' ');
        if (normalized.length() < 16) {
            return null;
        }
        try {
            return LocalDateTime.parse(normalized.substring(0, 16), DATETIME);
        } catch (Exception e) {
            return null;
        }
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (Exception e) {
            return null;
        }
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
