package cn.gson.oasys.ai.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;

import javax.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CsrfFilterTest {

    private final CsrfFilter filter = new CsrfFilter();

    @Test
    void setsCookieOnSafeRequests() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/workspace/me");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean(false);
        filter.doFilter(request, response, (req, res) -> called.set(true));
        assertTrue(called.get());
        String setCookie = response.getHeader("Set-Cookie");
        assertNotNull(setCookie);
        assertTrue(setCookie.startsWith("XSRF-TOKEN="));
        assertTrue(setCookie.contains("SameSite=Lax"));
        assertFalse(setCookie.contains("HttpOnly"));
    }

    @Test
    void keepsExistingValidCookie() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/workspace");
        request.setCookies(new Cookie("XSRF-TOKEN", "abcdef0123456789abcdef0123456789"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
        });
        assertNull(response.getHeader("Set-Cookie"));
    }

    @Test
    void rejectsUnsafeRequestWithoutMatchingToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/workspace/tasks");
        request.setCookies(new Cookie("XSRF-TOKEN", "abcdef0123456789abcdef0123456789"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean(false);
        filter.doFilter(request, response, (req, res) -> called.set(true));
        assertFalse(called.get());
        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("CSRF 校验失败"));

        MockHttpServletRequest mismatch = new MockHttpServletRequest("DELETE", "/api/workspace/notes/1");
        mismatch.setCookies(new Cookie("XSRF-TOKEN", "abcdef0123456789abcdef0123456789"));
        mismatch.addHeader("X-CSRF-Token", "00000000000000000000000000000000");
        MockHttpServletResponse mismatchResponse = new MockHttpServletResponse();
        filter.doFilter(mismatch, mismatchResponse, (req, res) -> called.set(true));
        assertFalse(called.get());
        assertEquals(403, mismatchResponse.getStatus());
    }

    @Test
    void acceptsHeaderOrFormToken() throws Exception {
        MockHttpServletRequest headerRequest = new MockHttpServletRequest("PUT", "/api/workspace/notes/1");
        headerRequest.setCookies(new Cookie("XSRF-TOKEN", "abcdef0123456789abcdef0123456789"));
        headerRequest.addHeader("X-CSRF-Token", "abcdef0123456789abcdef0123456789");
        MockHttpServletResponse headerResponse = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean(false);
        filter.doFilter(headerRequest, headerResponse, (req, res) -> called.set(true));
        assertTrue(called.get());

        MockHttpServletRequest formRequest = new MockHttpServletRequest("POST", "/logins");
        formRequest.setCookies(new Cookie("XSRF-TOKEN", "abcdef0123456789abcdef0123456789"));
        formRequest.addParameter("_csrf", "abcdef0123456789abcdef0123456789");
        MockHttpServletResponse formResponse = new MockHttpServletResponse();
        AtomicBoolean formCalled = new AtomicBoolean(false);
        filter.doFilter(formRequest, formResponse, (req, res) -> formCalled.set(true));
        assertTrue(formCalled.get());
    }

    @Test
    void exemptsOpenApiBearerEndpointsAndReplacesInvalidCookie() throws Exception {
        MockHttpServletRequest openRequest = new MockHttpServletRequest("POST", "/api/open/v1/tools/approve_process");
        MockHttpServletResponse openResponse = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean(false);
        filter.doFilter(openRequest, openResponse, (req, res) -> called.set(true));
        assertTrue(called.get());

        MockHttpServletRequest invalid = new MockHttpServletRequest("GET", "/workspace");
        invalid.setCookies(new Cookie("XSRF-TOKEN", "bad"));
        MockHttpServletResponse invalidResponse = new MockHttpServletResponse();
        filter.doFilter(invalid, invalidResponse, (req, res) -> {
        });
        String setCookie = invalidResponse.getHeader("Set-Cookie");
        assertNotNull(setCookie);
        assertTrue(setCookie.matches("XSRF-TOKEN=[a-f0-9]{48}; Path=/; SameSite=Lax"));
    }
}
