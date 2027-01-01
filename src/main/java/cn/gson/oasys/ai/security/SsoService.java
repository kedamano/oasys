package cn.gson.oasys.ai.security;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

/**
 * OAuth2 / OIDC authorization-code login: builds the authorize redirect,
 * exchanges the code at the token endpoint, fetches userinfo and maps the
 * external identity to an existing OASYS account by email or username.
 */
@Service
public class SsoService {

    private static final Logger logger = LoggerFactory.getLogger(SsoService.class);

    @Value("${app.sso.enabled:false}")
    private boolean enabled;

    @Value("${app.sso.provider-name:企业单点登录}")
    private String providerName;

    @Value("${app.sso.client-id:}")
    private String clientId;

    @Value("${app.sso.client-secret:}")
    private String clientSecret;

    @Value("${app.sso.authorize-uri:}")
    private String authorizeUri;

    @Value("${app.sso.token-uri:}")
    private String tokenUri;

    @Value("${app.sso.userinfo-uri:}")
    private String userinfoUri;

    @Value("${app.sso.redirect-uri:http://localhost:8088/oauth2/callback}")
    private String redirectUri;

    @Value("${app.sso.scope:openid profile email}")
    private String scope;

    @Value("${app.sso.email-attribute:email}")
    private String emailAttribute;

    @Value("${app.sso.username-attribute:preferred_username}")
    private String usernameAttribute;

    @Value("${app.sso.name-attribute:name}")
    private String nameAttribute;

    @Value("${app.sso.timeout-ms:5000}")
    private int timeoutMs;

    @Autowired(required = false)
    private JdbcTemplate jdbc;

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isConfigured() {
        return enabled && notBlank(clientId) && notBlank(authorizeUri) && notBlank(tokenUri)
                && notBlank(userinfoUri) && notBlank(redirectUri);
    }

    public String getProviderName() {
        return notBlank(providerName) ? providerName.trim() : "企业单点登录";
    }

    public String buildAuthorizationUrl(String state) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(authorizeUri.trim())
                .queryParam("response_type", "code")
                .queryParam("client_id", clientId.trim())
                .queryParam("redirect_uri", redirectUri.trim())
                .queryParam("scope", notBlank(scope) ? scope.trim() : "openid profile email");
        if (notBlank(state)) {
            builder.queryParam("state", state);
        }
        return builder.build().encode().toUriString();
    }

    public Map<String, Object> exchangeCode(String code) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!notBlank(tokenUri)) {
            return fail(result, "单点登录令牌端点未配置");
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("grant_type", "authorization_code");
        params.put("code", code == null ? "" : code);
        params.put("redirect_uri", redirectUri == null ? "" : redirectUri.trim());
        params.put("client_id", clientId == null ? "" : clientId.trim());
        params.put("client_secret", clientSecret == null ? "" : clientSecret.trim());
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(tokenUri.trim()).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(timeout());
            conn.setReadTimeout(timeout());
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            byte[] payload = formEncode(params).getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(payload);
            }
            int status = conn.getResponseCode();
            if (status != 200) {
                logger.warn("SSO token endpoint returned HTTP {}", status);
                return fail(result, "单点登录令牌交换失败（HTTP " + status + "）");
            }
            JSONObject body = JSON.parseObject(readAll(conn.getInputStream()));
            String accessToken = body == null ? null : body.getString("access_token");
            if (accessToken == null || accessToken.trim().isEmpty()) {
                return fail(result, "单点登录令牌端点未返回 access_token");
            }
            result.put("success", true);
            result.put("accessToken", accessToken.trim());
            result.put("tokenType", body.getString("token_type"));
            return result;
        } catch (Exception e) {
            logger.warn("SSO token exchange failed: {}", e.getMessage());
            return fail(result, "单点登录令牌交换失败，请稍后重试");
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    public Map<String, Object> fetchUserInfo(String accessToken) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!notBlank(userinfoUri)) {
            return fail(result, "单点登录用户信息端点未配置");
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(userinfoUri.trim()).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(timeout());
            conn.setReadTimeout(timeout());
            conn.setRequestProperty("Authorization", "Bearer " + (accessToken == null ? "" : accessToken.trim()));
            conn.setRequestProperty("Accept", "application/json");
            int status = conn.getResponseCode();
            if (status != 200) {
                logger.warn("SSO userinfo endpoint returned HTTP {}", status);
                return fail(result, "获取单点登录用户信息失败（HTTP " + status + "）");
            }
            JSONObject body = JSON.parseObject(readAll(conn.getInputStream()));
            if (body == null) {
                return fail(result, "单点登录用户信息为空");
            }
            result.put("success", true);
            result.put("email", attribute(body, emailAttribute));
            result.put("username", attribute(body, usernameAttribute));
            result.put("name", attribute(body, nameAttribute));
            result.put("attributes", body);
            return result;
        } catch (Exception e) {
            logger.warn("SSO userinfo fetch failed: {}", e.getMessage());
            return fail(result, "获取单点登录用户信息失败，请稍后重试");
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    public Map<String, Object> resolveUser(String email, String username) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (jdbc == null) {
            return fail(result, "用户查询服务不可用");
        }
        List<Map<String, Object>> rows = new java.util.ArrayList<>();
        try {
            String mail = email == null ? "" : email.trim();
            String account = username == null ? "" : username.trim();
            if (!mail.isEmpty()) {
                rows = jdbc.queryForList(
                        "SELECT user_id, user_name, real_name, eamil, is_lock FROM aoa_user WHERE LOWER(eamil) = LOWER(?) LIMIT 1",
                        mail);
            }
            if (rows.isEmpty() && !account.isEmpty()) {
                rows = jdbc.queryForList(
                        "SELECT user_id, user_name, real_name, eamil, is_lock FROM aoa_user WHERE user_name = ? LIMIT 1",
                        account);
            }
        } catch (Exception e) {
            logger.warn("Failed to resolve SSO user: {}", e.getMessage());
            return fail(result, "查询单点登录账号失败，请稍后重试");
        }
        if (rows.isEmpty()) {
            return fail(result, "单点登录账号未匹配到系统用户，请联系管理员");
        }
        Map<String, Object> row = rows.get(0);
        Object lock = row.get("is_lock");
        if (lock instanceof Number && ((Number) lock).intValue() == 1) {
            return fail(result, "账号已被冻结，请联系管理员");
        }
        result.put("success", true);
        result.put("userId", toLong(row.get("user_id")));
        result.put("userName", str(row.get("user_name")));
        result.put("realName", str(row.get("real_name")));
        result.put("email", str(row.get("eamil")));
        return result;
    }

    private String attribute(JSONObject body, String name) {
        if (!notBlank(name)) {
            return "";
        }
        Object value = body.get(name.trim());
        return value == null ? "" : String.valueOf(value).trim();
    }

    private String formEncode(Map<String, String> params) {
        StringBuilder builder = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (builder.length() > 0) {
                builder.append('&');
            }
            builder.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8));
            builder.append('=');
            builder.append(URLEncoder.encode(entry.getValue() == null ? "" : entry.getValue(), StandardCharsets.UTF_8));
        }
        return builder.toString();
    }

    private String readAll(InputStream in) throws Exception {
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
        }
        return builder.toString();
    }

    private int timeout() {
        return Math.max(1000, timeoutMs);
    }

    private static Map<String, Object> fail(Map<String, Object> result, String message) {
        result.put("success", false);
        result.put("message", message);
        return result;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static Long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
