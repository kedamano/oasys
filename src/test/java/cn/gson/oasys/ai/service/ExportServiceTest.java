package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.support.CsvUtil;

class ExportServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> tasks = new ArrayList<>();
        final List<Map<String, Object>> pending = new ArrayList<>();
        final List<Map<String, Object>> mine = new ArrayList<>();
        final List<Map<String, Object>> schedules = new ArrayList<>();
        final List<Map<String, Object>> meetings = new ArrayList<>();
        final List<Map<String, Object>> users = new ArrayList<>();
        String lastSql = "";

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            lastSql = sql;
            if (sql.contains("FROM aoa_task_list t")) {
                return tasks;
            }
            if (sql.contains("FROM aoa_reviewed r JOIN aoa_process_list")) {
                return pending;
            }
            if (sql.contains("FROM aoa_process_list p")) {
                return mine;
            }
            if (sql.contains("FROM aoa_schedule_list s")) {
                return schedules;
            }
            if (sql.contains("FROM ai_meeting m")) {
                return meetings;
            }
            if (sql.contains("FROM aoa_user")) {
                return users;
            }
            return new ArrayList<>();
        }
    }

    private FakeJdbc jdbc;
    private MessageCenterService messageCenterService;
    private ExportService service;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        messageCenterService = mock(MessageCenterService.class);
        service = new ExportService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        ReflectionTestUtils.setField(service, "messageCenterService", messageCenterService);
    }

    private static Map<String, Object> row(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return map;
    }

    private static Timestamp ts(int year, int month, int day, int hour, int minute) {
        return Timestamp.valueOf(LocalDateTime.of(year, month, day, hour, minute));
    }

    @Test
    void csvEscapesQuotesCommasAndNewlines() {
        assertEquals("plain", CsvUtil.escape("plain"));
        assertEquals("\"a,b\"", CsvUtil.escape("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", CsvUtil.escape("say \"hi\""));
        assertEquals("\"line1\nline2\"", CsvUtil.escape("line1\r\nline2"));
        assertEquals("", CsvUtil.escape(null));
    }

    @Test
    void csvNeutralizesSpreadsheetFormulas() {
        assertEquals("'=1+1", CsvUtil.cell("=1+1"));
        assertEquals("'+SUM(A1)", CsvUtil.cell("+SUM(A1)"));
        assertEquals("'-2", CsvUtil.cell("-2"));
        assertEquals("'@cmd", CsvUtil.cell("@cmd"));
        assertEquals("普通标题", CsvUtil.cell("普通标题"));
    }

    @Test
    void csvDocumentStartsWithBomAndCrlf() {
        String doc = CsvUtil.document(Arrays.asList("列A", "列B"), Arrays.asList(Arrays.asList("1", "x,y")));
        assertTrue(doc.startsWith("\uFEFF列A,列B\r\n"));
        assertTrue(doc.endsWith("1,\"x,y\"\r\n"));
    }

    @Test
    void tasksCsvFiltersByStatusAndNeutralizesFormulas() {
        jdbc.tasks.add(row("task_id", 11L, "title", "=恶意公式", "status_name", "进行中", "type_name", "公事",
                "publisher", "小罗", "reciverlist", "小李", "star_time", ts(2026, 12, 1, 9, 0),
                "end_time", ts(2026, 12, 5, 18, 0), "task_describe", "含,逗号 与 \"引号\""));
        jdbc.tasks.add(row("task_id", 12L, "title", "已完结任务", "status_name", "已完成", "type_name", "公事",
                "publisher", "小罗", "reciverlist", "小李", "star_time", ts(2026, 12, 1, 9, 0),
                "end_time", ts(2026, 12, 2, 18, 0), "task_describe", ""));

        String open = service.tasksCsv(5L, "未完成");
        assertTrue(open.startsWith("\uFEFF任务ID,标题,状态,类型,发布人,负责人,开始时间,截止时间,描述\r\n"));
        assertTrue(open.contains("11,'=恶意公式,进行中,公事,小罗,小李,2026-12-01 09:00,2026-12-05 18:00,\"含,逗号 与 \"\"引号\"\"\""));
        assertFalse(open.contains("已完结任务"));

        String all = service.tasksCsv(5L, "全部");
        assertTrue(all.contains("已完结任务"));
        assertTrue(all.contains("2026-12-02 18:00"));
    }

    @Test
    void approvalsCsvRendersPendingAndMineScopes() {
        jdbc.pending.add(row("process_id", 31L, "process_name", "差旅报销", "type_name", "报销", "applicant", "小李",
                "shenuser", "小罗", "apply_time", ts(2026, 12, 10, 10, 30), "process_des", "出差北京", "status_name", "待审批"));
        String pending = service.approvalsCsv(5L, "pending", null);
        assertTrue(pending.startsWith("\uFEFF流程ID,标题,类型,申请人,状态,当前审批人,申请时间,事由\r\n"));
        assertTrue(pending.contains("31,差旅报销,报销,小李,待审批,小罗,2026-12-10 10:30,出差北京"));

        jdbc.mine.add(row("process_id", 32L, "process_name", "请假申请", "type_name", "请假", "applicant", "小罗",
                "status_name", "已完成", "shenuser", "芳芳", "apply_time", ts(2026, 12, 9, 8, 0), "process_des", "年假"));
        jdbc.mine.add(row("process_id", 33L, "process_name", "采购申请", "type_name", "采购", "applicant", "小罗",
                "status_name", "审批中", "shenuser", "芳芳", "apply_time", ts(2026, 12, 8, 8, 0), "process_des", "电脑"));
        String mine = service.approvalsCsv(5L, "mine", "已完成");
        assertTrue(mine.startsWith("\uFEFF流程ID,标题,类型,申请人,状态,审批人,申请时间,事由\r\n"));
        assertTrue(mine.contains("请假申请"));
        assertFalse(mine.contains("采购申请"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void doneCsvPaginatesAllDoneItems() {
        Map<String, Object> page1 = row("items", Arrays.asList(
                row("categoryLabel", "我审批的", "title", "差旅报销", "subtitle", "报销 · 申请人 小李", "status", "已批准",
                        "time", "2026-12-10 11:00", "advice", "同意", "reason", "出差北京"),
                row("categoryLabel", "已完成任务", "title", "整理文档", "subtitle", "发布人 小罗", "status", "已完成",
                        "time", "2026-12-09 16:00", "advice", "", "reason", "")),
                "hasMore", true);
        Map<String, Object> page2 = row("items", Arrays.asList(
                row("categoryLabel", "我发起的", "title", "请假申请", "subtitle", "请假 · 审批人 芳芳", "status", "已完成",
                        "time", "2026-12-08 09:00", "reason", "年假")),
                "hasMore", false);
        when(messageCenterService.done(any(), anyString(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(page1, page2);

        String csv = service.doneCsv(5L, "all", null, null, null, null);
        String[] lines = csv.split("\r\n");
        assertEquals(4, lines.length);
        assertTrue(lines[0].startsWith("\uFEFF分类,标题,摘要,状态,时间,说明"));
        assertTrue(lines[1].contains("我审批的,差旅报销,报销 · 申请人 小李,已批准,2026-12-10 11:00,出差北京"));
        assertTrue(lines[3].contains("我发起的,请假申请"));
        assertNotNull(lines[2]);
    }

    @Test
    void calendarIcsContainsSchedulesMeetingsAndFoldsLongLines() {
        jdbc.users.add(row("real_name", "小罗"));
        jdbc.schedules.add(row("rc_id", 7L, "title", "项目周会, 评审; 讨论", "start_time", ts(2026, 12, 30, 10, 0),
                "end_time", ts(2026, 12, 30, 11, 30), "filedescribe", "第一行\n第二行", "miaoshu", ""));
        jdbc.schedules.add(row("rc_id", 8L, "title", "无结束时间日程", "start_time", ts(2026, 12, 31, 9, 0),
                "end_time", null, "filedescribe", "", "miaoshu", "备注"));
        jdbc.meetings.add(row("id", 3L, "title", "季度复盘会议", "start_time", ts(2026, 12, 30, 14, 0),
                "end_time", ts(2026, 12, 30, 15, 0), "attendees", "小罗;小李", "agenda", "复盘 Q4",
                "room_name", "大会议室", "room_location", "3 楼"));

        String ics = service.calendarIcs(5L);
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n"));
        assertTrue(ics.endsWith("END:VCALENDAR\r\n"));
        assertTrue(ics.contains("VERSION:2.0"));
        assertTrue(ics.contains("BEGIN:VEVENT"));
        assertEquals(3, ics.split("BEGIN:VEVENT", -1).length - 1);
        assertTrue(ics.contains("UID:schedule-7@oasys"));
        assertTrue(ics.contains("UID:meeting-3@oasys"));
        assertTrue(ics.contains("DTSTART:20261230T020000Z"));
        assertTrue(ics.contains("DTEND:20261230T033000Z"));
        assertTrue(ics.contains("SUMMARY:项目周会\\, 评审\\; 讨论"));
        assertTrue(ics.contains("DESCRIPTION:第一行\\n第二行"));
        assertTrue(ics.contains("LOCATION:大会议室（3 楼）"));
        assertTrue(ics.contains("参会人：小罗;小李") || ics.contains("参会人：小罗\\;小李"));
        assertTrue(ics.contains("DTSTART:20261231T010000Z"));
        assertTrue(ics.contains("DTEND:20261231T020000Z"));

        for (String line : ics.split("\r\n")) {
            assertTrue(line.getBytes(StandardCharsets.UTF_8).length <= 75, "line exceeds 75 octets: " + line);
        }
    }

    @Test
    void taskStatusFilterMatchesToolSemantics() {
        assertTrue(ExportService.matchesTaskFilter("进行中", "全部"));
        assertTrue(ExportService.matchesTaskFilter("进行中", ""));
        assertTrue(ExportService.matchesTaskFilter("进行中", "未完成"));
        assertFalse(ExportService.matchesTaskFilter("已完成", "未完成"));
        assertFalse(ExportService.matchesTaskFilter("已取消", "未完成"));
        assertTrue(ExportService.matchesTaskFilter("已完成", "已完成"));
        assertFalse(ExportService.matchesTaskFilter("进行中", "已完成"));
    }
}
