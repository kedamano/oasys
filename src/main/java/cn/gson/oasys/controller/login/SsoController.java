package cn.gson.oasys.controller.login;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import cn.gson.oasys.ai.security.SsoService;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.LoginRecord;
import cn.gson.oasys.model.entity.user.User;
import cn.gson.oasys.services.user.UserLongRecordService;
import eu.bitwalker.useragentutils.Browser;
import eu.bitwalker.useragentutils.UserAgent;
import eu.bitwalker.useragentutils.Version;

/**
 * OAuth2 / OIDC login endpoints: exposes the SSO availability for the login
 * page, starts the authorization-code flow and completes the callback by
 * mapping the external identity to a local account.
 */
@Controller
public class SsoController {

    private static final Logger logger = LoggerFactory.getLogger(SsoController.class);
    private static final String STATE_ATTR = "sso_state";

    @Autowired
    private SsoService ssoService;

    @Autowired
    private UserDao userDao;

    @Autowired
    private UserLongRecordService userLongRecordService;

    @GetMapping("/api/auth/sso-config")
    @ResponseBody
    public Map<String, Object> ssoConfig() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("enabled", ssoService.isConfigured());
        result.put("providerName", ssoService.getProviderName());
        result.put("loginUrl", "/oauth2/login");
        return result;
    }

    @GetMapping("/oauth2/login")
    public String login(HttpSession session) {
        if (!ssoService.isConfigured()) {
            return errorRedirect("单点登录未配置，请联系管理员");
        }
        String state = UUID.randomUUID().toString().replace("-", "");
        session.setAttribute(STATE_ATTR, state);
        return "redirect:" + ssoService.buildAuthorizationUrl(state);
    }

    @GetMapping("/oauth2/callback")
    public String callback(
            @RequestParam(value = "code", required = false) String code,
            @RequestParam(value = "state", required = false) String state,
            @RequestParam(value = "error", required = false) String error,
            @RequestParam(value = "error_description", required = false) String errorDescription,
            HttpServletRequest request,
            HttpSession session) {
        if (error != null && !error.trim().isEmpty()) {
            String detail = errorDescription != null && !errorDescription.trim().isEmpty() ? errorDescription.trim() : error.trim();
            return errorRedirect("单点登录失败：" + detail);
        }
        if (!ssoService.isConfigured()) {
            return errorRedirect("单点登录未配置，请联系管理员");
        }
        Object expected = session.getAttribute(STATE_ATTR);
        session.removeAttribute(STATE_ATTR);
        if (expected == null || state == null || !expected.toString().equals(state.trim())) {
            return errorRedirect("单点登录状态校验失败，请重试");
        }
        if (code == null || code.trim().isEmpty()) {
            return errorRedirect("单点登录未返回授权码");
        }
        Map<String, Object> tokenResult = ssoService.exchangeCode(code.trim());
        if (!Boolean.TRUE.equals(tokenResult.get("success"))) {
            return errorRedirect(String.valueOf(tokenResult.get("message")));
        }
        Map<String, Object> userInfo = ssoService.fetchUserInfo(String.valueOf(tokenResult.get("accessToken")));
        if (!Boolean.TRUE.equals(userInfo.get("success"))) {
            return errorRedirect(String.valueOf(userInfo.get("message")));
        }
        Map<String, Object> resolved = ssoService.resolveUser(
                String.valueOf(userInfo.get("email")), String.valueOf(userInfo.get("username")));
        if (!Boolean.TRUE.equals(resolved.get("success"))) {
            return errorRedirect(String.valueOf(resolved.get("message")));
        }
        Object userIdValue = resolved.get("userId");
        Long userId = userIdValue instanceof Number ? ((Number) userIdValue).longValue() : null;
        if (userId == null) {
            return errorRedirect("单点登录账号未匹配到系统用户，请联系管理员");
        }
        User user = userDao.findById(userId).orElse(null);
        if (user == null) {
            return errorRedirect("单点登录账号未匹配到系统用户，请联系管理员");
        }
        session.setAttribute("userId", user.getUserId());
        recordLogin(request, user);
        return "redirect:/workspace";
    }

    private void recordLogin(HttpServletRequest request, User user) {
        try {
            String userAgent = request.getHeader("User-Agent");
            Browser browser = UserAgent.parseUserAgentString(userAgent).getBrowser();
            Version version = browser.getVersion(userAgent);
            String info = browser.getName() + "/" + (version != null ? version.getVersion() : "unknown");
            userLongRecordService.save(new LoginRecord(clientIp(request), new Date(), info, user));
        } catch (Exception e) {
            logger.warn("Failed to record SSO login for user {}: {}", user.getUserId(), e.getMessage());
        }
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.trim().isEmpty()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.trim().isEmpty()) {
            return realIp.trim();
        }
        return request.getRemoteAddr() == null ? "" : request.getRemoteAddr();
    }

    private String errorRedirect(String message) {
        try {
            return "redirect:/logins?error=" + URLEncoder.encode(message == null ? "单点登录失败" : message, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            return "redirect:/logins?error=SSO_ERROR";
        }
    }
}
