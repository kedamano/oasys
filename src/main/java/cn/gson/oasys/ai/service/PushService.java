package cn.gson.oasys.ai.service;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.agent.AiAgentService;
import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * Proactive push: scheduled daily briefings and due reminders delivered to
 * in-app notices, internal mail and an optional IM webhook.
 */
@Service
public class PushService {

    private static final Logger logger = LoggerFactory.getLogger(PushService.class);
    private static final List<String> CHANNELS = Arrays.asList("inbox", "mail", "webhook");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AiAgentService agentService;

    @Autowired
    private ReminderService reminderService;

    @Autowired
    private OaToolSupport support;

    @Value("${ai.push.enabled:true}")
    private boolean enabled;

    @Value("${ai.push.webhook-url:}")
    private String webhookUrl;

    @Value("${ai.push.webhook-type:generic}")
    private String webhookType;

    // ------------------------------------------------------------------
    // Scheduled jobs
    // ------------------------------------------------------------------

    @Scheduled(cron = "${ai.push.briefing-cron:0 0 8 * * ?}")
    public void scheduledBriefing() {
        if (!enabled) {
            JobRuns.mark("每日简报推送", true, "推送开关已关闭，跳过");
            return;
        }
        long start = System.currentTimeMillis();
        int processed = 0;
        int failed = 0;
        for (Long userId : activeUserIds()) {
            try {
                pushBriefing(userId, null, true);
                processed++;
            } catch (Exception e) {
                failed++;
                logger.warn("Scheduled briefing push failed for user {}: {}", userId, e.getMessage());
            }
        }
        JobRuns.mark("每日简报推送", failed == 0, "已处理 " + processed + " 人" + (failed > 0 ? "，失败 " + failed + " 人" : ""),
                System.currentTimeMillis() - start);
    }

    @Scheduled(cron = "${ai.push.reminder-cron:0 0 9,14,18 * * ?}")
    public void scheduledReminders() {
        if (!enabled) {
            JobRuns.mark("待办提醒推送", true, "推送开关已关闭，跳过");
            return;
        }
        long start = System.currentTimeMillis();
        int processed = 0;
        int failed = 0;
        for (Long userId : activeUserIds()) {
            try {
                pushReminders(userId, null, true);
                processed++;
            } catch (Exception e) {
                failed++;
                logger.warn("Scheduled reminder push failed for user {}: {}", userId, e.getMessage());
            }
        }
        JobRuns.mark("待办提醒推送", failed == 0, "已处理 " + processed + " 人" + (failed > 0 ? "，失败 " + failed + " 人" : ""),
                System.currentTimeMillis() - start);
    }

    // ------------------------------------------------------------------
    // Push operations
    // ------------------------------------------------------------------

    public Map<String, Object> pushBriefing(Long userId, List<String> requestedChannels, boolean scheduled) {
        Map<String, Object> settings = settings(userId);
        List<String> channels = resolveChannels(requestedChannels, settings, "briefing");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", "briefing");
        if (channels.isEmpty()) {
            result.put("success", true);
            result.put("skipped", true);
            result.put("message", "未开启每日简报推送或未选择推送渠道");
            result.put("results", new ArrayList<>());
            return result;
        }
        Map<String, Object> briefing = agentService.briefing(userId);
        String summary = String.valueOf(briefing.getOrDefault("summary", ""));
        Map<String, Object> data = castMap(briefing.get("data"));
        String date = String.valueOf(data.getOrDefault("date", OaToolSupport.formatDate(new Date())));
        String title = "【AI 助理】每日工作简报 · " + date;
        String content = summary + "\n\n---\n由 OASYS AI 助理生成（" + ("ai".equals(briefing.get("generatedBy")) ? "AI 模型" : "规则版") + "）";
        result.put("title", title);
        result.put("content", content);
        result.put("results", deliver(userId, "briefing", title, content, channels, scheduled));
        result.put("success", true);
        return result;
    }

    public Map<String, Object> pushReminders(Long userId, List<String> requestedChannels, boolean scheduled) {
        Map<String, Object> settings = settings(userId);
        List<String> channels = resolveChannels(requestedChannels, settings, "reminder");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", "reminder");
        if (channels.isEmpty()) {
            result.put("success", true);
            result.put("skipped", true);
            result.put("message", "未开启待办提醒推送或未选择推送渠道");
            result.put("results", new ArrayList<>());
            return result;
        }
        List<Map<String, Object>> reminders = reminderService.collect(userId);
        if (reminders == null || reminders.isEmpty()) {
            result.put("success", true);
            result.put("skipped", true);
            result.put("message", "当前没有需要提醒的事项");
            result.put("results", new ArrayList<>());
            return result;
        }
        String date = OaToolSupport.formatDate(new Date());
        String title = "【AI 助理】待办提醒 · " + date;
        StringBuilder sb = new StringBuilder();
        sb.append("### 待办提醒（").append(reminders.size()).append(" 项）\n\n");
        for (Map<String, Object> reminder : reminders) {
            sb.append("- **").append(reminder.get("title")).append("**：").append(reminder.get("description")).append("\n");
        }
        String content = sb.toString();
        result.put("title", title);
        result.put("content", content);
        result.put("results", deliver(userId, "reminder", title, content, channels, scheduled));
        result.put("success", true);
        return result;
    }

    private List<Map<String, Object>> deliver(Long userId, String type, String title, String content,
            List<String> channels, boolean scheduled) {
        List<Map<String, Object>> results = new ArrayList<>();
        for (String channel : channels) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("channel", channel);
            if (scheduled && alreadyPushed(userId, type, channel)) {
                item.put("status", "skipped");
                item.put("message", "今日已推送");
                results.add(item);
                continue;
            }
            try {
                switch (channel) {
                    case "inbox":
                        deliverInbox(userId, title, content);
                        break;
                    case "mail":
                        deliverMail(userId, title, content);
                        break;
                    case "webhook":
                        deliverWebhook(userId, type, title, content);
                        break;
                    default:
                        throw new IllegalArgumentException("不支持的推送渠道: " + channel);
                }
                item.put("status", "success");
                log(userId, type, channel, title, content, "success", null);
            } catch (Exception e) {
                item.put("status", "failed");
                item.put("message", e.getMessage());
                log(userId, type, channel, title, content, "failed", e.getMessage());
            }
            results.add(item);
        }
        return results;
    }

    private void deliverInbox(Long userId, String title, String content) {
        String noticeTitle = title == null ? "" : (title.length() > 255 ? title.substring(0, 252) + "..." : title);
        String noticeContent = content == null ? "" : (content.length() > 255 ? content.substring(0, 252) + "..." : content);
        Long noticeId = insert(
                "INSERT INTO aoa_notice_list (title, content, modify_time, notice_time, status_id, type_id, user_id, is_top) "
                        + "VALUES (?, ?, NOW(), NOW(), 14, 10, ?, 0)",
                noticeTitle, noticeContent, userId);
        if (noticeId == null) {
            throw new IllegalStateException("创建站内通知失败");
        }
        jdbc.update("INSERT INTO aoa_notice_user_relation (relatin_notice_id, relatin_user_id, is_read) VALUES (?, ?, 0)",
                noticeId, userId);
    }

    private void deliverMail(Long userId, String title, String content) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT user_name FROM aoa_user WHERE user_id = ?", userId);
        String username = rows.isEmpty() || rows.get(0).get("user_name") == null ? String.valueOf(userId)
                : String.valueOf(rows.get(0).get("user_name"));
        Long mailId = insert(
                "INSERT INTO aoa_in_mail_list (mail_title, mail_content, mail_create_time, mail_in_push_user_id, "
                        + "mail_push, mail_del, mail_star, in_receiver, mail_type, mail_status_id) VALUES (?, ?, NOW(), ?, 1, 0, 0, ?, 16, 20)",
                title, content, userId, username);
        if (mailId == null) {
            throw new IllegalStateException("创建站内邮件失败");
        }
        jdbc.update("INSERT INTO aoa_mail_reciver (mail_id, mail_reciver_id, is_read, is_star, is_del) VALUES (?, ?, 0, 0, 0)",
                mailId, userId);
    }

    private void deliverWebhook(Long userId, String type, String title, String content) throws Exception {
        if (webhookUrl == null || webhookUrl.trim().isEmpty()) {
            throw new IllegalStateException("未配置 IM Webhook 地址（ai.push.webhook-url）");
        }
        String text = title + "\n\n" + content;
        JSONObject payload = new JSONObject(true);
        String kind = webhookType == null ? "generic" : webhookType.trim().toLowerCase();
        if ("dingtalk".equals(kind) || "wecom".equals(kind)) {
            payload.put("msgtype", "text");
            JSONObject textObj = new JSONObject(true);
            textObj.put("content", text);
            payload.put("text", textObj);
        } else if ("feishu".equals(kind)) {
            payload.put("msg_type", "text");
            JSONObject contentObj = new JSONObject(true);
            contentObj.put("text", text);
            payload.put("content", contentObj);
        } else {
            payload.put("title", title);
            payload.put("content", content);
            payload.put("type", type);
            payload.put("user", support.userName(userId));
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(webhookUrl.trim()).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(10000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] bytes = JSON.toJSONString(payload).getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(bytes);
            }
            int status = conn.getResponseCode();
            if (status >= 400) {
                throw new IllegalStateException("Webhook 返回错误(" + status + "): " + readAll(conn.getErrorStream()));
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    // ------------------------------------------------------------------
    // Settings & logs
    // ------------------------------------------------------------------

    public Map<String, Object> settings(Long userId) {
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("inbox", true);
        settings.put("mail", true);
        settings.put("webhook", false);
        settings.put("briefing", true);
        settings.put("reminder", true);
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT inbox, mail, webhook, briefing, reminder FROM ai_push_setting WHERE user_id = ?", userId);
            if (!rows.isEmpty()) {
                Map<String, Object> row = rows.get(0);
                settings.put("inbox", toBool(row.get("inbox")));
                settings.put("mail", toBool(row.get("mail")));
                settings.put("webhook", toBool(row.get("webhook")));
                settings.put("briefing", toBool(row.get("briefing")));
                settings.put("reminder", toBool(row.get("reminder")));
            }
        } catch (Exception ignored) {
            // fall back to defaults
        }
        return settings;
    }

    public Map<String, Object> saveSettings(Long userId, Map<String, Object> body) {
        Map<String, Object> current = settings(userId);
        boolean inbox = body != null && body.containsKey("inbox") ? toBool(body.get("inbox")) : (Boolean) current.get("inbox");
        boolean mail = body != null && body.containsKey("mail") ? toBool(body.get("mail")) : (Boolean) current.get("mail");
        boolean webhook = body != null && body.containsKey("webhook") ? toBool(body.get("webhook")) : (Boolean) current.get("webhook");
        boolean briefing = body != null && body.containsKey("briefing") ? toBool(body.get("briefing")) : (Boolean) current.get("briefing");
        boolean reminder = body != null && body.containsKey("reminder") ? toBool(body.get("reminder")) : (Boolean) current.get("reminder");
        jdbc.update("INSERT INTO ai_push_setting (user_id, inbox, mail, webhook, briefing, reminder, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, NOW()) ON DUPLICATE KEY UPDATE inbox = VALUES(inbox), mail = VALUES(mail), "
                + "webhook = VALUES(webhook), briefing = VALUES(briefing), reminder = VALUES(reminder), updated_at = NOW()",
                userId, inbox ? 1 : 0, mail ? 1 : 0, webhook ? 1 : 0, briefing ? 1 : 0, reminder ? 1 : 0);
        return settings(userId);
    }

    public List<Map<String, Object>> logs(Long userId, int limit) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT id, type, channel, title, status, error, created_at FROM ai_push_log WHERE user_id = ? ORDER BY id DESC LIMIT ?",
                userId, limit)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("type", row.get("type"));
            item.put("channel", row.get("channel"));
            item.put("title", row.get("title"));
            item.put("status", row.get("status"));
            item.put("error", row.get("error"));
            item.put("createdAt", fmt(row.get("created_at")));
            rows.add(item);
        }
        return rows;
    }

    public boolean webhookConfigured() {
        return webhookUrl != null && !webhookUrl.trim().isEmpty();
    }

    public String webhookType() {
        return webhookType;
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private List<String> resolveChannels(List<String> requested, Map<String, Object> settings, String type) {
        List<String> channels = new ArrayList<>();
        if (requested != null && !requested.isEmpty()) {
            for (String channel : requested) {
                if (channel != null && CHANNELS.contains(channel.trim()) && !channels.contains(channel.trim())) {
                    channels.add(channel.trim());
                }
            }
            return channels;
        }
        boolean typeEnabled = Boolean.TRUE.equals(settings.get(type));
        if (!typeEnabled) {
            return channels;
        }
        if (Boolean.TRUE.equals(settings.get("inbox"))) {
            channels.add("inbox");
        }
        if (Boolean.TRUE.equals(settings.get("mail"))) {
            channels.add("mail");
        }
        if (Boolean.TRUE.equals(settings.get("webhook"))) {
            channels.add("webhook");
        }
        return channels;
    }

    private boolean alreadyPushed(Long userId, String type, String channel) {
        try {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ai_push_log WHERE user_id = ? AND type = ? AND channel = ? AND push_date = CURDATE() AND status = 'success'",
                    Integer.class, userId, type, channel);
            return count != null && count > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private void log(Long userId, String type, String channel, String title, String content, String status, String error) {
        try {
            jdbc.update("INSERT INTO ai_push_log (user_id, type, channel, title, content, status, error, push_date, created_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, CURDATE(), NOW())",
                    userId, type, channel, title, content, status,
                    error == null ? null : (error.length() > 480 ? error.substring(0, 480) : error));
        } catch (Exception e) {
            logger.warn("Failed to write push log: {}", e.getMessage());
        }
    }

    private List<Long> activeUserIds() {
        List<Long> ids = new ArrayList<>();
        try {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT user_id FROM aoa_user WHERE is_lock IS NULL OR is_lock = 0")) {
                Long id = toLong(row.get("user_id"));
                if (id != null) {
                    ids.add(id);
                }
            }
        } catch (Exception e) {
            logger.warn("Failed to load active users for push: {}", e.getMessage());
        }
        return ids;
    }

    private Long insert(String sql, Object... args) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, keyHolder);
        Number key = keyHolder.getKey();
        return key == null ? null : key.longValue();
    }

    private String readAll(InputStream stream) {
        if (stream == null) {
            return "";
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private boolean toBool(Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue() != 0;
        }
        return "true".equalsIgnoreCase(String.valueOf(value)) || "1".equals(String.valueOf(value));
    }

    private Long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return null;
    }

    private String fmt(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Date) {
            return OaToolSupport.formatDateTime((Date) value);
        }
        if (value instanceof java.time.LocalDateTime) {
            return ((java.time.LocalDateTime) value).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        }
        return String.valueOf(value);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<>();
    }
}
