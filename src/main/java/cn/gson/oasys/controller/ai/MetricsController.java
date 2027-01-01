package cn.gson.oasys.controller.ai;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import cn.gson.oasys.ai.service.MonitorAlertService;
import cn.gson.oasys.ai.service.SystemMonitorService;

/**
 * Prometheus scrape endpoint for external monitoring systems. Access requires
 * either the configured METRICS_TOKEN (Authorization: Bearer or ?token=) or an
 * authenticated manager session; requests without credentials are rejected
 * with 403.
 */
@RestController
@RequestMapping("/api")
public class MetricsController {

    private static final MediaType PROMETHEUS = MediaType.parseMediaType("text/plain; version=0.0.4; charset=utf-8");

    @Autowired
    private SystemMonitorService monitorService;

    @Autowired
    private MonitorAlertService alertService;

    @Autowired
    private JdbcTemplate jdbc;

    @Value("${app.metrics.token:}")
    private String metricsToken;

    @GetMapping(value = "/metrics/prometheus", produces = "text/plain; version=0.0.4; charset=utf-8")
    public ResponseEntity<String> prometheus(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(value = "token", required = false) String token,
            HttpServletRequest request) {
        if (!authorized(authorization, token, request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .contentType(MediaType.parseMediaType("text/plain; charset=utf-8"))
                    .body("# forbidden: provide METRICS_TOKEN bearer token or sign in as an administrator\n");
        }
        return ResponseEntity.ok().contentType(PROMETHEUS)
                .body(monitorService.prometheus() + alertService.prometheusLines());
    }

    private boolean authorized(String authorization, String token, HttpServletRequest request) {
        String configured = metricsToken == null ? "" : metricsToken.trim();
        if (!configured.isEmpty()) {
            String bearer = "";
            if (authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
                bearer = authorization.substring(7).trim();
            }
            if (matches(configured, bearer) || matches(configured, token == null ? "" : token.trim())) {
                return true;
            }
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return false;
        }
        Object userId = session.getAttribute("userId");
        if (!(userId instanceof Number)) {
            return false;
        }
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT role_id FROM aoa_user WHERE user_id = ?", ((Number) userId).longValue());
            if (rows.isEmpty()) {
                return false;
            }
            Object value = rows.get(0).get("role_id");
            long roleId = value instanceof Number ? ((Number) value).longValue() : Long.parseLong(String.valueOf(value));
            return roleId <= 4L;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean matches(String expected, String provided) {
        if (expected.isEmpty() || provided == null || provided.isEmpty()) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8));
    }
}
