package cn.gson.oasys.ai.config;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Small in-memory ring buffer of the most recent WARN/ERROR log lines, shown in
 * the admin system monitor so operators can spot recent failures without
 * opening the log files.
 */
public final class LogBuffer {

    private static final int CAPACITY = 50;
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Deque<Entry> ENTRIES = new ConcurrentLinkedDeque<>();

    private LogBuffer() {
    }

    private static final class Entry {
        private final String time;
        private final String level;
        private final String logger;
        private final String message;

        private Entry(String time, String level, String logger, String message) {
            this.time = time;
            this.level = level;
            this.logger = logger;
            this.message = message;
        }
    }

    public static void add(String level, String logger, String message, long timestamp) {
        String normalized = level == null ? "WARN" : level.trim().toUpperCase();
        if (!"WARN".equals(normalized) && !"ERROR".equals(normalized) && !"FATAL".equals(normalized)) {
            return;
        }
        String time = LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.systemDefault()).format(DT);
        Entry entry = new Entry(time, "FATAL".equals(normalized) ? "ERROR" : normalized, shortLogger(logger),
                truncate(message, 300));
        ENTRIES.addFirst(entry);
        while (ENTRIES.size() > CAPACITY) {
            ENTRIES.pollLast();
        }
    }

    public static List<Map<String, Object>> recent(int limit) {
        int max = Math.max(1, Math.min(limit, CAPACITY));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Entry entry : ENTRIES) {
            if (rows.size() >= max) {
                break;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("time", entry.time);
            row.put("level", entry.level);
            row.put("logger", entry.logger);
            row.put("message", entry.message);
            rows.add(row);
        }
        return rows;
    }

    public static void clear() {
        ENTRIES.clear();
    }

    private static String shortLogger(String logger) {
        if (logger == null || logger.isEmpty()) {
            return "";
        }
        int index = logger.lastIndexOf('.');
        return index >= 0 && index + 1 < logger.length() ? logger.substring(index + 1) : logger;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').trim();
        return text.length() > max ? text.substring(0, max) + "..." : text;
    }
}
