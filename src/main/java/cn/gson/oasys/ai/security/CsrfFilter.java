package cn.gson.oasys.ai.security;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Double-submit cookie CSRF protection for state-changing requests. A random
 * token is stored in a readable XSRF-TOKEN cookie; browser clients echo it in
 * the X-CSRF-Token header and the login form submits it as _csrf. Bearer-token
 * Open API endpoints are exempt because they do not rely on ambient cookies.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class CsrfFilter implements Filter {

    public static final String COOKIE_NAME = "XSRF-TOKEN";
    public static final String HEADER_NAME = "X-CSRF-Token";
    public static final String PARAM_NAME = "_csrf";

    private static final Set<String> SAFE_METHODS = new HashSet<>(Arrays.asList("GET", "HEAD", "OPTIONS", "TRACE"));
    private static final String TOKEN_PATTERN = "[A-Za-z0-9_-]{16,64}";
    private static final SecureRandom RANDOM = new SecureRandom();

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest) || !(response instanceof HttpServletResponse)) {
            chain.doFilter(request, response);
            return;
        }
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        String path = httpRequest.getRequestURI() == null ? "" : httpRequest.getRequestURI();
        String cookieToken = readCookie(httpRequest, COOKIE_NAME);
        if (cookieToken == null || !cookieToken.matches(TOKEN_PATTERN)) {
            cookieToken = generateToken();
            writeCookie(httpRequest, httpResponse, cookieToken);
        }
        if (SAFE_METHODS.contains(httpRequest.getMethod().toUpperCase()) || exempt(path)) {
            chain.doFilter(request, response);
            return;
        }
        String provided = httpRequest.getHeader(HEADER_NAME);
        if (provided == null || provided.trim().isEmpty()) {
            provided = httpRequest.getHeader("X-XSRF-TOKEN");
        }
        if (provided == null || provided.trim().isEmpty()) {
            provided = httpRequest.getParameter(PARAM_NAME);
        }
        if (provided != null && provided.trim().equals(cookieToken)) {
            chain.doFilter(request, response);
            return;
        }
        reject(httpResponse);
    }

    private boolean exempt(String path) {
        return path.startsWith("/api/open/");
    }

    private String readCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private void writeCookie(HttpServletRequest request, HttpServletResponse response, String token) {
        StringBuilder header = new StringBuilder();
        header.append(COOKIE_NAME).append('=').append(token)
                .append("; Path=/; SameSite=Lax");
        if (request.isSecure()) {
            header.append("; Secure");
        }
        response.addHeader("Set-Cookie", header.toString());
    }

    private void reject(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"success\":false,\"message\":\"CSRF 校验失败，请刷新页面后重试\",\"status\":403}");
    }

    private String generateToken() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        StringBuilder builder = new StringBuilder();
        for (byte b : bytes) {
            builder.append(String.format("%02x", b));
        }
        return builder.toString();
    }
}
