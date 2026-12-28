package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

class ApiTokenServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> tokens = new ArrayList<>();
        final List<Map<String, Object>> users = new ArrayList<>();
        long nextId = 1;

        @Override
        public int update(String sql, Object... args) {
            if (sql.startsWith("INSERT INTO ai_api_token")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", nextId++);
                row.put("user_id", args[0]);
                row.put("name", args[1]);
                row.put("token_prefix", args[2]);
                row.put("token_hash", args[3]);
                row.put("scopes", args[4]);
                row.put("expires_at", args[5]);
                row.put("last_used_at", null);
                row.put("revoked_at", null);
                row.put("created_at", Timestamp.valueOf(LocalDateTime.now()));
                tokens.add(row);
            } else if (sql.startsWith("UPDATE ai_api_token SET revoked_at")) {
                Long id = ((Number) args[0]).longValue();
                Long userId = ((Number) args[1]).longValue();
                for (Map<String, Object> row : tokens) {
                    if (id.equals(row.get("id")) && userId.equals(row.get("user_id")) && row.get("revoked_at") == null) {
                        row.put("revoked_at", Timestamp.valueOf(LocalDateTime.now()));
                        return 1;
                    }
                }
                return 0;
            } else if (sql.startsWith("UPDATE ai_api_token SET last_used_at")) {
                Long id = ((Number) args[0]).longValue();
                for (Map<String, Object> row : tokens) {
                    if (id.equals(row.get("id"))) {
                        row.put("last_used_at", Timestamp.valueOf(LocalDateTime.now()));
                    }
                }
            }
            return 1;
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType) {
            return queryForObject(sql, requiredType, new Object[0]);
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (sql.contains("LAST_INSERT_ID")) {
                return requiredType.cast(nextId - 1);
            }
            return null;
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            List<Map<String, Object>> result = new ArrayList<>();
            if (sql.contains("FROM ai_api_token WHERE token_hash = ?")) {
                for (Map<String, Object> row : tokens) {
                    if (args[0].equals(row.get("token_hash"))) {
                        result.add(row);
                    }
                }
            } else if (sql.contains("FROM ai_api_token WHERE user_id = ?")) {
                for (Map<String, Object> row : tokens) {
                    if (args[0].equals(row.get("user_id"))) {
                        result.add(row);
                    }
                }
            } else if (sql.contains("FROM aoa_user WHERE user_id = ?")) {
                for (Map<String, Object> row : users) {
                    if (args[0].equals(row.get("user_id"))) {
                        result.add(row);
                    }
                }
            }
            return result;
        }
    }

    private FakeJdbc jdbc;
    private ApiTokenService service;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("user_id", 5L);
        user.put("is_lock", 0);
        jdbc.users.add(user);
        service = new ApiTokenService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
    }

    @Test
    void createsTokenWithPrefixAndNormalizedScopes() {
        Map<String, Object> result = service.create(5L, "集成测试", "write", 30);

        assertEquals(true, result.get("success"));
        String token = String.valueOf(result.get("token"));
        assertTrue(token.startsWith("oasys_pat_"));
        assertEquals("read,write", result.get("scopes"));
        assertEquals(1, jdbc.tokens.size());
        Map<String, Object> row = jdbc.tokens.get(0);
        assertEquals("集成测试", row.get("name"));
        assertEquals(token.substring(0, 16), row.get("token_prefix"));
        assertFalse(String.valueOf(row.get("token_hash")).contains(token));
        assertNotNull(row.get("expires_at"));
    }

    @Test
    void defaultsToReadScopeAndUnnamed() {
        Map<String, Object> result = service.create(5L, "  ", "", null);

        assertEquals("未命名令牌", result.get("name"));
        assertEquals("read", result.get("scopes"));
        assertEquals("", result.get("expiresAt"));
    }

    @Test
    void authenticatesValidTokenAndRecordsLastUse() {
        Map<String, Object> created = service.create(5L, "脚本", "read,write", null);
        String token = String.valueOf(created.get("token"));

        ApiTokenService.AuthResult auth = service.authenticate("Bearer " + token);

        assertNull(auth.getError());
        assertEquals(5L, auth.getUserId());
        assertTrue(auth.hasScope("read"));
        assertTrue(auth.hasScope("write"));
        assertFalse(auth.hasScope("approve"));
        assertNotNull(jdbc.tokens.get(0).get("last_used_at"));
    }

    @Test
    void rejectsMissingOrInvalidToken() {
        assertEquals(401, service.authenticate(null).getStatus());
        assertEquals(401, service.authenticate("Basic abc").getStatus());
        assertEquals(401, service.authenticate("Bearer oasys_pat_not-a-real-token").getStatus());
        assertTrue(service.authenticate("Bearer oasys_pat_not-a-real-token").getError().contains("无效"));
    }

    @Test
    void rejectsRevokedToken() {
        Map<String, Object> created = service.create(5L, "临时", "read", null);
        Long id = ((Number) created.get("id")).longValue();
        Map<String, Object> revoke = service.revoke(5L, id);
        assertEquals(true, revoke.get("success"));

        ApiTokenService.AuthResult auth = service.authenticate("Bearer " + created.get("token"));

        assertEquals(401, auth.getStatus());
        assertTrue(auth.getError().contains("吊销"));
    }

    @Test
    void rejectsExpiredToken() {
        Map<String, Object> created = service.create(5L, "过期", "read", 1);
        jdbc.tokens.get(0).put("expires_at", Timestamp.valueOf(LocalDateTime.now().minusDays(1)));

        ApiTokenService.AuthResult auth = service.authenticate("Bearer " + created.get("token"));

        assertEquals(401, auth.getStatus());
        assertTrue(auth.getError().contains("过期"));
    }

    @Test
    void rejectsLockedUser() {
        Map<String, Object> created = service.create(5L, "锁定", "read", null);
        jdbc.users.get(0).put("is_lock", 1);

        ApiTokenService.AuthResult auth = service.authenticate("Bearer " + created.get("token"));

        assertEquals(401, auth.getStatus());
        assertTrue(auth.getError().contains("冻结"));
    }

    @Test
    void listsTokensWithStatus() {
        service.create(5L, "有效令牌", "read", null);
        Map<String, Object> second = service.create(5L, "吊销令牌", "read", null);
        service.revoke(5L, ((Number) second.get("id")).longValue());

        Map<String, Object> list = service.list(5L);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> tokens = (List<Map<String, Object>>) list.get("tokens");
        assertEquals(2, tokens.size());
        assertEquals("有效", tokens.get(0).get("status"));
        assertEquals("已吊销", tokens.get(1).get("status"));
        assertEquals(false, tokens.get(1).get("active"));
    }
}
