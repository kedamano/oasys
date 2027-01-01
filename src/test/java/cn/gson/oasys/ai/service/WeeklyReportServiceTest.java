package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;

class WeeklyReportServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> completedRows = new ArrayList<>();
        final List<Map<String, Object>> pendingRows = new ArrayList<>();
        final List<Map<String, Object>> approvalRows = new ArrayList<>();
        final List<Map<String, Object>> submittedRows = new ArrayList<>();
        final List<Map<String, Object>> meetingRows = new ArrayList<>();
        final List<Map<String, Object>> scheduleRows = new ArrayList<>();
        final List<Map<String, Object>> userRows = new ArrayList<>();
        final List<Map<String, Object>> reports = new ArrayList<>();
        int publishedCount = 0;
        long nextReportId = 1;

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            if (sql.contains("FROM aoa_task_list t JOIN aoa_task_user tu") && sql.contains("t.status_id = 7")) {
                return completedRows;
            }
            if (sql.contains("FROM aoa_task_list t") && sql.contains("WHERE t.status_id IN (3, 4, 5, 6)")) {
                return pendingRows;
            }
            if (sql.contains("FROM aoa_reviewed r JOIN aoa_process_list p")) {
                return approvalRows;
            }
            if (sql.contains("FROM aoa_process_list p WHERE p.process_user_id = ?")) {
                return submittedRows;
            }
            if (sql.contains("FROM ai_meeting m")) {
                return meetingRows;
            }
            if (sql.contains("FROM aoa_schedule_list s")) {
                return scheduleRows;
            }
            if (sql.startsWith("SELECT real_name FROM aoa_user WHERE user_id = ?")) {
                return userRows;
            }
            if (sql.startsWith("SELECT id FROM ai_weekly_report WHERE user_id = ? AND week_start = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                long userId = toLong(args[0]);
                String weekStart = String.valueOf(args[1]);
                Map<String, Object> latest = null;
                for (Map<String, Object> row : reports) {
                    if (toLong(row.get("user_id")) == userId && String.valueOf(row.get("week_start")).equals(weekStart)) {
                        latest = row;
                    }
                }
                if (latest != null) {
                    out.add(Collections.singletonMap("id", latest.get("id")));
                }
                return out;
            }
            if (sql.startsWith("SELECT id, week_start, week_end, title, summary, generated_by, created_at FROM ai_weekly_report")) {
                List<Map<String, Object>> out = new ArrayList<>();
                long userId = toLong(args[0]);
                int limit = args.length > 1 && args[1] instanceof Number ? ((Number) args[1]).intValue() : 20;
                for (int i = reports.size() - 1; i >= 0 && out.size() < limit; i--) {
                    Map<String, Object> row = reports.get(i);
                    if (toLong(row.get("user_id")) == userId) {
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT id, week_start, week_end, title, summary, content, stats_json, generated_by, created_at FROM ai_weekly_report WHERE user_id = ? AND week_start = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                long userId = toLong(args[0]);
                String weekStart = String.valueOf(args[1]);
                for (int i = reports.size() - 1; i >= 0 && out.isEmpty(); i--) {
                    Map<String, Object> row = reports.get(i);
                    if (toLong(row.get("user_id")) == userId && String.valueOf(row.get("week_start")).equals(weekStart)) {
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT id, week_start, week_end, title, summary, content, stats_json, generated_by, created_at FROM ai_weekly_report WHERE id = ? AND user_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                long id = toLong(args[0]);
                long userId = toLong(args[1]);
                for (Map<String, Object> row : reports) {
                    if (toLong(row.get("id")) == id && toLong(row.get("user_id")) == userId) {
                        out.add(row);
                    }
                }
                return out;
            }
            return new ArrayList<>();
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (sql.startsWith("SELECT COUNT(*) FROM aoa_task_list WHERE task_push_user_id = ?")) {
                return requiredType.cast(publishedCount);
            }
            return null;
        }

        @Override
        public int update(String sql, Object... args) {
            if (sql.startsWith("DELETE FROM ai_weekly_report WHERE user_id = ? AND week_start = ?")) {
                long userId = toLong(args[0]);
                String weekStart = String.valueOf(args[1]);
                reports.removeIf(row -> toLong(row.get("user_id")) == userId && String.valueOf(row.get("week_start")).equals(weekStart));
                return 1;
            }
            if (sql.startsWith("INSERT INTO ai_weekly_report")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", nextReportId++);
                row.put("user_id", args[0]);
                row.put("week_start", args[1]);
                row.put("week_end", args[2]);
                row.put("title", args[3]);
                row.put("summary", args[4]);
                row.put("content", args[5]);
                row.put("stats_json", args[6]);
                row.put("generated_by", args[7]);
                row.put("created_at", "2027-01-01 15:00");
                reports.add(row);
                return 1;
            }
            if (sql.startsWith("DELETE FROM ai_weekly_report WHERE id = ? AND user_id = ?")) {
                long id = toLong(args[0]);
                long userId = toLong(args[1]);
                boolean removed = reports.removeIf(row -> toLong(row.get("id")) == id && toLong(row.get("user_id")) == userId);
                return removed ? 1 : 0;
            }
            return 0;
        }

        private long toLong(Object value) {
            if (value instanceof Number) {
                return ((Number) value).longValue();
            }
            return Long.parseLong(String.valueOf(value).trim());
        }
    }

    private FakeJdbc jdbc;
    private LlmClient llmClient;
    private PromptService promptService;
    private WeeklyReportService service;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        llmClient = mock(LlmClient.class);
        when(llmClient.isConfigured()).thenReturn(false);
        promptService = mock(PromptService.class);
        service = new WeeklyReportService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        ReflectionTestUtils.setField(service, "llmClient", llmClient);
        ReflectionTestUtils.setField(service, "promptService", promptService);
        seedWeek();
    }

    private void seedWeek() {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("real_name", "李明");
        jdbc.userRows.add(user);

        Map<String, Object> task1 = new LinkedHashMap<>();
        task1.put("task_id", 33L);
        task1.put("title", "完成年度预算评审");
        task1.put("modify_time", "2026-12-29 16:20");
        task1.put("end_time", "2026-12-30 18:00");
        task1.put("publisher", "小罗");
        jdbc.completedRows.add(task1);
        Map<String, Object> task2 = new LinkedHashMap<>();
        task2.put("task_id", 34L);
        task2.put("title", "整理部门周例会材料");
        task2.put("modify_time", "2026-12-31 10:00");
        task2.put("end_time", "2026-12-31 18:00");
        task2.put("publisher", "小梅");
        jdbc.completedRows.add(task2);

        Map<String, Object> pending1 = new LinkedHashMap<>();
        pending1.put("task_id", 35L);
        pending1.put("title", "核对供应商合同");
        pending1.put("status_id", 5L);
        pending1.put("end_time", "2026-12-20 10:00");
        jdbc.pendingRows.add(pending1);
        Map<String, Object> pending2 = new LinkedHashMap<>();
        pending2.put("task_id", 36L);
        pending2.put("title", "准备季度复盘");
        pending2.put("status_id", 3L);
        pending2.put("end_time", "2099-01-01 10:00");
        jdbc.pendingRows.add(pending2);

        jdbc.publishedCount = 1;

        Map<String, Object> approval1 = new LinkedHashMap<>();
        approval1.put("process_id", 8L);
        approval1.put("process_name", "张三的请假申请");
        approval1.put("type_name", "请假");
        approval1.put("applicant", "张三");
        approval1.put("review_status", 25L);
        approval1.put("advice", "同意");
        approval1.put("reviewed_time", "2026-12-29 09:30");
        jdbc.approvalRows.add(approval1);
        Map<String, Object> approval2 = new LinkedHashMap<>();
        approval2.put("process_id", 9L);
        approval2.put("process_name", "李四的报销申请");
        approval2.put("type_name", "报销");
        approval2.put("applicant", "李四");
        approval2.put("review_status", 26L);
        approval2.put("advice", "发票不全");
        approval2.put("reviewed_time", "2026-12-30 11:00");
        jdbc.approvalRows.add(approval2);

        Map<String, Object> submitted = new LinkedHashMap<>();
        submitted.put("process_id", 12L);
        submitted.put("process_name", "李明的出差申请");
        submitted.put("type_name", "出差");
        submitted.put("status_id", 24L);
        submitted.put("apply_time", "2026-12-30 14:00");
        jdbc.submittedRows.add(submitted);

        Map<String, Object> meeting = new LinkedHashMap<>();
        meeting.put("id", 3L);
        meeting.put("title", "年度预算沟通会");
        meeting.put("start_time", "2026-12-29 14:00");
        meeting.put("end_time", "2026-12-29 15:00");
        meeting.put("room_name", "第一会议室");
        meeting.put("organizer_name", "李明");
        jdbc.meetingRows.add(meeting);

        Map<String, Object> schedule = new LinkedHashMap<>();
        schedule.put("rc_id", 7L);
        schedule.put("title", "提交月度报表");
        schedule.put("start_time", "2026-12-31 09:00");
        schedule.put("end_time", "2026-12-31 10:00");
        schedule.put("filedescribe", "财务部月度报表");
        jdbc.scheduleRows.add(schedule);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> stats(Map<String, Object> result) {
        return (Map<String, Object>) result.get("stats");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> sections(Map<String, Object> result) {
        return (Map<String, Object>) result.get("sections");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> report(Map<String, Object> result) {
        return (Map<String, Object>) result.get("report");
    }

    @Test
    void previewAggregatesWeekData() {
        Map<String, Object> result = service.preview(4L, "2026-12-30");

        assertEquals(true, result.get("success"));
        assertEquals("2026-12-28", result.get("weekStart"));
        assertEquals("2027-01-03", result.get("weekEnd"));
        assertEquals("2026-12-28 ~ 2027-01-03", result.get("weekLabel"));
        assertNull(result.get("report"));

        Map<String, Object> stats = stats(result);
        assertEquals(2, stats.get("completedTasks"));
        assertEquals(2, stats.get("pendingTasks"));
        assertEquals(1, stats.get("overdueTasks"));
        assertEquals(1, stats.get("publishedTasks"));
        assertEquals(2, stats.get("approvalsHandled"));
        assertEquals(1, stats.get("approvalsApproved"));
        assertEquals(1, stats.get("approvalsRejected"));
        assertEquals(1, stats.get("processesSubmitted"));
        assertEquals(1, stats.get("meetings"));
        assertEquals(1, stats.get("schedules"));

        Map<String, Object> sections = sections(result);
        List<Map<String, Object>> completed = (List<Map<String, Object>>) sections.get("completed");
        assertEquals(2, completed.size());
        assertEquals("完成年度预算评审", completed.get(0).get("title"));
        assertEquals("小罗", completed.get(0).get("publisher"));
        assertEquals("2026-12-29 16:20", completed.get(0).get("completedAt"));

        List<Map<String, Object>> pending = (List<Map<String, Object>>) sections.get("pending");
        assertEquals(true, pending.get(0).get("overdue"));
        assertEquals("进行中", pending.get(0).get("status"));
        assertEquals(false, pending.get(1).get("overdue"));

        List<Map<String, Object>> approvals = (List<Map<String, Object>>) sections.get("approvals");
        assertEquals("已批准", approvals.get(0).get("result"));
        assertEquals("未通过", approvals.get(1).get("result"));
        assertEquals("张三", approvals.get(0).get("applicant"));

        List<Map<String, Object>> submitted = (List<Map<String, Object>>) sections.get("submitted");
        assertEquals("处理中", submitted.get(0).get("status"));
        assertEquals("年度预算沟通会", ((List<Map<String, Object>>) sections.get("meetings")).get(0).get("title"));
        assertEquals("提交月度报表", ((List<Map<String, Object>>) sections.get("schedules")).get(0).get("title"));
    }

    @Test
    void generateFallsBackToTemplateAndPersistsReport() {
        Map<String, Object> result = service.generate(4L, "2026-12-30");

        assertEquals(true, result.get("success"));
        Map<String, Object> report = report(result);
        assertNotNull(report);
        assertEquals(1L, report.get("id"));
        assertEquals("工作周报（2026-12-28 ~ 2027-01-03）", report.get("title"));
        assertEquals("rule", report.get("generatedBy"));
        String content = String.valueOf(report.get("content"));
        assertTrue(content.contains("## 本周成果"));
        assertTrue(content.contains("## 进行中与风险"));
        assertTrue(content.contains("## 下周计划"));
        assertTrue(content.contains("完成年度预算评审"));
        assertTrue(content.contains("核对供应商合同"));
        assertTrue(String.valueOf(report.get("summary")).contains("本周完成 2 项任务"));
        assertTrue(String.valueOf(report.get("summary")).contains("处理 2 项审批"));

        assertEquals(1, jdbc.reports.size());
        assertEquals("rule", jdbc.reports.get(0).get("generated_by"));
        assertTrue(String.valueOf(jdbc.reports.get(0).get("stats_json")).contains("\"completedTasks\":2"));

        Map<String, Object> preview = service.preview(4L, "2026-12-28");
        Map<String, Object> saved = report(preview);
        assertNotNull(saved);
        assertEquals("rule", saved.get("generatedBy"));
        assertTrue(String.valueOf(saved.get("content")).contains("## 下周计划"));
    }

    @Test
    void generateUsesLlmNarrativeWhenConfigured() {
        when(llmClient.isConfigured()).thenReturn(true);
        when(promptService.choose(eq("weekly"), anyString())).thenReturn(new PromptService.Choice("自定义周报提示词", 2));
        when(llmClient.chat(anyList(), any(), any()))
                .thenReturn(new LlmResponse("## 本周成果\n- AI 生成：完成年度预算评审", Collections.emptyList(), "stop"));

        Map<String, Object> result = service.generate(4L, "2026-12-30");

        assertEquals(true, result.get("success"));
        Map<String, Object> report = report(result);
        assertEquals("ai", report.get("generatedBy"));
        assertEquals("## 本周成果\n- AI 生成：完成年度预算评审", report.get("content"));
        verify(promptService).record("weekly", 2, 4L, true);
        assertEquals("ai", jdbc.reports.get(0).get("generated_by"));
    }

    @Test
    void generateRejectsInvalidWeekStart() {
        Map<String, Object> result = service.generate(4L, "2026/12/30");

        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("yyyy-MM-dd"));
        assertTrue(jdbc.reports.isEmpty());

        Map<String, Object> preview = service.preview(4L, "not-a-date");
        assertEquals(false, preview.get("success"));
    }

    @Test
    void emptyWeekStillProducesUsefulReport() {
        jdbc.completedRows.clear();
        jdbc.pendingRows.clear();
        jdbc.approvalRows.clear();
        jdbc.submittedRows.clear();
        jdbc.meetingRows.clear();
        jdbc.scheduleRows.clear();
        jdbc.publishedCount = 0;

        Map<String, Object> result = service.generate(4L, "2026-12-30");

        Map<String, Object> report = report(result);
        String content = String.valueOf(report.get("content"));
        assertTrue(content.contains("本周暂无已记录的任务完成与审批处理"));
        assertTrue(content.contains("当前没有未完成任务"));
        assertEquals("本周完成 0 项任务、处理 0 项审批。", report.get("summary"));
    }

    @Test
    void listDetailAndDeleteRespectOwnership() {
        service.generate(4L, "2026-12-30");
        service.generate(4L, "2026-12-23");
        service.generate(4L, "2026-12-30");

        assertEquals(2, jdbc.reports.size());
        Map<String, Object> list = service.list(4L, 10);
        assertEquals(true, list.get("success"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) list.get("items");
        assertEquals(2, items.size());
        assertTrue(items.stream().anyMatch(item -> "2026-12-28".equals(item.get("weekStart"))));
        assertTrue(service.list(5L, 10).get("total").equals(0));

        Long reportId = null;
        for (Map<String, Object> item : items) {
            if ("2026-12-28".equals(item.get("weekStart"))) {
                reportId = (Long) item.get("id");
            }
        }
        assertNotNull(reportId);

        Map<String, Object> detail = service.detail(4L, reportId);
        assertEquals(true, detail.get("success"));
        assertNotNull(detail.get("stats"));
        assertEquals(false, service.detail(5L, reportId).get("success"));
        assertTrue(String.valueOf(service.detail(5L, reportId).get("message")).contains("无权查看"));

        assertEquals(false, service.delete(5L, reportId).get("success"));
        assertEquals(true, service.delete(4L, reportId).get("success"));
        assertEquals(false, service.detail(4L, reportId).get("success"));
        assertEquals(1, jdbc.reports.size());
    }
}
