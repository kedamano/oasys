package cn.gson.oasys.controller.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.service.MonitorAlertService;
import cn.gson.oasys.ai.service.SystemMonitorService;

class SystemMonitorControllerTest {

    static class FakeJdbc extends JdbcTemplate {
        final Map<Long, Long> roles = new LinkedHashMap<>();

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            List<Map<String, Object>> rows = new ArrayList<>();
            if (args != null && args.length > 0 && args[0] instanceof Number) {
                Long role = roles.get(((Number) args[0]).longValue());
                if (role != null) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("role_id", role);
                    rows.add(row);
                }
            }
            return rows;
        }
    }

    private SystemMonitorController controller;
    private SystemMonitorService monitorService;
    private MonitorAlertService alertService;
    private FakeJdbc jdbc;

    @BeforeEach
    void setUp() {
        controller = new SystemMonitorController();
        monitorService = mock(SystemMonitorService.class);
        alertService = mock(MonitorAlertService.class);
        jdbc = new FakeJdbc();
        jdbc.roles.put(1L, 1L);
        jdbc.roles.put(5L, 8L);
        ReflectionTestUtils.setField(controller, "monitorService", monitorService);
        ReflectionTestUtils.setField(controller, "alertService", alertService);
        ReflectionTestUtils.setField(controller, "jdbc", jdbc);
    }

    @Test
    @SuppressWarnings("unchecked")
    void statusIncludesAlertSummaryForManager() {
        Map<String, Object> base = new LinkedHashMap<>();
        base.put("success", true);
        base.put("generatedAt", "2027-01-01 18:00:00");
        when(monitorService.status()).thenReturn(base);
        Map<String, Object> alertSummary = new LinkedHashMap<>();
        alertSummary.put("enabled", true);
        alertSummary.put("webhookConfigured", false);
        alertSummary.put("active", new ArrayList<>());
        when(alertService.summary()).thenReturn(alertSummary);

        Map<String, Object> result = controller.status(1L);
        assertEquals(true, result.get("success"));
        assertEquals(alertSummary, result.get("alerts"));
        verify(alertService).summary();
    }

    @Test
    void nonManagerIsDeniedForAllEndpoints() {
        Map<String, Object> status = controller.status(5L);
        assertEquals(false, status.get("success"));
        verify(monitorService, never()).status();

        ResponseEntity<String> prometheus = controller.prometheus(5L);
        assertEquals(HttpStatus.FORBIDDEN, prometheus.getStatusCode());
        assertTrue(prometheus.getBody().contains("forbidden"));

        assertEquals(false, controller.testAlert(5L).get("success"));
        assertEquals(false, controller.checkAlerts(5L).get("success"));
        verify(alertService, never()).sendTest(5L);
        verify(alertService, never()).evaluateNow();
    }

    @Test
    void testAndCheckEndpointsDelegateForManager() {
        Map<String, Object> testResult = new LinkedHashMap<>();
        testResult.put("success", true);
        testResult.put("message", "测试告警已发送到 Webhook");
        when(alertService.sendTest(1L)).thenReturn(testResult);
        Map<String, Object> checkResult = new LinkedHashMap<>();
        checkResult.put("success", true);
        checkResult.put("activeCount", 0);
        when(alertService.evaluateNow()).thenReturn(checkResult);
        when(monitorService.prometheus()).thenReturn("oasys_up 1\n");
        when(alertService.prometheusLines()).thenReturn("oasys_alert_webhook_configured 0\n");

        Map<String, Object> test = controller.testAlert(1L);
        assertEquals(true, test.get("success"));
        assertEquals("测试告警已发送到 Webhook", test.get("message"));
        verify(alertService).sendTest(1L);
        Map<String, Object> check = controller.checkAlerts(1L);
        assertEquals(0, check.get("activeCount"));
        verify(alertService).evaluateNow();

        ResponseEntity<String> prometheus = controller.prometheus(1L);
        assertEquals(HttpStatus.OK, prometheus.getStatusCode());
        assertTrue(prometheus.getBody().contains("oasys_up 1"));
        assertTrue(prometheus.getBody().contains("oasys_alert_webhook_configured 0"));
    }
}
