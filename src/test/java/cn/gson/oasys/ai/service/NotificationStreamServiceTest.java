package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import cn.gson.oasys.ai.tool.OaToolSupport;

class NotificationStreamServiceTest {

    static class RecordingEmitter extends SseEmitter {
        final List<String> events = new ArrayList<>();
        boolean fail = false;

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            if (fail) {
                throw new IOException("client gone");
            }
            StringBuilder sb = new StringBuilder();
            for (ResponseBodyEmitter.DataWithMediaType item : builder.build()) {
                sb.append(item.getData());
            }
            events.add(sb.toString());
        }

        @Override
        public void send(Object object) throws IOException {
            if (fail) {
                throw new IOException("client gone");
            }
            events.add(String.valueOf(object));
        }

        @Override
        public void send(Object object, MediaType mediaType) throws IOException {
            if (fail) {
                throw new IOException("client gone");
            }
            events.add(String.valueOf(object));
        }
    }

    static class StubBriefingService extends BriefingService {
        int unread = 2;
        int openTasks = 3;
        int overdue = 1;
        int approvals = 1;

        @Override
        public Map<String, Object> collect(Long userId) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("tasks", OaToolSupport.map("openCount", openTasks, "overdueCount", overdue));
            data.put("pendingApprovals", OaToolSupport.map("count", approvals));
            data.put("notices", OaToolSupport.map("unread", unread));
            return data;
        }
    }

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> rows = new ArrayList<>();

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            return new ArrayList<>(rows);
        }
    }

    static class TestService extends NotificationStreamService {
        final List<RecordingEmitter> created = new ArrayList<>();

        @Override
        SseEmitter createEmitter() {
            RecordingEmitter emitter = new RecordingEmitter();
            created.add(emitter);
            return emitter;
        }
    }

    private TestService service;
    private StubBriefingService briefing;
    private FakeJdbc jdbc;

    @BeforeEach
    void setUp() {
        service = new TestService();
        briefing = new StubBriefingService();
        jdbc = new FakeJdbc();
        ReflectionTestUtils.setField(service, "briefingService", briefing);
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        Map<String, Object> latest = new LinkedHashMap<>();
        latest.put("notice_id", 100L);
        latest.put("title", "关于年终总结的通知");
        latest.put("modify_time", Timestamp.valueOf(LocalDateTime.of(2026, 12, 29, 9, 0)));
        jdbc.rows.add(latest);
    }

    @Test
    void subscribeSendsConnectedSnapshot() {
        service.subscribe(5L);
        assertEquals(1, service.connectedUsers());
        assertEquals(1, service.created.size());
        String event = service.created.get(0).events.get(0);
        assertTrue(event.contains("event:connected"), event);
        assertTrue(event.contains("关于年终总结的通知"), event);
        assertTrue(event.contains("unread=2"), event);
        assertTrue(event.contains("pendingTodo=4"), event);
    }

    @Test
    void pollEmitsUpdateOnlyWhenSnapshotChanges() {
        service.subscribe(5L);
        RecordingEmitter emitter = service.created.get(0);
        int baseline = emitter.events.size();

        service.poll();
        assertEquals(baseline, emitter.events.size());

        briefing.unread = 3;
        service.poll();
        assertEquals(baseline + 1, emitter.events.size());
        String update = emitter.events.get(baseline);
        assertTrue(update.contains("event:update"), update);
        assertTrue(update.contains("unread=3"), update);

        service.poll();
        assertEquals(baseline + 1, emitter.events.size());
    }

    @Test
    void pollEmitsUpdateWhenNewNoticeArrives() {
        service.subscribe(5L);
        RecordingEmitter emitter = service.created.get(0);
        int baseline = emitter.events.size();

        Map<String, Object> newer = new LinkedHashMap<>();
        newer.put("notice_id", 101L);
        newer.put("title", "新发布的考勤制度");
        newer.put("modify_time", Timestamp.valueOf(LocalDateTime.of(2026, 12, 29, 10, 0)));
        jdbc.rows.clear();
        jdbc.rows.add(newer);

        service.poll();
        assertEquals(baseline + 1, emitter.events.size());
        assertTrue(emitter.events.get(baseline).contains("新发布的考勤制度"));
    }

    @Test
    void failedEmitterIsRemovedAndUserCleanedUp() {
        service.subscribe(5L);
        RecordingEmitter emitter = service.created.get(0);
        emitter.fail = true;
        briefing.unread = 9;
        service.poll();
        assertEquals(0, service.connectedUsers());
    }

    @Test
    void snapshotIncludesPendingAttendanceFixesInPendingTodo() {
        StubBriefingService withFixes = new StubBriefingService() {
            @Override
            public Map<String, Object> collect(Long userId) {
                Map<String, Object> data = super.collect(userId);
                data.put("pendingAttendanceFixes", OaToolSupport.map("count", 2));
                return data;
            }
        };
        ReflectionTestUtils.setField(service, "briefingService", withFixes);
        Map<String, Object> snap = service.snapshot(5L);
        assertEquals(2, snap.get("pendingAttendanceFixes"));
        assertEquals(6, snap.get("pendingTodo"));
    }

    @Test
    void snapshotFallsBackWhenCountersFail() {
        StubBriefingService failing = new StubBriefingService() {
            @Override
            public Map<String, Object> collect(Long userId) {
                throw new IllegalStateException("db down");
            }
        };
        ReflectionTestUtils.setField(service, "briefingService", failing);
        Map<String, Object> snap = service.snapshot(5L);
        assertEquals(0, snap.get("unread"));
        assertEquals(0, snap.get("pendingTodo"));
        assertEquals(100L, snap.get("latestNoticeId"));
        assertEquals("关于年终总结的通知", snap.get("latestNoticeTitle"));
        assertEquals("2026-12-29 09:00", snap.get("latestNoticeTime"));
    }

    @Test
    void fingerprintChangesWithCountersAndLatestNotice() {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("unread", 1);
        a.put("pendingTasks", 2);
        a.put("pendingApprovals", 3);
        a.put("overdueTasks", 0);
        a.put("latestNoticeId", 10L);
        a.put("timestamp", 1L);
        Map<String, Object> b = new LinkedHashMap<>(a);
        b.put("timestamp", 999L);
        assertEquals(NotificationStreamService.fingerprint(a), NotificationStreamService.fingerprint(b));
        b.put("latestNoticeId", 11L);
        assertNotEquals(NotificationStreamService.fingerprint(a), NotificationStreamService.fingerprint(b));
        assertFalse(NotificationStreamService.fingerprint(a).isEmpty());
    }
}
