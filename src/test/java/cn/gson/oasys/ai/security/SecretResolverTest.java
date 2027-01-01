package cn.gson.oasys.ai.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import com.sun.net.httpserver.HttpServer;

class SecretResolverTest {

    @TempDir
    Path tempDir;

    private SecretResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new SecretResolver();
        ReflectionTestUtils.setField(resolver, "vaultAddress", "http://127.0.0.1:8200");
        ReflectionTestUtils.setField(resolver, "vaultToken", "");
        ReflectionTestUtils.setField(resolver, "vaultNamespace", "");
        ReflectionTestUtils.setField(resolver, "vaultTimeoutMs", 3000);
    }

    @AfterEach
    void clearProperty() {
        System.clearProperty("OASYS_TEST_SECRET");
    }

    @Test
    void resolvesPlainEnvAndFileSecrets() throws Exception {
        assertEquals("plain-value", resolver.resolve("plain-value"));
        assertEquals("", resolver.resolve(""));
        assertEquals("abc123", resolver.resolve("  abc123  "));

        System.setProperty("OASYS_TEST_SECRET", "env-secret");
        assertEquals("env-secret", resolver.resolve("env:OASYS_TEST_SECRET"));
        assertEquals("", resolver.resolve("env:OASYS_MISSING_SECRET"));

        Path file = tempDir.resolve("api-key.txt");
        Files.write(file, "file-secret\n".getBytes(StandardCharsets.UTF_8));
        assertEquals("file-secret", resolver.resolve("file:" + file));
        Files.write(file, "rotated-secret".getBytes(StandardCharsets.UTF_8));
        resolver.clearCache();
        assertEquals("rotated-secret", resolver.resolve("file:" + file));
        assertEquals("", resolver.resolve("file:" + tempDir.resolve("missing.txt")));
    }

    @Test
    void resolvesVaultKvV2AndV1WithTokenHeaderAndCache() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/secret/data/oasys", exchange -> {
            requests.incrementAndGet();
            boolean authorized = "vault-token".equals(exchange.getRequestHeaders().getFirst("X-Vault-Token"));
            byte[] body;
            int status;
            if (authorized) {
                status = 200;
                body = "{\"data\":{\"data\":{\"zhipu.api.key\":\"vault-key\"}}}".getBytes(StandardCharsets.UTF_8);
            } else {
                status = 403;
                body = "{\"errors\":[\"permission denied\"]}".getBytes(StandardCharsets.UTF_8);
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.createContext("/v1/kv1/oasys", exchange -> {
            byte[] body = "{\"data\":{\"key\":\"kv1-secret\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        try {
            ReflectionTestUtils.setField(resolver, "vaultAddress", "http://127.0.0.1:" + server.getAddress().getPort());
            ReflectionTestUtils.setField(resolver, "vaultToken", "vault-token");

            assertEquals("vault-key", resolver.resolve("vault:secret/data/oasys#zhipu.api.key"));
            assertEquals("vault-key", resolver.resolve("vault:secret/data/oasys#zhipu.api.key"));
            assertEquals(1, requests.get());
            assertEquals("kv1-secret", resolver.resolve("vault:kv1/oasys#key"));
            assertEquals("", resolver.resolve("vault:secret/data/oasys"));
            assertEquals("", resolver.resolve("vault:secret/data/oasys#missing"));

            ReflectionTestUtils.setField(resolver, "vaultToken", "wrong-token");
            resolver.clearCache();
            assertEquals("", resolver.resolve("vault:secret/data/oasys#zhipu.api.key"));
            assertTrue(requests.get() >= 3);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void returnsEmptyWhenVaultTokenMissingOrUnreachable() throws Exception {
        assertEquals("", resolver.resolve("vault:secret/data/oasys#key"));
        ReflectionTestUtils.setField(resolver, "vaultToken", "token");
        ReflectionTestUtils.setField(resolver, "vaultAddress", "http://127.0.0.1:1");
        ReflectionTestUtils.setField(resolver, "vaultTimeoutMs", 500);
        assertEquals("", resolver.resolve("vault:secret/data/oasys#key"));
    }

    @Test
    void parsesVaultReferenceEdgeCases() {
        assertEquals("", resolver.resolve("vault:"));
        assertEquals("", resolver.resolve("vault:#field"));
        assertEquals("", resolver.resolve("vault:secret/data/oasys#"));
    }
}
