package cn.gson.oasys.ai.service;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSON;

/**
 * Rule-based monitoring alerts for the admin console. Evaluates the runtime
 * snapshot from {@link SystemMonitorService}, deduplicates active alerts with a
 * cooldown, records recent notifications in memory and delivers them to a
 * configured webhook (DingTalk / WeCom / Feishu / generic JSON).
 */
@Service
public class MonitorAlertService {

    private static final Logger log = LoggerFactory.getLogger(MonitorAlertService.class);
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int HISTORY_LIMIT = 50;

    @Autowired
    private SystemMonitorService monitorService;

    @Value("${app.monitor.alert.enabled:true}")
    private boolean enabled;

    @Value("${app.monitor.alert.webhook-url:}")
    private String webhookUrl;

    @Value("${app.monitor.alert.heap-threshold:85}")
    private int heapThreshold;

    @Value("${app.monitor.alert.cooldown-minutes:30}")
    private int cooldownMinutes;

    @Value("${app.monitor.alert.timeout-ms:5000}")
    private int timeoutMs;

    private final Map<String, Long> lastSent = new LinkedHashMap<>();
    private final Deque<Map<String, Object>> history = new ArrayDeque<>();
    private final AtomicLong totalAlerts = new AtomicLong();

    @Scheduled(fixedDelayString = "${app.monitor.alert.check-ms:60000}",
            initialDelayString = "${app.monitor.alert.check-ms:60000}")
    public void scheduledCheck() {
        if (!enabled) {
            return;
        }
        try {
            evaluateNow();
        } catch (Exception e) {
            log.warn("监控告警检查失败: {}", e.getMessage());
        }
    }

    public synchronized Map<String, Object> evaluateNow() {
        List<Alert> alerts = currentAlerts();
        Set<String> activeKeys = new HashSet<>();
        for (Alert alert : alerts) {
            activeKeys.add(alert.key);
        }
        lastSent.keySet().removeIf(key -> !activeKeys.contains(key));

        long now = System.currentTimeMillis();
        long cooldownMs = Math.max(0, cooldownMinutes) * 60_000L;
        int dispatched = 0;
        for (Alert alert : alerts) {
            Long previous = lastSent.get(alert.key);
            if (previous != null && now - previous < cooldownMs) {
                continue;
            }
            dispatch(alert);
            lastSent.put(alert.key, now);
            dispatched++;
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("checkedAt", LocalDateTime.now().format(DT));
        result.put("activeCount", alerts.size());
        result.put("dispatched", dispatched);
        if (alerts.isEmpty()) {
            result.put("message", "检查完成，当前没有活跃告警");
        } else {
            result.put("message", "发现 " + alerts.size() + " 项活跃告警，本次通知 " + dispatched + " 条");
        }
        return result;
    }

    public synchronized Map<String, Object> sendTest(Long userId) {
        Alert alert = new Alert("test", "info", "测试告警",
                "这是一条来自 OASYS 系统监控的测试告警（操作人用户 ID: " + userId + "）");
        Map<String, Object> event = dispatch(alert);
        boolean configured = isWebhookConfigured();
        boolean delivered = Boolean.TRUE.equals(event.get("delivered"));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("delivered", delivered);
        result.put("webhookConfigured", configured);
        if (!configured) {
            result.put("message", "未配置 Webhook，已记录测试告警");
        } else if (delivered) {
            result.put("message", "测试告警已发送到 Webhook");
        } else {
            result.put("message", "测试告警发送失败：" + event.get("error"));
        }
        return result;
    }

    public synchronized Map<String, Object> summary() {
        List<Alert> active = currentAlerts();
        List<Map<String, Object>> activeRows = new ArrayList<>();
        for (Alert alert : active) {
            activeRows.add(alert.toMap());
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("enabled", enabled);
        summary.put("webhookConfigured", isWebhookConfigured());
        summary.put("webhookUrl", maskWebhook(webhookUrl));
        summary.put("heapThreshold", heapThreshold);
        summary.put("cooldownMinutes", cooldownMinutes);
        summary.put("totalAlerts", totalAlerts.get());
        summary.put("active", activeRows);
        summary.put("recent", new ArrayList<>(history));
        return summary;
    }

    public synchronized String prometheusLines() {
        List<Alert> active = currentAlerts();
        StringBuilder sb = new StringBuilder(512);
        sb.append("# HELP oasys_alert_webhook_configured Whether an alert webhook URL is configured\n");
        sb.append("# TYPE oasys_alert_webhook_configured gauge\n");
        sb.append("oasys_alert_webhook_configured ").append(isWebhookConfigured() ? 1 : 0).append('\n');
        sb.append("# HELP oasys_alert_notifications_total Total alert notifications recorded\n");
        sb.append("# TYPE oasys_alert_notifications_total counter\n");
        sb.append("oasys_alert_notifications_total ").append(totalAlerts.get()).append('\n');
        sb.append("# HELP oasys_alert_active Currently firing monitoring alerts\n");
        sb.append("# TYPE oasys_alert_active gauge\n");
        for (Alert alert : active) {
            sb.append("oasys_alert_active{key=\"").append(escape(alert.key))
                    .append("\",level=\"").append(escape(alert.level)).append("\"} 1\n");
        }
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private List<Alert> currentAlerts() {
        List<Alert> alerts = new ArrayList<>();
        Map<String, Object> status;
        try {
            status = monitorService.status();
        } catch (Exception e) {
            alerts.add(new Alert("monitor", "critical", "系统监控异常", "无法读取系统状态：" + truncate(e.getMessage(), 160)));
            return alerts;
        }

        Map<String, Object> app = map(status.get("app"));
        double heapPercent = number(app.get("heapUsedPercent"));
        if (heapPercent >= heapThreshold) {
            alerts.add(new Alert("heap", "warning", "堆内存使用率过高",
                    "当前堆内存使用率 " + formatNumber(heapPercent) + "%（阈值 " + heapThreshold + "%）"));
        }

        Map<String, Object> db = map(status.get("db"));
        if (!Boolean.TRUE.equals(db.get("ok"))) {
            String error = str(db.get("error"));
            alerts.add(new Alert("db", "critical", "数据库连接异常",
                    error.isEmpty() ? "数据库健康检查未通过" : "数据库健康检查失败：" + truncate(error, 160)));
        }

        Map<String, Object> ai = map(status.get("ai"));
        long todayCalls = (long) number(ai.get("todayCalls"));
        double successRate = number(ai.get("todaySuccessRate"));
        if (todayCalls >= 5 && successRate < 80) {
            alerts.add(new Alert("ai_success", "warning", "AI 调用成功率偏低",
                    "今日 AI 调用 " + todayCalls + " 次，成功率 " + formatNumber(successRate) + "%（低于 80%）"));
        }

        for (Map<String, Object> job : list(status.get("jobs"))) {
            String name = str(job.get("name"));
            boolean ran = Boolean.TRUE.equals(job.get("ran"));
            if (ran && Boolean.FALSE.equals(job.get("ok"))) {
                String detail = str(job.get("detail"));
                alerts.add(new Alert("job:" + name, "warning", "定时任务执行失败：" + name,
                        detail.isEmpty() ? "最近一次执行未成功" : truncate(detail, 200)));
            }
        }
        return alerts;
    }

    private Map<String, Object> dispatch(Alert alert) {
        boolean configured = isWebhookConfigured();
        boolean delivered = false;
        String error = "";
        if (configured) {
            try {
                delivered = postWebhook(alert);
                if (!delivered) {
                    error = "Webhook 返回非 2xx 状态";
                }
            } catch (Exception e) {
                error = truncate(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), 160);
            }
        }
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("time", LocalDateTime.now().format(DT));
        event.put("key", alert.key);
        event.put("level", alert.level);
        event.put("title", alert.title);
        event.put("message", alert.message);
        event.put("webhookConfigured", configured);
        event.put("delivered", delivered);
        event.put("error", error);
        synchronized (history) {
            history.addFirst(event);
            while (history.size() > HISTORY_LIMIT) {
                history.removeLast();
            }
        }
        totalAlerts.incrementAndGet();
        if (configured && !delivered) {
            log.warn("告警 Webhook 投递失败 [{}]: {}", alert.key, error);
        } else if (!"test".equals(alert.key)) {
            log.warn("监控告警 [{}] {}: {}", alert.level, alert.title, alert.message);
        }
        return event;
    }

    private boolean postWebhook(Alert alert) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "oasys.alert");
        payload.put("source", "OASYS");
        payload.put("level", alert.level);
        payload.put("key", alert.key);
        payload.put("title", alert.title);
        payload.put("message", alert.message);
        payload.put("time", LocalDateTime.now().format(DT));
        payload.put("version", "1.0.0");
        byte[] body = JSON.toJSONString(payload).getBytes(StandardCharsets.UTF_8);

        HttpURLConnection connection = (HttpURLConnection) new URL(webhookUrl.trim()).openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(Math.max(1000, timeoutMs));
            connection.setReadTimeout(Math.max(1000, timeoutMs));
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("User-Agent", "OASYS-Monitor/1.0");
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body);
            }
            int status = connection.getResponseCode();
            return status >= 200 && status < 300;
        } finally {
            connection.disconnect();
        }
    }

    private boolean isWebhookConfigured() {
        return webhookUrl != null && !webhookUrl.trim().isEmpty();
    }

    private String maskWebhook(String url) {
        if (url == null || url.trim().isEmpty()) {
            return "";
        }
        try {
            URI uri = URI.create(url.trim());
            String scheme = uri.getScheme() == null ? "http" : uri.getScheme();
            String host = uri.getHost() == null ? "" : uri.getHost();
            String port = uri.getPort() > 0 ? ":" + uri.getPort() : "";
            String path = uri.getPath() == null ? "" : uri.getPath();
            if (path.length() > 24) {
                path = path.substring(0, 24) + "…";
            }
            String query = uri.getQuery() == null ? "" : "?***";
            return scheme + "://" + host + port + path + query;
        } catch (Exception e) {
            return "***";
        }
    }

    private String escape(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    private double number(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        try {
            return value == null ? 0 : Double.parseDouble(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private String formatNumber(double value) {
        if (value == Math.rint(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(Math.round(value * 10.0) / 10.0);
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        return text.length() > max ? text.substring(0, max) : text;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> map(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> list(Object value) {
        return value instanceof List ? (List<Map<String, Object>>) value : new ArrayList<>();
    }

    private static class Alert {
        final String key;
        final String level;
        final String title;
        final String message;

        Alert(String key, String level, String title, String message) {
            this.key = key;
            this.level = level;
            this.title = title;
            this.message = message;
        }

        Map<String, Object> toMap() {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("key", key);
            row.put("level", level);
            row.put("title", title);
            row.put("message", message);
            return row;
        }
    }
}
