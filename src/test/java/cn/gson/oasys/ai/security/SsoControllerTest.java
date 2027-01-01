package cn.gson.oasys.ai.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.controller.login.SsoController;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.LoginRecord;
import cn.gson.oasys.model.entity.user.User;
import cn.gson.oasys.services.user.UserLongRecordService;

class SsoControllerTest {

    private SsoService ssoService;
    private UserDao userDao;
    private UserLongRecordService loginRecordService;
    private SsoController controller;

    @BeforeEach
    void setUp() {
        ssoService = mock(SsoService.class);
        userDao = mock(UserDao.class);
        loginRecordService = mock(UserLongRecordService.class);
        controller = new SsoController();
        ReflectionTestUtils.setField(controller, "ssoService", ssoService);
        ReflectionTestUtils.setField(controller, "userDao", userDao);
        ReflectionTestUtils.setField(controller, "userLongRecordService", loginRecordService);
    }

    @Test
    void exposesSsoConfig() {
        when(ssoService.isConfigured()).thenReturn(true);
        when(ssoService.getProviderName()).thenReturn("企业 IdP");
        Map<String, Object> config = controller.ssoConfig();
        assertEquals(Boolean.TRUE, config.get("enabled"));
        assertEquals("企业 IdP", config.get("providerName"));
        assertEquals("/oauth2/login", config.get("loginUrl"));

        when(ssoService.isConfigured()).thenReturn(false);
        assertEquals(Boolean.FALSE, controller.ssoConfig().get("enabled"));
    }

    @Test
    void startsAuthorizationFlowAndRejectsWhenDisabled() {
        MockHttpSession session = new MockHttpSession();
        when(ssoService.isConfigured()).thenReturn(false);
        String disabled = controller.login(session);
        assertTrue(disabled.startsWith("redirect:/logins?error="));
        assertNull(session.getAttribute("sso_state"));

        when(ssoService.isConfigured()).thenReturn(true);
        when(ssoService.buildAuthorizationUrl(any())).thenReturn("https://idp.example.com/authorize?state=x");
        String redirect = controller.login(session);
        assertEquals("redirect:https://idp.example.com/authorize?state=x", redirect);
        assertNotNull(session.getAttribute("sso_state"));
    }

    @Test
    void callbackValidatesStateAndHandlesErrors() {
        MockHttpSession session = new MockHttpSession();
        when(ssoService.isConfigured()).thenReturn(true);

        session.setAttribute("sso_state", "expected-state");
        String mismatch = controller.callback("code", "wrong-state", null, null, new MockHttpServletRequest(), session);
        assertTrue(mismatch.startsWith("redirect:/logins?error="));
        assertNull(session.getAttribute("sso_state"));

        String providerError = controller.callback(null, null, "access_denied", "用户拒绝授权", new MockHttpServletRequest(), session);
        assertTrue(providerError.startsWith("redirect:/logins?error="));
        assertTrue(providerError.contains("%E5%8D%95%E7%82%B9%E7%99%BB%E5%BD%95%E5%A4%B1%E8%B4%A5"));
    }

    @Test
    void callbackCompletesLoginForMatchedUser() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("sso_state", "state-1");
        when(ssoService.isConfigured()).thenReturn(true);
        Map<String, Object> token = new LinkedHashMap<>();
        token.put("success", true);
        token.put("accessToken", "token-123");
        when(ssoService.exchangeCode("code-1")).thenReturn(token);
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("success", true);
        info.put("email", "liming@example.com");
        info.put("username", "liming");
        when(ssoService.fetchUserInfo("token-123")).thenReturn(info);
        Map<String, Object> resolved = new LinkedHashMap<>();
        resolved.put("success", true);
        resolved.put("userId", 4L);
        when(ssoService.resolveUser("liming@example.com", "liming")).thenReturn(resolved);
        User user = new User();
        user.setUserId(4L);
        user.setRealName("李明");
        when(userDao.findById(4L)).thenReturn(Optional.of(user));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/120.0.0.0");
        request.setRemoteAddr("127.0.0.1");
        String result = controller.callback("code-1", "state-1", null, null, request, session);
        assertEquals("redirect:/workspace", result);
        assertEquals(4L, session.getAttribute("userId"));
        verify(loginRecordService).save(any(LoginRecord.class));
    }

    @Test
    void callbackRejectsUnknownUser() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("sso_state", "state-1");
        when(ssoService.isConfigured()).thenReturn(true);
        Map<String, Object> token = new LinkedHashMap<>();
        token.put("success", true);
        token.put("accessToken", "token-123");
        when(ssoService.exchangeCode("code-1")).thenReturn(token);
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("success", true);
        info.put("email", "nobody@example.com");
        info.put("username", "nobody");
        when(ssoService.fetchUserInfo("token-123")).thenReturn(info);
        Map<String, Object> resolved = new LinkedHashMap<>();
        resolved.put("success", false);
        resolved.put("message", "单点登录账号未匹配到系统用户，请联系管理员");
        when(ssoService.resolveUser("nobody@example.com", "nobody")).thenReturn(resolved);
        String result = controller.callback("code-1", "state-1", null, null, new MockHttpServletRequest(), session);
        assertTrue(result.startsWith("redirect:/logins?error="));
        assertNull(session.getAttribute("userId"));
    }
}
