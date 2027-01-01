package cn.gson.oasys.ai.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * Internal mail delivery shared by the workspace mail page and AI assistant
 * tools: validates subject/recipients, resolves accounts by login name or real
 * name and writes the sent mail plus per-recipient inbox rows.
 */
@Service
public class MailService {

    private static final Logger logger = LoggerFactory.getLogger(MailService.class);

    @Autowired
    private JdbcTemplate jdbc;

    public Map<String, Object> send(Long userId, Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (body == null) {
            return fail(result, "请求参数不正确");
        }
        String title = str(body.get("title"));
        String content = str(body.get("content"));
        String receiver = str(body.get("receiver"));
        boolean draft = Boolean.TRUE.equals(body.get("draft")) || "true".equalsIgnoreCase(str(body.get("draft")));
        Long draftId = toLong(body.get("id"));
        if (draftId != null) {
            try {
                List<Map<String, Object>> rows = jdbc.queryForList(
                        "SELECT mail_id, mail_push, mail_del FROM aoa_in_mail_list WHERE mail_id = ? AND mail_in_push_user_id = ?",
                        draftId, userId);
                if (rows.isEmpty()) {
                    return fail(result, "草稿不存在或无权操作");
                }
                Long push = toLong(rows.get(0).get("mail_push"));
                if (push != null && push == 1L) {
                    return fail(result, "该邮件已发送，不能再作为草稿修改");
                }
            } catch (Exception e) {
                logger.warn("Failed to load draft {}: {}", draftId, e.getMessage());
                return fail(result, "加载草稿失败");
            }
        }
        if (title.isEmpty()) {
            return fail(result, "请填写邮件主题");
        }
        if (!draft && receiver.isEmpty()) {
            return fail(result, "请填写收件人");
        }
        List<Map<String, Object>> recipients = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        if (!draft && !receiver.isEmpty()) {
            Set<String> keys = new LinkedHashSet<>();
            for (String part : receiver.split("[;；,，\\s]+")) {
                String key = part.trim();
                if (!key.isEmpty()) {
                    keys.add(key);
                }
            }
            for (String key : keys) {
                Map<String, Object> user = resolveUser(key);
                if (user == null) {
                    unknown.add(key);
                } else if (!recipients.contains(user)) {
                    recipients.add(user);
                }
            }
            if (!unknown.isEmpty()) {
                return fail(result, "未找到收件人：" + String.join("、", unknown) + "，请核对账号或姓名");
            }
        }
        Long mailId;
        try {
            if (draftId != null) {
                jdbc.update(
                        "UPDATE aoa_in_mail_list SET mail_title = ?, mail_content = ?, mail_push = ?, in_receiver = ?, "
                                + "mail_create_time = NOW(), mail_del = 0 WHERE mail_id = ? AND mail_in_push_user_id = ?",
                        title, content, draft ? 0 : 1, receiver, draftId, userId);
                mailId = draftId;
            } else {
                jdbc.update(
                        "INSERT INTO aoa_in_mail_list (mail_title, mail_content, mail_create_time, mail_in_push_user_id, "
                                + "mail_push, mail_del, mail_star, in_receiver, mail_type, mail_status_id) VALUES (?, ?, NOW(), ?, ?, 0, 0, ?, 20, 20)",
                        title, content, userId, draft ? 0 : 1, receiver);
                mailId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            }
        } catch (Exception e) {
            logger.warn("Failed to send mail: {}", e.getMessage());
            return fail(result, draft ? "保存草稿失败" : "发送邮件失败");
        }
        if (!draft && mailId != null) {
            if (draftId != null) {
                try {
                    jdbc.update("DELETE FROM aoa_mail_reciver WHERE mail_id = ?", mailId);
                } catch (Exception e) {
                    logger.warn("Failed to reset draft recipients {}: {}", mailId, e.getMessage());
                }
            }
            for (Map<String, Object> recipient : recipients) {
                try {
                    jdbc.update(
                            "INSERT INTO aoa_mail_reciver (mail_id, mail_reciver_id, is_read, is_star, is_del) VALUES (?, ?, 0, 0, 0)",
                            mailId, toLong(recipient.get("user_id")));
                } catch (Exception e) {
                    logger.warn("Failed to deliver mail {} to user {}: {}", mailId, recipient.get("user_id"), e.getMessage());
                }
            }
        }
        List<String> recipientNames = new ArrayList<>();
        for (Map<String, Object> recipient : recipients) {
            recipientNames.add(str(recipient.get("real_name")));
        }
        result.put("success", true);
        result.put("id", mailId);
        result.put("title", title);
        result.put("recipients", recipientNames);
        result.put("message", draft ? "已保存草稿" : "邮件已发送");
        return result;
    }

    private Map<String, Object> resolveUser(String key) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT user_id, real_name, user_name FROM aoa_user WHERE user_name = ? OR real_name = ? LIMIT 1",
                    key, key);
            if (!rows.isEmpty()) {
                return rows.get(0);
            }
            List<Map<String, Object>> fuzzy = jdbc.queryForList(
                    "SELECT user_id, real_name, user_name FROM aoa_user WHERE real_name LIKE ? OR user_name LIKE ? LIMIT 1",
                    "%" + key + "%", "%" + key + "%");
            return fuzzy.isEmpty() ? null : fuzzy.get(0);
        } catch (Exception e) {
            logger.warn("Failed to resolve mail recipient {}: {}", key, e.getMessage());
            return null;
        }
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Map<String, Object> fail(Map<String, Object> result, String message) {
        result.put("success", false);
        result.put("message", message);
        return result;
    }
}
