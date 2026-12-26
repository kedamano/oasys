package cn.gson.oasys.ai.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Self-hosted electronic seal and signing service. Each signed document stores
 * a SHA-256 content hash plus a signature bound to the seal, signer and signing
 * time, and is anchored into the tamper-evident evidence chain.
 */
@Service
public class EsignService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EvidenceService evidenceService;

    public List<Map<String, Object>> seals(Long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT s.id, s.name, s.type, s.owner_id, s.color, s.enabled, s.created_at, u.real_name AS owner_name "
                        + "FROM ai_seal s LEFT JOIN aoa_user u ON u.user_id = s.owner_id "
                        + "WHERE s.owner_id IS NULL OR s.owner_id = ? ORDER BY s.id", userId == null ? 0L : userId);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("type", row.get("type"));
            item.put("ownerId", toLong(row.get("owner_id")));
            item.put("ownerName", row.get("owner_name") == null ? "组织印章" : row.get("owner_name"));
            item.put("color", row.get("color") == null ? "#c0392b" : row.get("color"));
            item.put("enabled", toInt(row.get("enabled")) == 1);
            item.put("createdAt", fmt(row.get("created_at")));
            list.add(item);
        }
        return list;
    }

    public Map<String, Object> createSeal(Long userId, String name, String type, String color, boolean personal) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (name == null || name.trim().isEmpty()) {
            result.put("success", false);
            result.put("message", "印章名称不能为空");
            return result;
        }
        String sealType = type == null || type.trim().isEmpty() ? "公章" : type.trim();
        String sealColor = color == null || color.trim().isEmpty() ? "#c0392b" : color.trim();
        Long ownerId = personal ? userId : null;
        jdbc.update("INSERT INTO ai_seal (name, type, owner_id, color, enabled, created_at) VALUES (?, ?, ?, ?, 1, NOW())",
                name.trim(), sealType, ownerId, sealColor);
        result.put("success", true);
        result.put("seals", seals(userId));
        return result;
    }

    public Map<String, Object> deleteSeal(Long userId, Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT owner_id FROM ai_seal WHERE id = ?", id);
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "印章不存在");
            return result;
        }
        Object owner = rows.get(0).get("owner_id");
        if (owner != null && userId != null && toLong(owner) != userId.longValue()) {
            result.put("success", false);
            result.put("message", "只能删除自己的个人印章");
            return result;
        }
        jdbc.update("DELETE FROM ai_seal WHERE id = ?", id);
        result.put("success", true);
        result.put("seals", seals(userId));
        return result;
    }

    public Map<String, Object> sign(Long userId, String title, String docType, Long bizId, String content, Long sealId) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (title == null || title.trim().isEmpty()) {
            result.put("success", false);
            result.put("message", "请填写文档标题");
            return result;
        }
        if (content == null || content.trim().isEmpty()) {
            result.put("success", false);
            result.put("message", "请填写待签署文档内容");
            return result;
        }
        List<Map<String, Object>> sealRows = jdbc.queryForList(
                "SELECT id, name, owner_id, enabled FROM ai_seal WHERE id = ?", sealId);
        if (sealRows.isEmpty()) {
            result.put("success", false);
            result.put("message", "请选择有效的印章");
            return result;
        }
        Map<String, Object> seal = sealRows.get(0);
        if (toInt(seal.get("enabled")) != 1) {
            result.put("success", false);
            result.put("message", "该印章已停用");
            return result;
        }
        Object sealOwner = seal.get("owner_id");
        if (sealOwner != null && (userId == null || toLong(sealOwner) != userId.longValue())) {
            result.put("success", false);
            result.put("message", "只能使用自己的个人印章");
            return result;
        }
        String signerName = userName(userId);
        String createdAt = LocalDateTime.now().format(DT);
        String contentHash = sha256(content);
        String signature = sha256(contentHash + "|" + sealId + "|" + userId + "|" + createdAt);
        String verifyCode = signature.substring(0, 8).toUpperCase();
        String type = docType == null || docType.trim().isEmpty() ? "document" : docType.trim();
        jdbc.update("INSERT INTO ai_esign_record (title, doc_type, biz_id, content, content_hash, seal_id, seal_name, signer_id, signer_name, signature, verify_code, status, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'signed', ?)",
                title.trim(), type, bizId, content, contentHash, sealId, seal.get("name"), userId, signerName, signature, verifyCode, createdAt);
        Long recordId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        evidenceService.record("esign", recordId, title.trim(), contentHash + "|" + signature, userId);
        result.put("success", true);
        result.put("record", record(recordId));
        return result;
    }

    public Map<String, Object> verify(Long recordId, String verifyCode) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> rec = null;
        if (recordId != null) {
            rec = record(recordId);
        } else if (verifyCode != null && !verifyCode.trim().isEmpty()) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id FROM ai_esign_record WHERE verify_code = ? ORDER BY id DESC LIMIT 1", verifyCode.trim().toUpperCase());
            if (!rows.isEmpty()) {
                rec = record(toLong(rows.get(0).get("id")));
            }
        }
        if (rec == null) {
            result.put("success", false);
            result.put("valid", false);
            result.put("message", "未找到签署记录");
            return result;
        }
        String contentHash = sha256(String.valueOf(rec.get("content")));
        String expected = sha256(contentHash + "|" + rec.get("sealId") + "|" + rec.get("signerId") + "|" + rec.get("createdAt"));
        boolean valid = contentHash.equals(rec.get("contentHash")) && expected.equals(rec.get("signature"));
        result.put("success", true);
        result.put("valid", valid);
        result.put("message", valid ? "验签通过：文档内容与签署信息一致" : "验签失败：文档内容或签署信息已被篡改");
        result.put("record", rec);
        return result;
    }

    public List<Map<String, Object>> records(Long userId, String keyword) {
        String kw = keyword == null ? "" : keyword.trim();
        String like = "%" + kw + "%";
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, title, doc_type, biz_id, content_hash, seal_id, seal_name, signer_id, signer_name, signature, verify_code, status, created_at "
                        + "FROM ai_esign_record WHERE (? = '' OR title LIKE ? OR signer_name LIKE ? OR verify_code LIKE ?) "
                        + "ORDER BY id DESC LIMIT 100", kw, like, like, like);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("title", row.get("title"));
            item.put("docType", row.get("doc_type"));
            item.put("bizId", toLong(row.get("biz_id")));
            item.put("contentHash", row.get("content_hash"));
            item.put("sealId", toLong(row.get("seal_id")));
            item.put("sealName", row.get("seal_name"));
            item.put("signerId", toLong(row.get("signer_id")));
            item.put("signerName", row.get("signer_name"));
            item.put("signature", row.get("signature"));
            item.put("verifyCode", row.get("verify_code"));
            item.put("status", row.get("status"));
            item.put("createdAt", fmt(row.get("created_at")));
            list.add(item);
        }
        return list;
    }

    public Map<String, Object> record(Long id) {
        if (id == null) {
            return null;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, title, doc_type, biz_id, content, content_hash, seal_id, seal_name, signer_id, signer_name, signature, verify_code, status, created_at "
                        + "FROM ai_esign_record WHERE id = ?", id);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", toLong(row.get("id")));
        item.put("title", row.get("title"));
        item.put("docType", row.get("doc_type"));
        item.put("bizId", toLong(row.get("biz_id")));
        item.put("content", row.get("content"));
        item.put("contentHash", row.get("content_hash"));
        item.put("sealId", toLong(row.get("seal_id")));
        item.put("sealName", row.get("seal_name"));
        item.put("signerId", toLong(row.get("signer_id")));
        item.put("signerName", row.get("signer_name"));
        item.put("signature", row.get("signature"));
        item.put("verifyCode", row.get("verify_code"));
        item.put("status", row.get("status"));
        item.put("createdAt", fmt(row.get("created_at")));
        return item;
    }

    private String userName(Long userId) {
        if (userId == null) {
            return "";
        }
        try {
            String name = jdbc.queryForObject("SELECT real_name FROM aoa_user WHERE user_id = ?", String.class, userId);
            return name == null ? "" : name;
        } catch (Exception e) {
            return "";
        }
    }

    private static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String fmt(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) value).toLocalDateTime().format(DT);
        }
        if (value instanceof java.time.LocalDateTime) {
            return ((java.time.LocalDateTime) value).format(DT);
        }
        if (value instanceof java.util.Date) {
            return new java.sql.Timestamp(((java.util.Date) value).getTime()).toLocalDateTime().format(DT);
        }
        return String.valueOf(value);
    }

    private static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }

    private static int toInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof Boolean) {
            return ((Boolean) value) ? 1 : 0;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception e) {
            return 0;
        }
    }
}
