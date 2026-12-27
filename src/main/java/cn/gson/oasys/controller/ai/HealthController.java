package cn.gson.oasys.controller.ai;

import java.lang.management.ManagementFactory;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import cn.gson.oasys.ai.llm.LlmGateway;

/**
 * Lightweight health endpoint for container orchestration and uptime checks.
 */
@RestController
@RequestMapping("/api")
public class HealthController {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private LlmGateway llmGateway;

    @Value("${app.version:1.0.0}")
    private String version;

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        boolean db = false;
        try {
            Integer one = jdbc.queryForObject("SELECT 1", Integer.class);
            db = one != null && one == 1;
        } catch (Exception ignored) {
            db = false;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", db ? "UP" : "DEGRADED");
        result.put("db", db);
        result.put("aiConfigured", llmGateway.isConfigured());
        result.put("version", version);
        result.put("uptimeSeconds", ManagementFactory.getRuntimeMXBean().getUptime() / 1000);
        result.put("time", System.currentTimeMillis());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }
}
