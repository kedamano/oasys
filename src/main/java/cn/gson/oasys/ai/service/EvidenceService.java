package cn.gson.oasys.ai.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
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
 * Tamper-evident evidence chain: every recorded business event is hashed and
 * linked to the previous record, so any later modification breaks verification.
 */
@Service
public class EvidenceService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String GENESIS = "0000000000000000000000000000000000000000000000000000000000000000";

    @Autowired
    private JdbcTemplate jdbc;

    public synchronized Map<String, Object> record(String bizType, Long bizId, String title, String payload, Long userId) {
        String contentHash = sha256(payload == null ? "" : payload);
        String prevHash = GENESIS;
        try {
            String last = jdbc.queryForObject("SELECT chain_hash FROM ai_evidence_chain ORDER BY id DESC LIMIT 1", String.class);
            if (last != null && !last.isEmpty()) {
                prevHash = last;
            }
        } catch (Exception ignored) {
            // empty chain
        }
        String chainHash = sha256(prevHash + "|" + contentHash);
        jdbc.update("INSERT INTO ai_evidence_chain (biz_type, biz_id, title, content_hash, prev_hash, chain_hash, created_by, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, NOW())", bizType, bizId, title, contentHash, prevHash, chainHash, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("contentHash", contentHash);
        result.put("chainHash", chainHash);
        return result;
    }

    public Map<String, Object> verify() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, biz_type, biz_id, title, content_hash, prev_hash, chain_hash, created_at FROM ai_evidence_chain ORDER BY id ASC");
        String expectedPrev = GENESIS;
        boolean valid = true;
        Long brokenAt = null;
        for (Map<String, Object> row : rows) {
            String prev = String.valueOf(row.get("prev_hash"));
            String content = String.valueOf(row.get("content_hash"));
            String chain = String.valueOf(row.get("chain_hash"));
            String recomputed = sha256(prev + "|" + content);
            if (!prev.equals(expectedPrev) || !recomputed.equals(chain)) {
                valid = false;
                brokenAt = toLong(row.get("id"));
                break;
            }
            expectedPrev = chain;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("valid", valid);
        result.put("total", rows.size());
        result.put("brokenAt", brokenAt);
        result.put("checkedAt", LocalDateTime.now().format(DT));
        return result;
    }

    public List<Map<String, Object>> list(int limit) {
        int size = Math.max(1, Math.min(100, limit));
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT id, biz_type, biz_id, title, content_hash, prev_hash, chain_hash, created_at FROM ai_evidence_chain ORDER BY id DESC LIMIT ?",
                size)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("bizType", row.get("biz_type"));
            item.put("bizId", toLong(row.get("biz_id")));
            item.put("title", row.get("title"));
            item.put("contentHash", row.get("content_hash"));
            item.put("prevHash", row.get("prev_hash"));
            item.put("chainHash", row.get("chain_hash"));
            item.put("createdAt", fmt(row.get("created_at")));
            items.add(item);
        }
        return items;
    }

    private String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private String fmt(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime().format(DT);
        }
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).format(DT);
        }
        return String.valueOf(value);
    }

    private Long toLong(Object value) {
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
}
