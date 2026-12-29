package cn.gson.oasys.ai.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory registry of the most recent execution of each scheduled job so the
 * admin monitor can show when background work last ran and whether it succeeded.
 */
public final class JobRuns {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Map<String, Run> RUNS = new ConcurrentHashMap<>();

    private JobRuns() {
    }

    private static final class Run {
        private volatile String lastRunAt = "";
        private volatile boolean ok = true;
        private volatile String detail = "";
        private volatile long durationMs = 0;
    }

    public static void mark(String name, boolean ok, String detail) {
        mark(name, ok, detail, 0);
    }

    public static void mark(String name, boolean ok, String detail, long durationMs) {
        if (name == null || name.isEmpty()) {
            return;
        }
        Run run = RUNS.computeIfAbsent(name, key -> new Run());
        run.lastRunAt = LocalDateTime.now().format(DT);
        run.ok = ok;
        run.detail = truncate(detail, 200);
        run.durationMs = Math.max(0, durationMs);
    }

    public static Map<String, Object> snapshot(String name) {
        Run run = name == null ? null : RUNS.get(name);
        if (run == null) {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("lastRunAt", run.lastRunAt);
        map.put("ok", run.ok);
        map.put("detail", run.detail);
        map.put("durationMs", run.durationMs);
        return map;
    }

    public static void reset() {
        RUNS.clear();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        return text.length() > max ? text.substring(0, max) : text;
    }
}
