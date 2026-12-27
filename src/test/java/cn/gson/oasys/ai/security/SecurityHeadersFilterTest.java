package cn.gson.oasys.ai.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SecurityHeadersFilterTest {

    private final SecurityHeadersFilter filter = new SecurityHeadersFilter();

    @Test
    void addsSecurityHeadersAndRequestId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/workspace/me");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
        });
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
        assertEquals("SAMEORIGIN", response.getHeader("X-Frame-Options"));
        assertEquals("strict-origin-when-cross-origin", response.getHeader("Referrer-Policy"));
        assertNotNull(response.getHeader("Permissions-Policy"));
        String csp = response.getHeader("Content-Security-Policy");
        assertTrue(csp.contains("script-src 'self'"));
        assertTrue(csp.contains("frame-ancestors 'self'"));
        assertNotNull(response.getHeader("X-Request-Id"));
        assertEquals(16, response.getHeader("X-Request-Id").length());
    }

    @Test
    void reusesValidIncomingRequestIdAndRejectsInvalid() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/health");
        request.addHeader("X-Request-Id", "abc12345-xyz");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
        });
        assertEquals("abc12345-xyz", response.getHeader("X-Request-Id"));

        MockHttpServletRequest bad = new MockHttpServletRequest("GET", "/api/health");
        bad.addHeader("X-Request-Id", "<script>alert(1)</script>");
        MockHttpServletResponse badResponse = new MockHttpServletResponse();
        filter.doFilter(bad, badResponse, (req, res) -> {
        });
        assertTrue(badResponse.getHeader("X-Request-Id").matches("[a-f0-9]{16}"));
    }

    @Test
    void appliesCachePolicyForHashedAssetsAndHtml() throws Exception {
        MockHttpServletRequest asset = new MockHttpServletRequest("GET", "/app/assets/index-abc.js");
        MockHttpServletResponse assetResponse = new MockHttpServletResponse();
        filter.doFilter(asset, assetResponse, (req, res) -> {
        });
        assertEquals("public, max-age=31536000, immutable", assetResponse.getHeader("Cache-Control"));

        MockHttpServletRequest page = new MockHttpServletRequest("GET", "/app/login.html");
        MockHttpServletResponse pageResponse = new MockHttpServletResponse();
        filter.doFilter(page, pageResponse, (req, res) -> {
        });
        assertEquals("no-cache", pageResponse.getHeader("Cache-Control"));
    }

    @Test
    void clearsRequestIdFromMdcAfterRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/health");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> assertNotNull(MDC.get(SecurityHeadersFilter.REQUEST_ID_MDC_KEY)));
        assertNull(MDC.get(SecurityHeadersFilter.REQUEST_ID_MDC_KEY));
    }
}
