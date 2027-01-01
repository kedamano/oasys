package cn.gson.oasys.controller.ai;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import cn.gson.oasys.ai.service.MonitorAlertService;
import cn.gson.oasys.ai.service.SystemMonitorService;

/**
 * Admin-only runtime monitor endpoints backing the "系统监控" tab in the admin
 * console, including Prometheus export and alert management.
 */
@RestController
@RequestMapping("/api/workspace/admin")
public class SystemMonitorController {

    private static final MediaType PROMETHEUS = MediaType.parseMediaType("text/plain; version=0.0.4; charset=utf-8");

    @Autowired
    private SystemMonitorService monitorService;

    @Autowired
    private MonitorAlertService alertService;

    @Autowired
    private JdbcTemplate jdbc;

    @GetMapping("/system-status")
    public Map<String, Object> status(@SessionAttribute("userId") Long userId) {
        if (!isManager(userId)) {
            return denied();
        }
        Map<String, Object> result = monitorService.status();
        result.put("alerts", alertService.summary());
        return result;
    }

    @GetMapping(value = "/metrics/prometheus", produces = "text/plain; version=0.0.4; charset=utf-8")
    public ResponseEntity<String> prometheus(@SessionAttribute("userId") Long userId) {
        if (!isManager(userId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .contentType(MediaType.parseMediaType("text/plain; charset=utf-8"))
                    .body("# forbidden\n");
        }
        return ResponseEntity.ok().contentType(PROMETHEUS)
                .body(monitorService.prometheus() + alertService.prometheusLines());
    }

    @PostMapping("/monitor/test-alert")
    public Map<String, Object> testAlert(@SessionAttribute("userId") Long userId) {
        if (!isManager(userId)) {
            return denied();
        }
        return alertService.sendTest(userId);
    }

    @PostMapping("/monitor/check-alerts")
    public Map<String, Object> checkAlerts(@SessionAttribute("userId") Long userId) {
        if (!isManager(userId)) {
            return denied();
        }
        return alertService.evaluateNow();
    }

    private Map<String, Object> denied() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", false);
        result.put("message", "无权限访问管理后台");
        return result;
    }

    private boolean isManager(Long userId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT role_id FROM aoa_user WHERE user_id = ?", userId);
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
}
