package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.sun.net.httpserver.HttpServer;

class MonitorAlertServiceTest {

    private SystemMonitorService monitor;
    private MonitorAlertService service;
    private HttpServer server;
    private final List<String> received = new ArrayList<>();
    private volatile int responseStatus = 200;

    @BeforeEach
    void setUp() throws Exception {
        monitor = mock(SystemMonitorService.class);
        service = new MonitorAlertService();
        ReflectionTestUtils.setField(service, "monitorService", monitor);
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "webhookUrl", "");
        ReflectionTestUtils.setField(service, "heapThreshold", 85);
        ReflectionTestUtils.setField(service, "cooldownMinutes", 30);
        ReflectionTestUtils.setField(service, "timeoutMs", 2000);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private String startWebhook() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hook", exchange -> {
            byte[] body = readAll(exchange.getRequestBody());
            synchronized (received) {
                received.add(new String(body, StandardCharsets.UTF_8));
            }
            exchange.sendResponseHeaders(responseStatus, -1);
            exchange.close();
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/hook";
    }

    private byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private Map<String, Object> status(int heap, boolean dbOk, long todayCalls, long successRate, boolean jobOk) {
        Map<String, Object> status = new LinkedHashMap<>();
        Map<String, Object> app = new LinkedHashMap<>();
        app.put("heapUsedPercent", heap);
        app.put("heapUsedMb", heap);
        app.put("heapMaxMb", 100);
        app.put("version", "1.0.0");
        status.put("app", app);
        Map<String, Object> db = new LinkedHashMap<>();
        db.put("ok", dbOk);
        db.put("error", dbOk ? "" : "db down");
        db.put("latencyMs", 3);
        db.put("counts", new LinkedHashMap<>());
        status.put("db", db);
        Map<String, Object> realtime = new LinkedHashMap<>();
        realtime.put("sseUsers", 0);
        realtime.put("sseConnections", 0);
        status.put("realtime", realtime);
        Map<String, Object> ai = new LinkedHashMap<>();
        ai.put("todayCalls", todayCalls);
        ai.put("todaySuccessRate", successRate);
        status.put("ai", ai);
        List<Map<String, Object>> jobs = new ArrayList<>();
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("name", "智能采集");
        job.put("ran", true);
        job.put("ok", jobOk);
        job.put("detail", jobOk ? "ok" : "timeout");
        jobs.add(job);
        status.put("jobs", jobs);
        return status;
    }

    @Test
    @SuppressWarnings("unchecked")
    void evaluateDispatchesAlertsAndDedupesWithinCooldown() throws Exception {
        ReflectionTestUtils.setField(service, "webhookUrl", startWebhook());
        when(monitor.status()).thenReturn(status(92, true, 10, 50, false));

        Map<String, Object> first = service.evaluateNow();
        assertEquals(true, first.get("success"));
        assertEquals(3, first.get("activeCount"));
        assertEquals(3, first.get("dispatched"));
        assertEquals(3, received.size());
        assertTrue(received.get(0).contains("\"type\":\"oasys.alert\""));
        assertTrue(received.get(0).contains("\"version\":\"1.0.0\""));

        Map<String, Object> summary = service.summary();
        assertEquals(true, summary.get("webhookConfigured"));
        assertEquals(3, ((List<?>) summary.get("active")).size());
        assertEquals(3, ((List<?>) summary.get("recent")).size());
        assertEquals(3L, summary.get("totalAlerts"));
        Map<String, Object> event = ((List<Map<String, Object>>) summary.get("recent")).get(0);
        assertEquals(true, event.get("delivered"));
        assertEquals(true, event.get("webhookConfigured"));

        String metrics = service.prometheusLines();
        assertTrue(metrics.contains("oasys_alert_webhook_configured 1"));
        assertTrue(metrics.contains("oasys_alert_notifications_total 3"));
        assertTrue(metrics.contains("oasys_alert_active{key=\"heap\",level=\"warning\"} 1"));
        assertTrue(metrics.contains("oasys_alert_active{key=\"ai_success\",level=\"warning\"} 1"));
        assertTrue(metrics.contains("oasys_alert_active{key=\"job:智能采集\",level=\"warning\"} 1"));

        Map<String, Object> second = service.evaluateNow();
        assertEquals(3, second.get("activeCount"));
        assertEquals(0, second.get("dispatched"));
        assertEquals(3, received.size());
        assertEquals(3L, service.summary().get("totalAlerts"));

        when(monitor.status()).thenReturn(status(10, true, 10, 100, true));
        Map<String, Object> cleared = service.evaluateNow();
        assertEquals(0, cleared.get("activeCount"));
        assertEquals(0, ((List<?>) service.summary().get("active")).size());

        when(monitor.status()).thenReturn(status(92, true, 10, 100, true));
        Map<String, Object> again = service.evaluateNow();
        assertEquals(1, again.get("dispatched"));
        assertEquals(4, received.size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void dbFailureTriggersCriticalAlertWithoutWebhook() {
        when(monitor.status()).thenReturn(status(10, false, 10, 100, true));
        Map<String, Object> result = service.evaluateNow();
        assertEquals(1, result.get("activeCount"));
        assertEquals(1, result.get("dispatched"));

        Map<String, Object> summary = service.summary();
        assertEquals(false, summary.get("webhookConfigured"));
        assertEquals("", summary.get("webhookUrl"));
        Map<String, Object> active = ((List<Map<String, Object>>) summary.get("active")).get(0);
        assertEquals("db", active.get("key"));
        assertEquals("critical", active.get("level"));
        assertTrue(String.valueOf(active.get("message")).contains("db down"));

        Map<String, Object> event = ((List<Map<String, Object>>) summary.get("recent")).get(0);
        assertEquals(false, event.get("delivered"));
        assertEquals(false, event.get("webhookConfigured"));
        assertTrue(service.prometheusLines().contains("oasys_alert_webhook_configured 0"));
    }

    @Test
    void testAlertDeliversToWebhookAndRecordsHistory() throws Exception {
        ReflectionTestUtils.setField(service, "webhookUrl", startWebhook());
        Map<String, Object> result = service.sendTest(7L);
        assertEquals(true, result.get("success"));
        assertEquals(true, result.get("delivered"));
        assertEquals(true, result.get("webhookConfigured"));
        assertEquals("测试告警已发送到 Webhook", result.get("message"));
        assertEquals(1, received.size());
        assertTrue(received.get(0).contains("\"key\":\"test\""));
        assertTrue(received.get(0).contains("7"));
        assertEquals(1L, service.summary().get("totalAlerts"));
    }

    @Test
    void testAlertWithoutWebhookIsRecordedOnly() {
        Map<String, Object> result = service.sendTest(7L);
        assertEquals(true, result.get("success"));
        assertEquals(false, result.get("delivered"));
        assertEquals(false, result.get("webhookConfigured"));
        assertTrue(String.valueOf(result.get("message")).contains("未配置"));
        assertEquals(1L, service.summary().get("totalAlerts"));
    }

    @Test
    void webhookFailureIsReported() throws Exception {
        ReflectionTestUtils.setField(service, "webhookUrl", startWebhook());
        responseStatus = 500;
        Map<String, Object> result = service.sendTest(7L);
        assertEquals(false, result.get("delivered"));
        assertTrue(String.valueOf(result.get("message")).contains("发送失败"));
        Map<String, Object> recent = ((List<Map<String, Object>>) service.summary().get("recent")).get(0);
        assertEquals(false, recent.get("delivered"));
        assertFalse(String.valueOf(recent.get("error")).isEmpty());
    }

    @Test
    void maskWebhookHidesQueryAndLongPath() {
        ReflectionTestUtils.setField(service, "webhookUrl",
                "https://oapi.dingtalk.com/robot/send/very/long/path/segment?access_token=secret-token");
        String masked = String.valueOf(service.summary().get("webhookUrl"));
        assertFalse(masked.contains("secret-token"));
        assertFalse(masked.contains("access_token"));
        assertTrue(masked.contains("oapi.dingtalk.com"));
        assertTrue(masked.endsWith("?***"));
    }
}
