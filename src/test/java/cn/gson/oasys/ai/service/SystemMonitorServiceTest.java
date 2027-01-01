package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.config.LogBuffer;

class SystemMonitorServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        boolean fail = false;
        final List<Map<String, Object>> countRows = new ArrayList<>();
        final List<Map<String, Object>> usageRows = new ArrayList<>();

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (fail) {
                throw new IllegalStateException("db down");
            }
            if (sql.contains("SELECT 1")) {
                return requiredType.cast(Integer.valueOf(1));
            }
            return null;
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType) {
            return queryForObject(sql, requiredType, new Object[0]);
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            if (fail) {
                throw new IllegalStateException("db down");
            }
            if (sql.contains("FROM ai_llm_usage")) {
                return usageRows;
            }
            if (sql.contains("FROM aoa_user")) {
                return countRows;
            }
            return new ArrayList<>();
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql) {
            return queryForList(sql, new Object[0]);
        }
    }

    static class StubStreamService extends NotificationStreamService {
        @Override
        public int connectedUsers() {
            return 2;
        }

        @Override
        public int connectedEmitters() {
            return 3;
        }
    }

    private FakeJdbc jdbc;
    private SystemMonitorService service;

    @BeforeEach
    void setUp() {
        JobRuns.reset();
        LogBuffer.clear();
        jdbc = new FakeJdbc();
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("users", 12L);
        counts.put("processes", 34L);
        counts.put("tasks", 56L);
        counts.put("notices", 78L);
        counts.put("conversations", 9L);
        counts.put("tool_audits", 120L);
        jdbc.countRows.add(counts);
        Map<String, Object> usage = new LinkedHashMap<>();
        usage.put("total_calls", 40L);
        usage.put("today_calls", 8L);
        usage.put("today_tokens", 12345L);
        usage.put("today_success", 6L);
        usage.put("today_cost", 0.25);
        usage.put("last_call_at", Timestamp.valueOf(LocalDateTime.of(2026, 12, 29, 12, 30)));
        jdbc.usageRows.add(usage);

        service = new SystemMonitorService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        ReflectionTestUtils.setField(service, "notificationStreamService", new StubStreamService());
    }

    @AfterEach
    void tearDown() {
        JobRuns.reset();
        LogBuffer.clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    void statusReturnsAllSections() {
        Map<String, Object> status = service.status();
        assertEquals(true, status.get("success"));
        assertNotNull(status.get("generatedAt"));

        Map<String, Object> app = (Map<String, Object>) status.get("app");
        assertTrue(((Number) app.get("heapMaxMb")).longValue() > 0);
        assertTrue(((Number) app.get("uptimeSeconds")).longValue() >= 0);
        assertEquals("1.0.0", app.get("version"));
        assertNotNull(app.get("os"));

        Map<String, Object> db = (Map<String, Object>) status.get("db");
        assertEquals(true, db.get("ok"));
        Map<String, Object> counts = (Map<String, Object>) db.get("counts");
        assertEquals(12L, counts.get("users"));
        assertEquals(120L, counts.get("toolAudits"));

        Map<String, Object> realtime = (Map<String, Object>) status.get("realtime");
        assertEquals(2, realtime.get("sseUsers"));
        assertEquals(3, realtime.get("sseConnections"));

        Map<String, Object> ai = (Map<String, Object>) status.get("ai");
        assertEquals(40L, ai.get("totalCalls"));
        assertEquals(8L, ai.get("todayCalls"));
        assertEquals(12345L, ai.get("todayTokens"));
        assertEquals(75, ((Number) ai.get("todaySuccessRate")).intValue());
        assertEquals("2026-12-29 12:30:00", ai.get("lastCallAt"));

        List<Map<String, Object>> jobs = (List<Map<String, Object>>) status.get("jobs");
        assertEquals(5, jobs.size());
        assertEquals("每日简报推送", jobs.get(0).get("name"));
        assertEquals(false, jobs.get(0).get("ran"));
        assertEquals("尚未执行", jobs.get(0).get("detail"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void jobRunMarksAreVisibleInStatus() {
        JobRuns.mark("智能采集", true, "抓取 3 条，新增 1 条", 120);
        JobRuns.mark("工作流超时扫描", false, "timeout", 80);
        Map<String, Object> status = service.status();
        List<Map<String, Object>> jobs = (List<Map<String, Object>>) status.get("jobs");
        boolean sawCollect = false;
        boolean sawScan = false;
        for (Map<String, Object> job : jobs) {
            if ("智能采集".equals(job.get("name"))) {
                sawCollect = true;
                assertEquals(true, job.get("ran"));
                assertEquals(true, job.get("ok"));
                assertEquals("抓取 3 条，新增 1 条", job.get("detail"));
                assertEquals(120L, job.get("durationMs"));
                assertFalse(String.valueOf(job.get("lastRunAt")).isEmpty());
            }
            if ("工作流超时扫描".equals(job.get("name"))) {
                sawScan = true;
                assertEquals(true, job.get("ran"));
                assertEquals(false, job.get("ok"));
                assertEquals("timeout", job.get("detail"));
            }
        }
        assertTrue(sawCollect && sawScan);
    }

    @Test
    @SuppressWarnings("unchecked")
    void statusSurvivesDatabaseFailure() {
        jdbc.fail = true;
        Map<String, Object> status = service.status();
        assertEquals(true, status.get("success"));
        Map<String, Object> db = (Map<String, Object>) status.get("db");
        assertEquals(false, db.get("ok"));
        assertTrue(String.valueOf(db.get("error")).contains("db down"));
        Map<String, Object> ai = (Map<String, Object>) status.get("ai");
        assertEquals(0L, ai.get("todayCalls"));
        assertEquals(0, ai.get("todaySuccessRate"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void recentLogsAreIncluded() {
        LogBuffer.add("ERROR", "cn.gson.oasys.ai.service.WorkflowService", "工作流超时扫描失败", System.currentTimeMillis());
        Map<String, Object> status = service.status();
        List<Map<String, Object>> logs = (List<Map<String, Object>>) status.get("logs");
        assertEquals(1, logs.size());
        assertEquals("ERROR", logs.get(0).get("level"));
        assertEquals("WorkflowService", logs.get(0).get("logger"));
    }

    @Test
    void prometheusExposesRuntimeMetrics() {
        JobRuns.mark("智能采集", true, "抓取 3 条", 120);
        JobRuns.mark("工作流超时扫描", false, "timeout", 80);
        String metrics = service.prometheus();
        assertTrue(metrics.contains("# TYPE oasys_up gauge\noasys_up 1\n"));
        assertTrue(metrics.contains("oasys_info{version=\"1.0.0\",java_version="));
        assertTrue(metrics.contains("oasys_uptime_seconds "));
        assertTrue(metrics.contains("oasys_heap_used_percent "));
        assertTrue(metrics.contains("oasys_db_up 1\n"));
        assertTrue(metrics.contains("oasys_db_latency_ms "));
        assertTrue(metrics.contains("oasys_table_rows{table=\"users\"} 12\n"));
        assertTrue(metrics.contains("oasys_table_rows{table=\"toolAudits\"} 120\n"));
        assertTrue(metrics.contains("oasys_sse_users 2\n"));
        assertTrue(metrics.contains("oasys_sse_connections 3\n"));
        assertTrue(metrics.contains("oasys_ai_calls_total 40\n"));
        assertTrue(metrics.contains("oasys_ai_calls_today 8\n"));
        assertTrue(metrics.contains("oasys_ai_tokens_today 12345\n"));
        assertTrue(metrics.contains("oasys_ai_success_rate_percent 75\n"));
        assertTrue(metrics.contains("oasys_ai_cost_today 0.25\n"));
        assertTrue(metrics.contains("oasys_job_ran{job=\"智能采集\"} 1\n"));
        assertTrue(metrics.contains("oasys_job_last_run_success{job=\"智能采集\"} 1\n"));
        assertTrue(metrics.contains("oasys_job_last_run_duration_ms{job=\"智能采集\"} 120\n"));
        assertTrue(metrics.contains("oasys_job_last_run_success{job=\"工作流超时扫描\"} 0\n"));
        assertTrue(metrics.contains("oasys_job_last_run_timestamp_seconds{job=\"智能采集\"} "));
        assertTrue(metrics.contains("oasys_job_ran{job=\"每日简报推送\"} 0\n"));
        assertFalse(metrics.contains("oasys_job_last_run_timestamp_seconds{job=\"每日简报推送\"}"));
    }

    @Test
    void prometheusReportsDatabaseDown() {
        jdbc.fail = true;
        String metrics = service.prometheus();
        assertTrue(metrics.contains("oasys_db_up 0\n"));
        assertTrue(metrics.contains("oasys_ai_calls_today 0\n"));
        assertTrue(metrics.contains("oasys_ai_success_rate_percent 0\n"));
    }

    @Test
    void uptimeTextFormatsDaysHoursMinutes() {
        assertEquals("1 分钟", SystemMonitorService.uptimeText(10_000));
        assertEquals("5 分钟", SystemMonitorService.uptimeText(300_000));
        assertEquals("2 小时 5 分钟", SystemMonitorService.uptimeText(2 * 3600_000L + 5 * 60_000L));
        assertEquals("2 天 1 小时", SystemMonitorService.uptimeText(2 * 86400_000L + 3600_000L));
    }
}
