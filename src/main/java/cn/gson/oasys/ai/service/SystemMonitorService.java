package cn.gson.oasys.ai.service;

import java.lang.management.ManagementFactory;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import cn.gson.oasys.ai.config.LogBuffer;

/**
 * Read-only runtime overview for the admin system monitor: JVM memory and
 * uptime, database connectivity and key table sizes, live SSE connections,
 * today's AI usage, the last run of each scheduled job and recent warnings.
 */
@Service
public class SystemMonitorService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired(required = false)
    private NotificationStreamService notificationStreamService;

    public Map<String, Object> status() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("generatedAt", LocalDateTime.now().format(DT));
        result.put("app", appInfo());
        result.put("db", dbInfo());
        result.put("realtime", realtimeInfo());
        result.put("ai", aiInfo());
        result.put("jobs", jobInfo());
        result.put("logs", LogBuffer.recent(15));
        return result;
    }

    /**
     * Prometheus text exposition (0.0.4) for the same runtime snapshot that
     * backs the admin monitor: JVM, database, SSE, AI usage and scheduled jobs.
     */
    @SuppressWarnings("unchecked")
    public String prometheus() {
        Map<String, Object> status = status();
        Map<String, Object> app = map(status.get("app"));
        Map<String, Object> db = map(status.get("db"));
        Map<String, Object> realtime = map(status.get("realtime"));
        Map<String, Object> ai = map(status.get("ai"));
        List<Map<String, Object>> jobs = list(status.get("jobs"));
        StringBuilder sb = new StringBuilder(4096);

        metric(sb, "oasys_up", "Whether the OASYS application is serving requests", "gauge", "1");
        metric(sb, "oasys_info", "Build and runtime information", "gauge", "1",
                "version", str(app.get("version")),
                "java_version", str(app.get("javaVersion")),
                "os", str(app.get("os")));
        metric(sb, "oasys_uptime_seconds", "JVM uptime in seconds", "gauge", num(app.get("uptimeSeconds")));
        metric(sb, "oasys_heap_used_mb", "JVM heap memory used in MiB", "gauge", num(app.get("heapUsedMb")));
        metric(sb, "oasys_heap_max_mb", "JVM maximum heap memory in MiB", "gauge", num(app.get("heapMaxMb")));
        metric(sb, "oasys_heap_used_percent", "JVM heap memory used percentage", "gauge", num(app.get("heapUsedPercent")));
        metric(sb, "oasys_threads", "Live JVM thread count", "gauge", num(app.get("threadCount")));
        metric(sb, "oasys_processors", "Available CPU processors", "gauge", num(app.get("processors")));

        metric(sb, "oasys_db_up", "Whether the database responds to SELECT 1", "gauge",
                Boolean.TRUE.equals(db.get("ok")) ? "1" : "0");
        metric(sb, "oasys_db_latency_ms", "Database health check latency in milliseconds", "gauge", num(db.get("latencyMs")));
        Map<String, Object> counts = map(db.get("counts"));
        for (String key : new String[] { "users", "processes", "tasks", "notices", "conversations", "toolAudits" }) {
            metric(sb, "oasys_table_rows", "Row count of a key business table", "gauge", num(counts.get(key)),
                    "table", key);
        }

        metric(sb, "oasys_sse_users", "Users with an active SSE stream", "gauge", num(realtime.get("sseUsers")));
        metric(sb, "oasys_sse_connections", "Active SSE emitters", "gauge", num(realtime.get("sseConnections")));

        metric(sb, "oasys_ai_calls_total", "Total recorded AI LLM calls", "counter", num(ai.get("totalCalls")));
        metric(sb, "oasys_ai_calls_today", "AI LLM calls made today", "gauge", num(ai.get("todayCalls")));
        metric(sb, "oasys_ai_tokens_today", "AI tokens consumed today", "gauge", num(ai.get("todayTokens")));
        metric(sb, "oasys_ai_success_rate_percent", "AI call success rate today in percent", "gauge",
                num(ai.get("todaySuccessRate")));
        metric(sb, "oasys_ai_cost_today", "AI cost recorded today", "gauge", num(ai.get("todayCost")));

        for (Map<String, Object> job : jobs) {
            String name = str(job.get("name"));
            boolean ran = Boolean.TRUE.equals(job.get("ran"));
            metric(sb, "oasys_job_ran", "Whether the scheduled job has run in this process", "gauge",
                    ran ? "1" : "0", "job", name);
            metric(sb, "oasys_job_last_run_success", "Whether the last scheduled job run succeeded", "gauge",
                    Boolean.TRUE.equals(job.get("ok")) ? "1" : "0", "job", name);
            metric(sb, "oasys_job_last_run_duration_ms", "Duration of the last scheduled job run", "gauge",
                    num(job.get("durationMs")), "job", name);
            long lastRunEpoch = epochSeconds(str(job.get("lastRunAt")));
            if (lastRunEpoch > 0) {
                metric(sb, "oasys_job_last_run_timestamp_seconds", "Unix time of the last scheduled job run",
                        "gauge", String.valueOf(lastRunEpoch), "job", name);
            }
        }
        return sb.toString();
    }

    private void metric(StringBuilder sb, String name, String help, String type, String value, String... labels) {
        sb.append("# HELP ").append(name).append(' ').append(help).append('\n');
        sb.append("# TYPE ").append(name).append(' ').append(type).append('\n');
        sb.append(name);
        if (labels.length >= 2) {
            sb.append('{');
            for (int i = 0; i + 1 < labels.length; i += 2) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append(labels[i]).append("=\"").append(escapeLabel(labels[i + 1])).append('"');
            }
            sb.append('}');
        }
        sb.append(' ').append(value).append('\n');
    }

    private String escapeLabel(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    private long epochSeconds(String text) {
        if (text == null || text.trim().isEmpty()) {
            return 0L;
        }
        try {
            return LocalDateTime.parse(text.trim(), DT).atZone(java.time.ZoneId.systemDefault()).toEpochSecond();
        } catch (Exception e) {
            return 0L;
        }
    }

    private String num(Object value) {
        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                return "0";
            }
            if (d == Math.rint(d) && Math.abs(d) < 9.0E15) {
                return String.valueOf((long) d);
            }
            return java.math.BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
        }
        return "0";
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> map(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> list(Object value) {
        return value instanceof List ? (List<Map<String, Object>>) value : new ArrayList<>();
    }

    private Map<String, Object> appInfo() {
        Runtime runtime = Runtime.getRuntime();
        long uptimeMs = ManagementFactory.getRuntimeMXBean().getUptime();
        long usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
        long maxMb = runtime.maxMemory() / (1024 * 1024);
        int usedPercent = maxMb > 0 ? (int) Math.round(usedMb * 100.0 / maxMb) : 0;
        Map<String, Object> app = new LinkedHashMap<>();
        app.put("uptimeSeconds", uptimeMs / 1000);
        app.put("uptimeText", uptimeText(uptimeMs));
        app.put("startedAt", LocalDateTime.now().minusNanos(Math.max(0, uptimeMs) * 1_000_000L).format(DT));
        app.put("version", "1.0.0");
        app.put("javaVersion", System.getProperty("java.version", ""));
        app.put("os", System.getProperty("os.name", "") + " " + System.getProperty("os.arch", ""));
        app.put("processors", runtime.availableProcessors());
        app.put("threadCount", ManagementFactory.getThreadMXBean().getThreadCount());
        app.put("heapUsedMb", usedMb);
        app.put("heapMaxMb", maxMb);
        app.put("heapUsedPercent", usedPercent);
        return app;
    }

    private Map<String, Object> dbInfo() {
        Map<String, Object> db = new LinkedHashMap<>();
        long start = System.currentTimeMillis();
        boolean ok = true;
        String error = "";
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
        } catch (Exception e) {
            ok = false;
            error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        db.put("ok", ok);
        db.put("latencyMs", System.currentTimeMillis() - start);
        db.put("error", truncate(error, 160));
        Map<String, Object> counts = new LinkedHashMap<>();
        if (ok) {
            try {
                List<Map<String, Object>> rows = jdbc.queryForList(
                        "SELECT (SELECT COUNT(*) FROM aoa_user) AS users, "
                                + "(SELECT COUNT(*) FROM aoa_process_list) AS processes, "
                                + "(SELECT COUNT(*) FROM aoa_task_list) AS tasks, "
                                + "(SELECT COUNT(*) FROM aoa_notice_list) AS notices, "
                                + "(SELECT COUNT(*) FROM ai_conversation) AS conversations, "
                                + "(SELECT COUNT(*) FROM ai_tool_audit) AS tool_audits");
                if (!rows.isEmpty()) {
                    Map<String, Object> row = rows.get(0);
                    counts.put("users", toLong(row.get("users")));
                    counts.put("processes", toLong(row.get("processes")));
                    counts.put("tasks", toLong(row.get("tasks")));
                    counts.put("notices", toLong(row.get("notices")));
                    counts.put("conversations", toLong(row.get("conversations")));
                    counts.put("toolAudits", toLong(row.get("tool_audits")));
                }
            } catch (Exception e) {
                db.put("countsError", truncate(e.getMessage(), 120));
            }
        }
        db.put("counts", counts);
        return db;
    }

    private Map<String, Object> realtimeInfo() {
        Map<String, Object> realtime = new LinkedHashMap<>();
        realtime.put("sseUsers", notificationStreamService == null ? 0 : notificationStreamService.connectedUsers());
        realtime.put("sseConnections", notificationStreamService == null ? 0 : notificationStreamService.connectedEmitters());
        return realtime;
    }

    private Map<String, Object> aiInfo() {
        Map<String, Object> ai = new LinkedHashMap<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT COUNT(*) AS total_calls, "
                            + "SUM(CASE WHEN created_at >= CURDATE() THEN 1 ELSE 0 END) AS today_calls, "
                            + "SUM(CASE WHEN created_at >= CURDATE() THEN total_tokens ELSE 0 END) AS today_tokens, "
                            + "SUM(CASE WHEN created_at >= CURDATE() AND success = 1 THEN 1 ELSE 0 END) AS today_success, "
                            + "SUM(CASE WHEN created_at >= CURDATE() THEN cost ELSE 0 END) AS today_cost, "
                            + "MAX(created_at) AS last_call_at FROM ai_llm_usage");
            Map<String, Object> row = rows.isEmpty() ? new LinkedHashMap<>() : rows.get(0);
            long totalCalls = toLong(row.get("total_calls"));
            long todayCalls = toLong(row.get("today_calls"));
            long todaySuccess = toLong(row.get("today_success"));
            ai.put("totalCalls", totalCalls);
            ai.put("todayCalls", todayCalls);
            ai.put("todayTokens", toLong(row.get("today_tokens")));
            ai.put("todaySuccess", todaySuccess);
            ai.put("todaySuccessRate", todayCalls > 0 ? Math.round(todaySuccess * 100.0 / todayCalls) : 100);
            ai.put("todayCost", row.get("today_cost") == null ? 0 : row.get("today_cost"));
            ai.put("lastCallAt", fmt(row.get("last_call_at")));
        } catch (Exception e) {
            ai.put("totalCalls", 0L);
            ai.put("todayCalls", 0L);
            ai.put("todayTokens", 0L);
            ai.put("todaySuccess", 0L);
            ai.put("todaySuccessRate", 0);
            ai.put("todayCost", 0);
            ai.put("lastCallAt", "");
        }
        return ai;
    }

    private List<Map<String, Object>> jobInfo() {
        List<Map<String, Object>> jobs = new ArrayList<>();
        jobs.add(job("每日简报推送", "每天 08:00", "PushService.scheduledBriefing", "生成每日简报并推送到站内信 / 邮件 / IM"));
        jobs.add(job("待办提醒推送", "每天 09:00 / 14:00 / 18:00", "PushService.scheduledReminders", "检查逾期任务、待审批、未签到并推送提醒"));
        jobs.add(job("智能采集", "每天 08:30", "CollectService.scheduledFetch", "抓取订阅的 RSS/Atom 行业资讯并入库"));
        jobs.add(job("工作流超时扫描", "每 60 秒", "WorkflowService.scanTimeouts", "扫描超时节点并执行升级 / 自动批准 / 驳回"));
        jobs.add(job("实时通知轮询", "每 5 秒", "NotificationStreamService.poll", "比较用户快照并推送 SSE 更新与心跳"));
        return jobs;
    }

    private Map<String, Object> job(String name, String schedule, String target, String description) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("name", name);
        item.put("schedule", schedule);
        item.put("target", target);
        item.put("description", description);
        Map<String, Object> run = JobRuns.snapshot(name);
        if (run == null) {
            item.put("lastRunAt", "");
            item.put("ok", true);
            item.put("detail", "尚未执行");
            item.put("durationMs", 0);
            item.put("ran", false);
        } else {
            item.putAll(run);
            item.put("ran", true);
        }
        return item;
    }

    static String uptimeText(long uptimeMs) {
        long seconds = Math.max(0, uptimeMs / 1000);
        long days = seconds / 86400;
        long hours = (seconds % 86400) / 3600;
        long minutes = (seconds % 3600) / 60;
        if (days > 0) {
            return days + " 天 " + hours + " 小时";
        }
        if (hours > 0) {
            return hours + " 小时 " + minutes + " 分钟";
        }
        return Math.max(1, minutes) + " 分钟";
    }

    private String fmt(Object value) {
        LocalDateTime time = null;
        if (value instanceof LocalDateTime) {
            time = (LocalDateTime) value;
        } else if (value instanceof Timestamp) {
            time = ((Timestamp) value).toLocalDateTime();
        } else if (value instanceof java.util.Date) {
            time = new Timestamp(((java.util.Date) value).getTime()).toLocalDateTime();
        }
        return time == null ? "" : time.format(DT);
    }

    private long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return value == null ? 0L : Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        return text.length() > max ? text.substring(0, max) : text;
    }
}
