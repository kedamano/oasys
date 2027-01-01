package cn.gson.oasys.controller.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.service.MonitorAlertService;
import cn.gson.oasys.ai.service.SystemMonitorService;

class MetricsControllerTest {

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

    private MetricsController controller;
    private SystemMonitorService monitorService;
    private MonitorAlertService alertService;
    private FakeJdbc jdbc;

    @BeforeEach
    void setUp() {
        controller = new MetricsController();
        monitorService = mock(SystemMonitorService.class);
        alertService = mock(MonitorAlertService.class);
        jdbc = new FakeJdbc();
        jdbc.roles.put(1L, 1L);
        jdbc.roles.put(5L, 8L);
        when(monitorService.prometheus()).thenReturn("# TYPE oasys_up gauge\noasys_up 1\n");
        when(alertService.prometheusLines()).thenReturn("oasys_alert_webhook_configured 0\n");
        ReflectionTestUtils.setField(controller, "monitorService", monitorService);
        ReflectionTestUtils.setField(controller, "alertService", alertService);
        ReflectionTestUtils.setField(controller, "jdbc", jdbc);
        ReflectionTestUtils.setField(controller, "metricsToken", "s3cret-token");
    }

    private MockHttpServletRequest requestWithUser(Long userId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (userId != null) {
            request.getSession(true).setAttribute("userId", userId);
        }
        return request;
    }

    @Test
    void bearerTokenIsAccepted() {
        ResponseEntity<String> response = controller.prometheus("Bearer s3cret-token", null, requestWithUser(null));
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().contains("oasys_up 1"));
        assertTrue(response.getBody().contains("oasys_alert_webhook_configured 0"));
        assertTrue(String.valueOf(response.getHeaders().getContentType()).contains("text/plain"));
    }

    @Test
    void queryTokenIsAccepted() {
        ResponseEntity<String> response = controller.prometheus(null, "s3cret-token", requestWithUser(null));
        assertEquals(HttpStatus.OK, response.getStatusCode());
    }

    @Test
    void managerSessionIsAcceptedWithoutToken() {
        ResponseEntity<String> response = controller.prometheus(null, null, requestWithUser(1L));
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().contains("oasys_up 1"));
    }

    @Test
    void nonManagerSessionIsForbidden() {
        ResponseEntity<String> response = controller.prometheus(null, null, requestWithUser(5L));
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertFalse(response.getBody().contains("oasys_up 1"));
    }

    @Test
    void anonymousAndWrongTokenAreForbidden() {
        ResponseEntity<String> anonymous = controller.prometheus(null, null, requestWithUser(null));
        assertEquals(HttpStatus.FORBIDDEN, anonymous.getStatusCode());
        ResponseEntity<String> wrong = controller.prometheus("Bearer wrong", null, requestWithUser(null));
        assertEquals(HttpStatus.FORBIDDEN, wrong.getStatusCode());
    }

    @Test
    void emptyTokenConfigRequiresManagerSession() {
        ReflectionTestUtils.setField(controller, "metricsToken", "");
        assertEquals(HttpStatus.FORBIDDEN,
                controller.prometheus(null, null, requestWithUser(null)).getStatusCode());
        assertEquals(HttpStatus.OK,
                controller.prometheus(null, null, requestWithUser(1L)).getStatusCode());
    }
}
