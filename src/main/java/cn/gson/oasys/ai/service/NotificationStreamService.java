package cn.gson.oasys.ai.service;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * Server-Sent Events hub that pushes live workspace counters (unread notices,
 * pending approvals, open tasks and the newest notice) to connected browsers.
 * A scheduled poll compares per-user snapshots and only emits an {@code update}
 * event when something actually changed; idle connections receive heartbeats
 * so proxies keep them open. EventSource reconnects automatically on timeout.
 */
@Service
public class NotificationStreamService {

    private static final Logger logger = LoggerFactory.getLogger(NotificationStreamService.class);
    private static final long EMITTER_TIMEOUT_MS = 30L * 60 * 1000;
    private static final long HEARTBEAT_MS = 25_000L;

    private final Map<Long, List<SseEmitter>> emitters = new ConcurrentHashMap<>();
    private final Map<Long, String> fingerprints = new ConcurrentHashMap<>();
    private final Map<SseEmitter, Long> lastSentAt = new ConcurrentHashMap<>();

    @Autowired
    private BriefingService briefingService;

    @Autowired
    private JdbcTemplate jdbc;

    public SseEmitter subscribe(Long userId) {
        SseEmitter emitter = createEmitter();
        emitters.computeIfAbsent(userId, key -> new CopyOnWriteArrayList<>()).add(emitter);
        lastSentAt.put(emitter, System.currentTimeMillis());
        Runnable cleanup = () -> remove(userId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(error -> cleanup.run());
        try {
            Map<String, Object> snapshot = snapshot(userId);
            fingerprints.put(userId, fingerprint(snapshot));
            send(emitter, SseEmitter.event().name("connected").data(snapshot, MediaType.APPLICATION_JSON));
        } catch (Exception e) {
            logger.debug("SSE subscribe failed for user {}: {}", userId, e.getMessage());
            cleanup.run();
        }
        return emitter;
    }

    @Scheduled(fixedDelayString = "${ai.stream.poll-ms:5000}", initialDelayString = "${ai.stream.poll-ms:5000}")
    public void poll() {
        long start = System.currentTimeMillis();
        if (emitters.isEmpty()) {
            JobRuns.mark("实时通知轮询", true, "当前无在线连接", 0);
            return;
        }
        long now = System.currentTimeMillis();
        for (Long userId : new ArrayList<>(emitters.keySet())) {
            List<SseEmitter> list = emitters.get(userId);
            if (list == null || list.isEmpty()) {
                emitters.remove(userId);
                fingerprints.remove(userId);
                continue;
            }
            String next;
            Map<String, Object> snapshot;
            try {
                snapshot = snapshot(userId);
                next = fingerprint(snapshot);
            } catch (Exception e) {
                logger.debug("SSE poll snapshot failed for user {}: {}", userId, e.getMessage());
                continue;
            }
            String previous = fingerprints.put(userId, next);
            boolean changed = previous != null && !previous.equals(next);
            for (SseEmitter emitter : new ArrayList<>(list)) {
                if (changed) {
                    send(emitter, SseEmitter.event().name("update").data(snapshot, MediaType.APPLICATION_JSON));
                } else {
                    Long last = lastSentAt.get(emitter);
                    if (last == null || now - last >= HEARTBEAT_MS) {
                        send(emitter, SseEmitter.event().name("ping").data("{}", MediaType.APPLICATION_JSON));
                    }
                }
            }
        }
        JobRuns.mark("实时通知轮询", true, "在线用户 " + emitters.size() + " 人", System.currentTimeMillis() - start);
    }

    public int connectedUsers() {
        return emitters.size();
    }

    public int connectedEmitters() {
        int total = 0;
        for (List<SseEmitter> list : emitters.values()) {
            total += list.size();
        }
        return total;
    }

    SseEmitter createEmitter() {
        return new SseEmitter(EMITTER_TIMEOUT_MS);
    }

    Map<String, Object> snapshot(Long userId) {
        Map<String, Object> snap = new LinkedHashMap<>();
        int unread = 0;
        int pendingTasks = 0;
        int overdueTasks = 0;
        int pendingApprovals = 0;
        int pendingAttendanceFixes = 0;
        try {
            Map<String, Object> data = briefingService.collect(userId);
            Map<String, Object> tasks = asMap(data.get("tasks"));
            Map<String, Object> approvals = asMap(data.get("pendingApprovals"));
            Map<String, Object> attendanceFixes = asMap(data.get("pendingAttendanceFixes"));
            Map<String, Object> notices = asMap(data.get("notices"));
            unread = toInt(notices.get("unread"));
            pendingTasks = toInt(tasks.get("openCount"));
            overdueTasks = toInt(tasks.get("overdueCount"));
            pendingApprovals = toInt(approvals.get("count"));
            pendingAttendanceFixes = toInt(attendanceFixes.get("count"));
        } catch (Exception e) {
            logger.debug("SSE snapshot counters failed for user {}: {}", userId, e.getMessage());
        }
        long latestId = 0L;
        String latestTitle = "";
        String latestTime = "";
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT n.notice_id, n.title, COALESCE(n.modify_time, n.notice_time) AS modify_time FROM aoa_notice_list n "
                            + "JOIN aoa_notice_user_relation u ON n.notice_id = u.relatin_notice_id "
                            + "WHERE u.relatin_user_id = ? ORDER BY n.notice_id DESC LIMIT 1",
                    userId);
            if (!rows.isEmpty()) {
                Map<String, Object> row = rows.get(0);
                latestId = toLong(row.get("notice_id"));
                latestTitle = row.get("title") == null ? "" : String.valueOf(row.get("title"));
                latestTime = OaToolSupport.formatDateTime(toDate(row.get("modify_time")));
            }
        } catch (Exception e) {
            logger.debug("SSE snapshot latest notice failed for user {}: {}", userId, e.getMessage());
        }
        snap.put("unread", unread);
        snap.put("pendingTasks", pendingTasks);
        snap.put("pendingApprovals", pendingApprovals);
        snap.put("pendingAttendanceFixes", pendingAttendanceFixes);
        snap.put("pendingTodo", pendingTasks + pendingApprovals + pendingAttendanceFixes);
        snap.put("overdueTasks", overdueTasks);
        snap.put("latestNoticeId", latestId);
        snap.put("latestNoticeTitle", latestTitle);
        snap.put("latestNoticeTime", latestTime);
        snap.put("timestamp", System.currentTimeMillis());
        return snap;
    }

    static String fingerprint(Map<String, Object> snapshot) {
        return snapshot.get("unread") + "|" + snapshot.get("pendingTasks") + "|" + snapshot.get("pendingApprovals")
                + "|" + snapshot.get("pendingAttendanceFixes") + "|" + snapshot.get("overdueTasks") + "|"
                + snapshot.get("latestNoticeId");
    }

    private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
            lastSentAt.put(emitter, System.currentTimeMillis());
        } catch (Exception e) {
            remove(emitter);
        }
    }

    private void remove(Long userId, SseEmitter emitter) {
        lastSentAt.remove(emitter);
        List<SseEmitter> list = emitters.get(userId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                emitters.remove(userId);
                fingerprints.remove(userId);
            }
        }
    }

    private void remove(SseEmitter emitter) {
        lastSentAt.remove(emitter);
        for (Long userId : new ArrayList<>(emitters.keySet())) {
            List<SseEmitter> list = emitters.get(userId);
            if (list != null && list.remove(emitter) && list.isEmpty()) {
                emitters.remove(userId);
                fingerprints.remove(userId);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<>();
    }

    private int toInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return value == null ? 0 : Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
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

    private Date toDate(Object value) {
        java.time.LocalDateTime wall = null;
        if (value instanceof java.time.LocalDateTime) {
            wall = (java.time.LocalDateTime) value;
        } else if (value instanceof Timestamp) {
            wall = ((Timestamp) value).toLocalDateTime();
        } else if (value instanceof Date) {
            wall = new Timestamp(((Date) value).getTime()).toLocalDateTime();
        }
        if (wall == null) {
            return null;
        }
        return Date.from(wall.atZone(java.time.ZoneId.of("Asia/Shanghai")).toInstant());
    }
}
