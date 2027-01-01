package cn.gson.oasys.ai.security;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

/**
 * Resolves secret references from external sources so API keys never need to be
 * committed to the repository: {@code file:/path/to/secret},
 * {@code env:VAR_NAME} or {@code vault:<path>#<field>} (HashiCorp Vault KV
 * v1/v2). Plain values pass through unchanged.
 */
@Component
public class SecretResolver {

    private static final Logger logger = LoggerFactory.getLogger(SecretResolver.class);
    private static final long VAULT_CACHE_TTL_MS = 60_000L;
    private static final long FILE_CACHE_TTL_MS = 5_000L;

    @Value("${app.secrets.vault.address:http://127.0.0.1:8200}")
    private String vaultAddress;

    @Value("${app.secrets.vault.token:}")
    private String vaultToken;

    @Value("${app.secrets.vault.namespace:}")
    private String vaultNamespace;

    @Value("${app.secrets.vault.timeout-ms:5000}")
    private int vaultTimeoutMs;

    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    private static class CacheEntry {
        final String value;
        final long expiresAt;

        CacheEntry(String value, long expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }
    }

    public String resolve(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return raw;
        }
        if (value.startsWith("file:")) {
            return cached("file:" + value, FILE_CACHE_TTL_MS, () -> readFile(value.substring(5).trim()));
        }
        if (value.startsWith("env:")) {
            String name = value.substring(4).trim();
            String resolved = System.getenv(name);
            if (resolved == null) {
                resolved = System.getProperty(name);
            }
            return resolved == null ? "" : resolved;
        }
        if (value.startsWith("vault:")) {
            return cached("vault:" + value, VAULT_CACHE_TTL_MS, () -> readVault(value.substring(6).trim()));
        }
        return value;
    }

    public void clearCache() {
        cache.clear();
    }

    private String cached(String key, long ttlMs, SecretSupplier supplier) {
        long now = System.currentTimeMillis();
        CacheEntry entry = cache.get(key);
        if (entry != null && entry.expiresAt > now) {
            return entry.value;
        }
        String resolved = supplier.get();
        if (resolved == null) {
            resolved = "";
        }
        cache.put(key, new CacheEntry(resolved, now + ttlMs));
        return resolved;
    }

    private String readFile(String path) {
        try {
            Path target = Paths.get(path);
            return new String(Files.readAllBytes(target), StandardCharsets.UTF_8).trim();
        } catch (Exception e) {
            logger.warn("Failed to read secret file {}: {}", path, e.getMessage());
            return "";
        }
    }

    private String readVault(String reference) {
        int separator = reference.indexOf('#');
        if (separator <= 0 || separator == reference.length() - 1) {
            logger.warn("Invalid vault secret reference, expected vault:<path>#<field>");
            return "";
        }
        String path = reference.substring(0, separator).trim();
        String field = reference.substring(separator + 1).trim();
        if (vaultToken == null || vaultToken.trim().isEmpty()) {
            logger.warn("Vault secret requested but app.secrets.vault.token is not configured");
            return "";
        }
        String base = vaultAddress == null ? "" : vaultAddress.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL(base + "/v1/" + path);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(Math.max(1000, vaultTimeoutMs));
            conn.setReadTimeout(Math.max(1000, vaultTimeoutMs));
            conn.setRequestProperty("X-Vault-Token", vaultToken.trim());
            if (vaultNamespace != null && !vaultNamespace.trim().isEmpty()) {
                conn.setRequestProperty("X-Vault-Namespace", vaultNamespace.trim());
            }
            conn.setRequestProperty("Accept", "application/json");
            int status = conn.getResponseCode();
            if (status != 200) {
                logger.warn("Vault returned HTTP {} for secret path {}", status, path);
                return "";
            }
            String body = readAll(conn.getInputStream());
            JSONObject root = JSON.parseObject(body);
            if (root == null) {
                return "";
            }
            JSONObject data = root.getJSONObject("data");
            if (data == null) {
                return "";
            }
            if (data.get("data") instanceof JSONObject) {
                data = data.getJSONObject("data");
            }
            String secret = data.getString(field);
            return secret == null ? "" : secret.trim();
        } catch (Exception e) {
            logger.warn("Failed to read vault secret {}: {}", path, e.getMessage());
            return "";
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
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

    private interface SecretSupplier {
        String get();
    }
}
