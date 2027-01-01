package cn.gson.oasys.ai.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.MessageCenterService;
import cn.gson.oasys.ai.service.ScheduleService;

class AssistantActionToolsTest {

    private TaskQueryTool taskQueryTool;
    private MessageCenterService messageCenterService;
    private ScheduleService scheduleService;
    private UpdateTaskStatusTool updateTaskStatusTool;
    private RescheduleScheduleTool rescheduleScheduleTool;
    private CancelScheduleTool cancelScheduleTool;
    private final ToolContext context = new ToolContext(4L, null, "李明");

    @BeforeEach
    void setUp() {
        taskQueryTool = mock(TaskQueryTool.class);
        messageCenterService = mock(MessageCenterService.class);
        scheduleService = mock(ScheduleService.class);

        updateTaskStatusTool = new UpdateTaskStatusTool();
        ReflectionTestUtils.setField(updateTaskStatusTool, "taskQueryTool", taskQueryTool);
        ReflectionTestUtils.setField(updateTaskStatusTool, "messageCenterService", messageCenterService);

        rescheduleScheduleTool = new RescheduleScheduleTool();
        ReflectionTestUtils.setField(rescheduleScheduleTool, "scheduleService", scheduleService);

        cancelScheduleTool = new CancelScheduleTool();
        ReflectionTestUtils.setField(cancelScheduleTool, "scheduleService", scheduleService);
    }

    private Map<String, Object> task(Long id, String title, String status) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("taskId", id);
        row.put("title", title);
        row.put("status", status);
        return row;
    }

    private void stubTasks(Map<String, Object>... tasks) {
        List<Map<String, Object>> list = new ArrayList<>(Arrays.asList(tasks));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tasks", list);
        when(taskQueryTool.execute(any(), any())).thenReturn(ToolResult.success("ok", data));
    }

    private Map<String, Object> resolvedSchedule(Long id, String title, String start, String end) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("success", true);
        row.put("id", id);
        row.put("title", title);
        row.put("startTime", start);
        row.put("endTime", end);
        row.put("description", "");
        row.put("priority", "一般");
        row.put("remind", false);
        return row;
    }

    @Test
    void updateTaskStatusById() {
        when(messageCenterService.changeTaskStatus(4L, 33L, "进行中")).thenReturn(
                new LinkedHashMap<>(Map.of("success", true, "message", "任务状态已更新为「进行中」")));

        JSONObject args = new JSONObject();
        args.put("task_id", 33);
        args.put("status", "进行中");
        ToolResult result = updateTaskStatusTool.execute(context, args);

        assertTrue(result.isSuccess());
        assertEquals("任务状态已更新为「进行中」：任务 #33", result.getSummary());
        verify(messageCenterService).changeTaskStatus(4L, 33L, "进行中");
    }

    @Test
    void updateTaskStatusByTitleResolvesUniqueMatch() {
        stubTasks(task(33L, "整理年度预算评审材料", "新任务"), task(34L, "整理部门周例会材料", "进行中"));
        when(messageCenterService.changeTaskStatus(4L, 34L, "已完成")).thenReturn(
                new LinkedHashMap<>(Map.of("success", true, "message", "任务状态已更新为「已完成」")));

        JSONObject args = new JSONObject();
        args.put("title", "周例会");
        args.put("status", "已完成");
        ToolResult result = updateTaskStatusTool.execute(context, args);

        assertTrue(result.isSuccess());
        assertEquals("任务状态已更新为「已完成」：「整理部门周例会材料」", result.getSummary());
        verify(messageCenterService).changeTaskStatus(4L, 34L, "已完成");
    }

    @Test
    void updateTaskStatusValidatesArgumentsAndAmbiguity() {
        JSONObject badStatus = new JSONObject();
        badStatus.put("task_id", 33);
        badStatus.put("status", "处理中");
        assertFalse(updateTaskStatusTool.execute(context, badStatus).isSuccess());
        assertTrue(updateTaskStatusTool.execute(context, badStatus).getError().contains("任务状态只能是"));

        JSONObject missing = new JSONObject();
        missing.put("status", "进行中");
        assertFalse(updateTaskStatusTool.execute(context, missing).isSuccess());

        JSONObject badId = new JSONObject();
        badId.put("task_id", "abc");
        badId.put("status", "进行中");
        assertEquals("任务 ID 格式不正确", updateTaskStatusTool.execute(context, badId).getError());

        stubTasks(task(33L, "整理年度预算评审材料", "新任务"));
        JSONObject noMatch = new JSONObject();
        noMatch.put("title", "不存在的任务");
        noMatch.put("status", "进行中");
        assertTrue(updateTaskStatusTool.execute(context, noMatch).getError().contains("没有找到匹配的任务"));

        stubTasks(task(33L, "整理年度预算评审材料", "新任务"), task(34L, "整理年度预算复核材料", "进行中"));
        JSONObject ambiguous = new JSONObject();
        ambiguous.put("title", "年度预算");
        ambiguous.put("status", "进行中");
        ToolResult ambiguousResult = updateTaskStatusTool.execute(context, ambiguous);
        assertFalse(ambiguousResult.isSuccess());
        assertTrue(ambiguousResult.getError().contains("找到多个匹配的任务"));
        assertTrue(ambiguousResult.getError().contains("整理年度预算评审材料"));
        assertTrue(ambiguousResult.getError().contains("整理年度预算复核材料"));
    }

    @Test
    void updateTaskStatusSurfacesServiceFailure() {
        when(messageCenterService.changeTaskStatus(4L, 33L, "进行中")).thenReturn(
                new LinkedHashMap<>(Map.of("success", false, "message", "已完成的任务不能重新打开")));

        JSONObject args = new JSONObject();
        args.put("task_id", 33);
        args.put("status", "进行中");
        ToolResult result = updateTaskStatusTool.execute(context, args);

        assertFalse(result.isSuccess());
        assertEquals("已完成的任务不能重新打开", result.getError());
    }

    @Test
    void rescheduleKeepsDurationWhenEndOmitted() {
        when(scheduleService.resolveOwnSchedule(4L, 14L, "")).thenReturn(resolvedSchedule(14L, "项目周会", "2027-01-05 09:00", "2027-01-05 10:30"));
        Map<String, Object> schedule = new LinkedHashMap<>();
        schedule.put("title", "项目周会");
        schedule.put("startTime", "2027-01-05 15:00");
        schedule.put("endTime", "2027-01-05 16:30");
        Map<String, Object> updateResult = new LinkedHashMap<>();
        updateResult.put("success", true);
        updateResult.put("message", "日程已更新");
        updateResult.put("schedule", schedule);
        when(scheduleService.update(eq(4L), eq(14L), any())).thenReturn(updateResult);

        JSONObject args = new JSONObject();
        args.put("schedule_id", 14);
        args.put("start_time", "2027-01-05 15:00");
        ToolResult result = rescheduleScheduleTool.execute(context, args);

        assertTrue(result.isSuccess());
        assertEquals("日程已调整：「项目周会」2027-01-05 15:00 ~ 2027-01-05 16:30", result.getSummary());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(scheduleService).update(eq(4L), eq(14L), captor.capture());
        assertEquals("2027-01-05 15:00", captor.getValue().get("startTime"));
        assertEquals("2027-01-05 16:30", captor.getValue().get("endTime"));
    }

    @Test
    void rescheduleByTitleValidatesInputs() {
        JSONObject noChange = new JSONObject();
        noChange.put("title", "项目周会");
        assertTrue(rescheduleScheduleTool.execute(context, noChange).getError().contains("请提供要修改"));

        JSONObject badStart = new JSONObject();
        badStart.put("title", "项目周会");
        badStart.put("start_time", "明天下午三点");
        assertEquals("开始时间格式应为 yyyy-MM-dd HH:mm", rescheduleScheduleTool.execute(context, badStart).getError());

        JSONObject badPriority = new JSONObject();
        badPriority.put("title", "项目周会");
        badPriority.put("priority", "特急");
        assertEquals("优先级只能是 一般 / 重要 / 紧急", rescheduleScheduleTool.execute(context, badPriority).getError());

        when(scheduleService.resolveOwnSchedule(4L, null, "项目周会")).thenReturn(
                new LinkedHashMap<>(Map.of("success", false, "message", "没有找到匹配的日程，请提供日程标题或 ID")));
        JSONObject notFound = new JSONObject();
        notFound.put("title", "项目周会");
        notFound.put("priority", "重要");
        ToolResult result = rescheduleScheduleTool.execute(context, notFound);
        assertFalse(result.isSuccess());
        assertTrue(result.getError().contains("没有找到匹配的日程"));
    }

    @Test
    void cancelScheduleResolvesAndDeletes() {
        when(scheduleService.resolveOwnSchedule(4L, null, "项目周会")).thenReturn(resolvedSchedule(14L, "项目周会", "2027-01-05 09:00", "2027-01-05 10:00"));
        when(scheduleService.delete(4L, 14L)).thenReturn(new LinkedHashMap<>(Map.of("success", true, "message", "日程已删除")));

        JSONObject args = new JSONObject();
        args.put("title", "项目周会");
        ToolResult result = cancelScheduleTool.execute(context, args);

        assertTrue(result.isSuccess());
        assertEquals("已取消日程：「项目周会」（2027-01-05 09:00）", result.getSummary());
        verify(scheduleService).delete(4L, 14L);

        when(scheduleService.resolveOwnSchedule(4L, 99L, "")).thenReturn(
                new LinkedHashMap<>(Map.of("success", false, "message", "只能操作自己的日程")));
        JSONObject denied = new JSONObject();
        denied.put("schedule_id", 99);
        assertEquals("只能操作自己的日程", cancelScheduleTool.execute(context, denied).getError());
    }
}
