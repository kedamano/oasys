package cn.gson.oasys.ai.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import com.sun.net.httpserver.HttpServer;

class SsoServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> users = new ArrayList<>();

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            List<Map<String, Object>> out = new ArrayList<>();
            String arg = args.length > 0 && args[0] != null ? String.valueOf(args[0]) : "";
            for (Map<String, Object> user : users) {
                if (sql.contains("LOWER(eamil)") && String.valueOf(user.get("eamil")).equalsIgnoreCase(arg)) {
                    out.add(user);
                } else if (sql.contains("user_name = ?") && String.valueOf(user.get("user_name")).equals(arg)) {
                    out.add(user);
                }
            }
            return out;
        }
    }

    private HttpServer server;
    private SsoService service;
    private FakeJdbc jdbc;
    private final AtomicReference<String> tokenRequestBody = new AtomicReference<>();

    @BeforeEach
    void setUp() throws Exception {
        jdbc = new FakeJdbc();
        jdbc.users.add(user(4L, "小李父斯基", "李明", "liming@example.com", 0));
        jdbc.users.add(user(5L, "soli", "小罗", "xiaoluo@example.com", 0));
        jdbc.users.add(user(6L, "locked", "冻结用户", "locked@example.com", 1));

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/token", exchange -> {
            tokenRequestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            boolean valid = tokenRequestBody.get().contains("code=good-code");
            byte[] body = (valid
                    ? "{\"access_token\":\"token-123\",\"token_type\":\"Bearer\"}"
                    : "{\"error\":\"invalid_grant\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(valid ? 200 : 400, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.createContext("/userinfo", exchange -> {
            boolean authorized = "Bearer token-123".equals(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = (authorized
                    ? "{\"email\":\"liming@example.com\",\"preferred_username\":\"liming\",\"name\":\"李明\"}"
                    : "{\"error\":\"invalid_token\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(authorized ? 200 : 401, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();

        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        service = new SsoService();
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "providerName", "测试 IdP");
        ReflectionTestUtils.setField(service, "clientId", "oasys-client");
        ReflectionTestUtils.setField(service, "clientSecret", "client-secret");
        ReflectionTestUtils.setField(service, "authorizeUri", base + "/authorize");
        ReflectionTestUtils.setField(service, "tokenUri", base + "/token");
        ReflectionTestUtils.setField(service, "userinfoUri", base + "/userinfo");
        ReflectionTestUtils.setField(service, "redirectUri", "http://127.0.0.1:8088/oauth2/callback");
        ReflectionTestUtils.setField(service, "scope", "openid profile email");
        ReflectionTestUtils.setField(service, "emailAttribute", "email");
        ReflectionTestUtils.setField(service, "usernameAttribute", "preferred_username");
        ReflectionTestUtils.setField(service, "nameAttribute", "name");
        ReflectionTestUtils.setField(service, "timeoutMs", 3000);
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void buildsAuthorizationUrlAndChecksConfiguration() {
        assertTrue(service.isConfigured());
        assertEquals("测试 IdP", service.getProviderName());
        String url = service.buildAuthorizationUrl("state-123");
        assertTrue(url.startsWith("http://127.0.0.1:"));
        assertTrue(url.contains("/authorize?"));
        assertTrue(url.contains("response_type=code"));
        assertTrue(url.contains("client_id=oasys-client"));
        assertTrue(url.contains("redirect_uri=") && (url.contains("http%3A%2F%2F127.0.0.1%3A8088%2Foauth2%2Fcallback")
                || url.contains("http://127.0.0.1:8088/oauth2/callback")));
        assertTrue(url.contains("scope=openid"));
        assertTrue(url.contains("state=state-123"));

        ReflectionTestUtils.setField(service, "enabled", false);
        assertFalse(service.isConfigured());
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "clientId", "");
        assertFalse(service.isConfigured());
    }

    @Test
    @SuppressWarnings("unchecked")
    void exchangesCodeAndFetchesUserInfo() {
        Map<String, Object> token = service.exchangeCode("good-code");
        assertEquals(Boolean.TRUE, token.get("success"));
        assertEquals("token-123", token.get("accessToken"));
        String body = tokenRequestBody.get();
        assertTrue(body.contains("grant_type=authorization_code"));
        assertTrue(body.contains("code=good-code"));
        assertTrue(body.contains("client_id=oasys-client"));
        assertTrue(body.contains("client_secret=client-secret"));
        assertTrue(body.contains("redirect_uri=http%3A%2F%2F127.0.0.1%3A8088%2Foauth2%2Fcallback"));

        Map<String, Object> bad = service.exchangeCode("bad-code");
        assertEquals(Boolean.FALSE, bad.get("success"));
        assertTrue(String.valueOf(bad.get("message")).contains("HTTP 400"));

        Map<String, Object> info = service.fetchUserInfo("token-123");
        assertEquals(Boolean.TRUE, info.get("success"));
        assertEquals("liming@example.com", info.get("email"));
        assertEquals("liming", info.get("username"));
        assertEquals("李明", info.get("name"));
        assertTrue(((Map<String, Object>) info.get("attributes")).containsKey("email"));

        Map<String, Object> unauthorized = service.fetchUserInfo("bad-token");
        assertEquals(Boolean.FALSE, unauthorized.get("success"));
        assertTrue(String.valueOf(unauthorized.get("message")).contains("HTTP 401"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolvesExistingUserByEmailOrUsernameAndRejectsUnknownOrLocked() {
        Map<String, Object> byEmail = service.resolveUser("LIMING@example.com", "");
        assertEquals(Boolean.TRUE, byEmail.get("success"));
        assertEquals(4L, byEmail.get("userId"));
        assertEquals("李明", byEmail.get("realName"));

        Map<String, Object> byUsername = service.resolveUser("", "soli");
        assertEquals(Boolean.TRUE, byUsername.get("success"));
        assertEquals(5L, byUsername.get("userId"));
        assertEquals("小罗", byUsername.get("realName"));

        Map<String, Object> locked = service.resolveUser("locked@example.com", "");
        assertEquals(Boolean.FALSE, locked.get("success"));
        assertTrue(String.valueOf(locked.get("message")).contains("冻结"));

        Map<String, Object> unknown = service.resolveUser("nobody@example.com", "nobody");
        assertEquals(Boolean.FALSE, unknown.get("success"));
        assertTrue(String.valueOf(unknown.get("message")).contains("未匹配到系统用户"));
    }

    private static Map<String, Object> user(Long id, String userName, String realName, String email, int lock) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("user_id", id);
        row.put("user_name", userName);
        row.put("real_name", realName);
        row.put("eamil", email);
        row.put("is_lock", lock);
        return row;
    }
}
