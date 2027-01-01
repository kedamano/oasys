package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.tool.OaToolSupport;

class MessageCenterServiceTest {

    private MessageCenterService service;
    private FakeJdbc jdbc;

    static class FakeJdbc extends JdbcTemplate {
        int updateResult = 1;
        int updateCalls = 0;
        List<Map<String, Object>> listResult = new ArrayList<>();
        Object objectResult = null;

        @Override
        public int update(String sql, Object... args) {
            updateCalls++;
            return updateResult;
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            return listResult;
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            return requiredType.cast(objectResult);
        }
    }

    @BeforeEach
    void setUp() {
        service = new MessageCenterService();
        jdbc = new FakeJdbc();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        ReflectionTestUtils.setField(service, "support", new OaToolSupport());
    }

    @Test
    void classifyNoticeByTitlePrefix() {
        assertEquals("meeting", MessageCenterService.classifyNotice(15L, "【会议邀请】周会", "时间：明天"));
        assertEquals("meeting", MessageCenterService.classifyNotice(15L, "【会议取消】周会", "组织者取消了会议"));
        assertEquals("cc", MessageCenterService.classifyNotice(15L, "【抄送】采购申请", "抄送：申请人"));
        assertEquals("approval", MessageCenterService.classifyNotice(15L, "【待审批】小罗 提交了「请假申请」", "当前节点：部门审批"));
        assertEquals("approval", MessageCenterService.classifyNotice(15L, "【审批驳回】采购申请", "请补充材料"));
        assertEquals("approval", MessageCenterService.classifyNotice(15L, "【流程消息】采购申请", "金额 8000"));
        assertEquals("approval", MessageCenterService.classifyNotice(15L, "【超时提醒】采购申请", "请尽快处理"));
        assertEquals("approval", MessageCenterService.classifyNotice(15L, "【转办】采购申请", "已转办由您审批"));
        assertEquals("system", MessageCenterService.classifyNotice(10L, "【AI 助理】每日工作简报 · 2026-12-27", "今日概览"));
        assertEquals("task", MessageCenterService.classifyNotice(15L, "【任务完成】整理客户反馈", "小罗 已完成任务"));
        assertEquals("notice", MessageCenterService.classifyNotice(10L, "资讯推送：行业动态", "摘要"));
        assertEquals("notice", MessageCenterService.classifyNotice(12L, "关于放假的通知", "放假安排"));
        assertEquals("approval", MessageCenterService.classifyNotice(15L, "流程通知", "请处理"));
        assertEquals("system", MessageCenterService.classifyNotice(null, "系统维护", "今晚维护"));
    }

    @Test
    void categoryLabelsAndRoutes() {
        assertEquals("审批", MessageCenterService.categoryLabel("approval"));
        assertEquals("抄送", MessageCenterService.categoryLabel("cc"));
        assertEquals("任务", MessageCenterService.categoryLabel("task"));
        assertEquals("会议", MessageCenterService.categoryLabel("meeting"));
        assertEquals("公告", MessageCenterService.categoryLabel("notice"));
        assertEquals("系统", MessageCenterService.categoryLabel("system"));
        assertEquals("消息", MessageCenterService.categoryLabel("unknown"));
        assertEquals("/approvals", MessageCenterService.routeForCategory("approval"));
        assertEquals("/approvals", MessageCenterService.routeForCategory("cc"));
        assertEquals("/tasks", MessageCenterService.routeForCategory("task"));
        assertEquals("/meetings", MessageCenterService.routeForCategory("meeting"));
        assertEquals("/messages", MessageCenterService.routeForCategory("notice"));
    }

    @Test
    void urgencyAndStatusHelpers() {
        assertTrue(MessageCenterService.isUrgent("紧急"));
        assertTrue(MessageCenterService.isUrgent("特急"));
        assertTrue(MessageCenterService.isUrgent("加急处理"));
        assertFalse(MessageCenterService.isUrgent("一般"));
        assertFalse(MessageCenterService.isUrgent(null));
        assertEquals("已批准", MessageCenterService.reviewStatusLabel(25L));
        assertEquals("未通过", MessageCenterService.reviewStatusLabel(26L));
        assertEquals("已关闭", MessageCenterService.reviewStatusLabel(32L));
        assertEquals("已处理", MessageCenterService.reviewStatusLabel(null));
        assertEquals("green", MessageCenterService.reviewStatusTone(25L));
        assertEquals("red", MessageCenterService.reviewStatusTone(26L));
        assertEquals("gray", MessageCenterService.reviewStatusTone(32L));
        assertEquals("green", MessageCenterService.processStatusTone(25L));
        assertEquals("red", MessageCenterService.processStatusTone(26L));
        assertEquals("yellow", MessageCenterService.processStatusTone(23L));
        assertEquals("blue", MessageCenterService.processStatusTone(24L));
        assertEquals("blue", MessageCenterService.processStatusTone(31L));
        assertEquals("gray", MessageCenterService.processStatusTone(30L));
    }

    @Test
    void normalizers() {
        assertEquals("inbox", MessageCenterService.normalizeFolder(null));
        assertEquals("inbox", MessageCenterService.normalizeFolder("unknown"));
        assertEquals("starred", MessageCenterService.normalizeFolder("STARRED"));
        assertEquals("archived", MessageCenterService.normalizeFolder("archived"));
        assertEquals("trash", MessageCenterService.normalizeFolder("trash"));
        assertEquals("all", MessageCenterService.normalizeType(""));
        assertEquals("approval", MessageCenterService.normalizeType("Approval"));
        assertEquals("all", MessageCenterService.normalizeType("bogus"));
        assertEquals("all", MessageCenterService.normalizeRead(null));
        assertEquals("unread", MessageCenterService.normalizeRead("unread"));
        assertEquals("read", MessageCenterService.normalizeRead("READ"));
        assertEquals("all", MessageCenterService.normalizeTodoType("workflow"));
        assertEquals("meeting", MessageCenterService.normalizeTodoType("meeting"));
        assertEquals("all", MessageCenterService.normalizeDoneType("workflow"));
        assertEquals("approved", MessageCenterService.normalizeDoneType("approved"));
        assertEquals("task", MessageCenterService.normalizeDoneType("task"));
        assertEquals("read", MessageCenterService.normalizeAction("READ"));
        assertEquals("unarchive", MessageCenterService.normalizeAction("unarchive"));
        assertNull(MessageCenterService.normalizeAction("explode"));
    }

    @Test
    void slicePagination() {
        List<Integer> list = new ArrayList<>(Arrays.asList(1, 2, 3, 4, 5));
        assertEquals(Arrays.asList(1, 2), MessageCenterService.slice(list, 1, 2));
        assertEquals(Arrays.asList(5), MessageCenterService.slice(list, 3, 2));
        assertTrue(MessageCenterService.slice(list, 4, 2).isEmpty());
        assertTrue(MessageCenterService.slice(list, 0, 2).equals(Arrays.asList(1, 2)));
    }

    @Test
    void todoComparatorOrdersOverdueThenDueTime() {
        Map<String, Object> overdue = item("overdue", true, "dueTime", "2026-12-26 09:00", "time", "2026-12-25 09:00");
        Map<String, Object> dueSoon = item("overdue", false, "dueTime", "2026-12-27 18:00", "time", "2026-12-27 08:00");
        Map<String, Object> noDue = item("overdue", false, "dueTime", "", "time", "2026-12-27 10:00");
        List<Map<String, Object>> list = new ArrayList<>(Arrays.asList(noDue, dueSoon, overdue));
        list.sort(MessageCenterService.todoComparator("due"));
        assertEquals(overdue, list.get(0));
        assertEquals(dueSoon, list.get(1));
        assertEquals(noDue, list.get(2));

        List<Map<String, Object>> byTime = new ArrayList<>(Arrays.asList(overdue, dueSoon, noDue));
        byTime.sort(MessageCenterService.todoComparator("time"));
        assertEquals(noDue, byTime.get(0));
        assertEquals(dueSoon, byTime.get(1));
        assertEquals(overdue, byTime.get(2));
    }

    @Test
    void markReadUpdatesEachMessage() {
        jdbc.updateResult = 1;
        Map<String, Object> result = service.markRead(5L, Arrays.asList(1L, 2L, 2L, null));
        assertTrue(Boolean.TRUE.equals(result.get("success")));
        assertEquals(2, result.get("updated"));
        assertEquals(2, jdbc.updateCalls);
    }

    @Test
    void markReadRejectsEmptySelection() {
        Map<String, Object> result = service.markRead(5L, new ArrayList<>());
        assertFalse(Boolean.TRUE.equals(result.get("success")));
        assertEquals("请选择消息", result.get("message"));
    }

    @Test
    void batchRejectsUnknownAction() {
        Map<String, Object> result = service.batch(5L, Arrays.asList(1L), "explode");
        assertFalse(Boolean.TRUE.equals(result.get("success")));
        assertEquals("不支持的操作", result.get("message"));
    }

    @Test
    void batchStarUpsertsState() {
        jdbc.listResult = new ArrayList<>();
        jdbc.updateResult = 1;
        Map<String, Object> result = service.batch(5L, Arrays.asList(7L), "star");
        assertTrue(Boolean.TRUE.equals(result.get("success")));
        assertEquals(1, result.get("updated"));
        assertEquals(1, jdbc.updateCalls);
    }

    @Test
    void setFlagRejectsMissingMessage() {
        jdbc.objectResult = 0;
        Map<String, Object> result = service.setFlag(5L, 99L, "starred", true);
        assertFalse(Boolean.TRUE.equals(result.get("success")));
        assertEquals("消息不存在", result.get("message"));
    }

    @Test
    void completeTaskRejectsUnrelatedUser() {
        Map<String, Object> task = new LinkedHashMap<>();
        task.put("task_id", 1L);
        task.put("title", "测试任务");
        task.put("status_id", 3L);
        task.put("task_push_user_id", 1L);
        jdbc.listResult = Arrays.asList(task);
        jdbc.objectResult = 0;
        Map<String, Object> result = service.completeTask(5L, 1L);
        assertFalse(Boolean.TRUE.equals(result.get("success")));
        assertEquals("无权操作该任务", result.get("message"));
    }

    @Test
    void completeTaskMarksDoneForAssignee() {
        Map<String, Object> task = new LinkedHashMap<>();
        task.put("task_id", 1L);
        task.put("title", "测试任务");
        task.put("status_id", 3L);
        task.put("task_push_user_id", 1L);
        jdbc.listResult = Arrays.asList(task);
        jdbc.objectResult = 1;
        jdbc.updateResult = 1;
        OaToolSupport support = mock(OaToolSupport.class);
        when(support.userName(5L)).thenReturn("小罗");
        ReflectionTestUtils.setField(service, "support", support);
        Map<String, Object> result = service.completeTask(5L, 1L);
        assertTrue(Boolean.TRUE.equals(result.get("success")));
        assertEquals("任务已完成", result.get("message"));
        assertEquals(7L, result.get("statusId"));
    }

    @Test
    void changeTaskStatusRejectsUnsupportedStatus() {
        Map<String, Object> result = service.changeTaskStatus(5L, 1L, "已爆炸");
        assertFalse(Boolean.TRUE.equals(result.get("success")));
        assertTrue(String.valueOf(result.get("message")).contains("不支持的任务状态"));
        Map<String, Object> nullResult = service.changeTaskStatus(5L, 1L, null);
        assertFalse(Boolean.TRUE.equals(nullResult.get("success")));
        Map<String, Object> outOfRange = service.changeTaskStatus(5L, 1L, 9);
        assertFalse(Boolean.TRUE.equals(outOfRange.get("success")));
    }

    @Test
    void changeTaskStatusMovesTaskByNameAndReturnsStatusName() {
        Map<String, Object> task = new LinkedHashMap<>();
        task.put("task_id", 1L);
        task.put("title", "整理客户反馈");
        task.put("status_id", 4L);
        task.put("task_push_user_id", 1L);
        jdbc.listResult = Arrays.asList(task);
        jdbc.objectResult = 1;
        jdbc.updateResult = 1;
        OaToolSupport support = mock(OaToolSupport.class);
        when(support.statusName(5L)).thenReturn("进行中");
        when(support.userName(5L)).thenReturn("小罗");
        ReflectionTestUtils.setField(service, "support", support);
        Map<String, Object> result = service.changeTaskStatus(5L, 1L, "进行中");
        assertTrue(Boolean.TRUE.equals(result.get("success")));
        assertEquals(5L, result.get("statusId"));
        assertEquals("进行中", result.get("status"));
        assertEquals("任务状态已更新为「进行中」", result.get("message"));
        assertEquals(3, jdbc.updateCalls);
    }

    @Test
    void changeTaskStatusAcceptsNumericStatusId() {
        Map<String, Object> task = new LinkedHashMap<>();
        task.put("task_id", 2L);
        task.put("title", "提交周报");
        task.put("status_id", 5L);
        task.put("task_push_user_id", 1L);
        jdbc.listResult = Arrays.asList(task);
        jdbc.objectResult = 1;
        jdbc.updateResult = 1;
        OaToolSupport support = mock(OaToolSupport.class);
        when(support.statusName(6L)).thenReturn("已提交");
        when(support.userName(5L)).thenReturn("小罗");
        ReflectionTestUtils.setField(service, "support", support);
        Map<String, Object> result = service.changeTaskStatus(5L, 2L, 6);
        assertTrue(Boolean.TRUE.equals(result.get("success")));
        assertEquals(6L, result.get("statusId"));
        assertEquals("已提交", result.get("status"));
    }

    @Test
    void changeTaskStatusBlocksCompletedTaskFromReopening() {
        Map<String, Object> task = new LinkedHashMap<>();
        task.put("task_id", 3L);
        task.put("title", "已结束任务");
        task.put("status_id", 7L);
        task.put("task_push_user_id", 1L);
        jdbc.listResult = Arrays.asList(task);
        jdbc.objectResult = 1;
        OaToolSupport support = mock(OaToolSupport.class);
        when(support.statusName(5L)).thenReturn("进行中");
        ReflectionTestUtils.setField(service, "support", support);
        Map<String, Object> result = service.changeTaskStatus(5L, 3L, "进行中");
        assertFalse(Boolean.TRUE.equals(result.get("success")));
        assertEquals("任务已完成", result.get("message"));
    }

    @Test
    void changeTaskStatusRejectsUnrelatedUser() {
        Map<String, Object> task = new LinkedHashMap<>();
        task.put("task_id", 4L);
        task.put("title", "别人的任务");
        task.put("status_id", 3L);
        task.put("task_push_user_id", 1L);
        jdbc.listResult = Arrays.asList(task);
        jdbc.objectResult = 0;
        OaToolSupport support = mock(OaToolSupport.class);
        when(support.statusName(5L)).thenReturn("进行中");
        ReflectionTestUtils.setField(service, "support", support);
        Map<String, Object> result = service.changeTaskStatus(5L, 4L, "进行中");
        assertFalse(Boolean.TRUE.equals(result.get("success")));
        assertEquals("无权操作该任务", result.get("message"));
    }

    private Map<String, Object> item(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return map;
    }
}
