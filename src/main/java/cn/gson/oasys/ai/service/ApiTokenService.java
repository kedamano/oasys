package cn.gson.oasys.ai.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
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

/**
 * Personal access tokens for the Open API. Tokens are shown once at creation
 * time, stored as SHA-256 hashes with a display prefix, and can be scoped to
 * read / write / approve with an optional expiry.
 */
@Service
public class ApiTokenService {

    private static final Logger logger = LoggerFactory.getLogger(ApiTokenService.class);
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String TOKEN_PREFIX = "oasys_pat_";
    private static final List<String> ALLOWED_SCOPES = List.of("read", "write", "approve");
    private final SecureRandom random = new SecureRandom();

    @Autowired
    private JdbcTemplate jdbc;

    public static class AuthResult {
        private final Long userId;
        private final Set<String> scopes;
        private final String error;
        private final int status;

        private AuthResult(Long userId, Set<String> scopes, String error, int status) {
            this.userId = userId;
            this.scopes = scopes;
            this.error = error;
            this.status = status;
        }

        public static AuthResult ok(Long userId, Set<String> scopes) {
            return new AuthResult(userId, scopes, null, 200);
        }

        public static AuthResult fail(int status, String error) {
            return new AuthResult(null, new LinkedHashSet<>(), error, status);
        }

        public Long getUserId() {
            return userId;
        }

        public Set<String> getScopes() {
            return scopes;
        }

        public String getError() {
            return error;
        }

        public int getStatus() {
            return status;
        }

        public boolean hasScope(String scope) {
            if (scopes.contains("*")) {
                return true;
            }
            if (scopes.contains(scope)) {
                return true;
            }
            return "read".equals(scope) && (scopes.contains("write") || scopes.contains("approve"));
        }
    }

    public Map<String, Object> create(Long userId, String name, String scopes, Integer expiresInDays) {
        Map<String, Object> result = new LinkedHashMap<>();
        String tokenName = name == null ? "" : name.trim();
        if (tokenName.isEmpty()) {
            tokenName = "未命名令牌";
        }
        if (tokenName.length() > 60) {
            tokenName = tokenName.substring(0, 60);
        }
        String normalizedScopes = normalizeScopes(scopes);
        String token = generateToken();
        String hash = sha256Hex(token);
        String prefix = token.substring(0, Math.min(16, token.length()));
        LocalDateTime expiresAt = expiresInDays != null && expiresInDays > 0
                ? LocalDateTime.now().plusDays(Math.min(expiresInDays, 3650))
                : null;
        jdbc.update("INSERT INTO ai_api_token (user_id, name, token_prefix, token_hash, scopes, expires_at, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, NOW())",
                userId, tokenName, prefix, hash, normalizedScopes, expiresAt == null ? null : Timestamp.valueOf(expiresAt));
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        result.put("success", true);
        result.put("id", id);
        result.put("token", token);
        result.put("name", tokenName);
        result.put("scopes", normalizedScopes);
        result.put("expiresAt", expiresAt == null ? "" : expiresAt.format(DT));
        result.put("message", "令牌已创建，请立即复制保存，令牌明文只显示这一次");
        return result;
    }

    public Map<String, Object> list(Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> items = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT id, name, token_prefix, scopes, expires_at, last_used_at, revoked_at, created_at "
                        + "FROM ai_api_token WHERE user_id = ? ORDER BY id DESC", userId)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name") == null ? "" : row.get("name"));
            item.put("prefix", row.get("token_prefix") == null ? "" : row.get("token_prefix"));
            item.put("scopes", row.get("scopes") == null ? "read" : row.get("scopes"));
            LocalDateTime expiresAt = toDateTime(row.get("expires_at"));
            LocalDateTime revokedAt = toDateTime(row.get("revoked_at"));
            boolean expired = expiresAt != null && expiresAt.isBefore(now);
            boolean revoked = revokedAt != null;
            item.put("expiresAt", expiresAt == null ? "" : expiresAt.format(DT));
            item.put("lastUsedAt", fmt(row.get("last_used_at")));
            item.put("revokedAt", revoked ? fmt(row.get("revoked_at")) : "");
            item.put("createdAt", fmt(row.get("created_at")));
            item.put("active", !expired && !revoked);
            item.put("status", revoked ? "已吊销" : (expired ? "已过期" : "有效"));
            items.add(item);
        }
        result.put("success", true);
        result.put("tokens", items);
        return result;
    }

    public Map<String, Object> revoke(Long userId, Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        int updated = jdbc.update("UPDATE ai_api_token SET revoked_at = NOW() WHERE id = ? AND user_id = ? AND revoked_at IS NULL",
                id, userId);
        result.put("success", updated > 0);
        result.put("message", updated > 0 ? "令牌已吊销" : "令牌不存在或已吊销");
        return result;
    }

    public AuthResult authenticate(String authorizationHeader) {
        if (authorizationHeader == null || authorizationHeader.trim().isEmpty()) {
            return AuthResult.fail(401, "缺少 Authorization 请求头，请使用 Bearer 令牌");
        }
        String header = authorizationHeader.trim();
        if (!header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return AuthResult.fail(401, "Authorization 格式应为 Bearer <token>");
        }
        String token = header.substring(7).trim();
        if (token.isEmpty()) {
            return AuthResult.fail(401, "令牌不能为空");
        }
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id, user_id, scopes, expires_at, revoked_at FROM ai_api_token WHERE token_hash = ?",
                    sha256Hex(token));
            if (rows.isEmpty()) {
                return AuthResult.fail(401, "令牌无效");
            }
            Map<String, Object> row = rows.get(0);
            if (row.get("revoked_at") != null) {
                return AuthResult.fail(401, "令牌已吊销");
            }
            LocalDateTime expiresAt = toDateTime(row.get("expires_at"));
            if (expiresAt != null && expiresAt.isBefore(LocalDateTime.now())) {
                return AuthResult.fail(401, "令牌已过期");
            }
            Long userId = toLong(row.get("user_id"));
            if (userId == null) {
                return AuthResult.fail(401, "令牌对应的用户不存在");
            }
            List<Map<String, Object>> users = jdbc.queryForList("SELECT user_id, is_lock FROM aoa_user WHERE user_id = ?", userId);
            if (users.isEmpty()) {
                return AuthResult.fail(401, "令牌对应的用户不存在");
            }
            Object lock = users.get(0).get("is_lock");
            if (lock != null && String.valueOf(lock).equals("1")) {
                return AuthResult.fail(401, "账号已冻结");
            }
            jdbc.update("UPDATE ai_api_token SET last_used_at = NOW() WHERE id = ?", toLong(row.get("id")));
            Set<String> scopes = new LinkedHashSet<>();
            String rawScopes = row.get("scopes") == null ? "read" : String.valueOf(row.get("scopes"));
            for (String part : rawScopes.split(",")) {
                String scope = part.trim();
                if (!scope.isEmpty()) {
                    scopes.add(scope);
                }
            }
            if (scopes.isEmpty()) {
                scopes.add("read");
            }
            return AuthResult.ok(userId, scopes);
        } catch (Exception e) {
            logger.warn("API token authentication failed: {}", e.getMessage());
            return AuthResult.fail(401, "令牌校验失败");
        }
    }

    private String normalizeScopes(String scopes) {
        Set<String> selected = new LinkedHashSet<>();
        if (scopes != null) {
            for (String part : scopes.split("[,\\s]+")) {
                String scope = part.trim().toLowerCase();
                if (ALLOWED_SCOPES.contains(scope)) {
                    selected.add(scope);
                }
            }
        }
        if (selected.isEmpty()) {
            selected.add("read");
        }
        if (selected.contains("write") || selected.contains("approve")) {
            selected.add("read");
        }
        List<String> ordered = new ArrayList<>();
        for (String scope : ALLOWED_SCOPES) {
            if (selected.contains(scope)) {
                ordered.add(scope);
            }
        }
        return String.join(",", ordered);
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private LocalDateTime toDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime();
        }
        if (value instanceof LocalDateTime) {
            return (LocalDateTime) value;
        }
        return null;
    }

    private String fmt(Object value) {
        LocalDateTime time = toDateTime(value);
        return time == null ? "" : time.format(DT);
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
