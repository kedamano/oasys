package cn.gson.oasys.controller.login;

import java.io.IOException;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import cn.gson.oasys.ai.security.LdapAuthService;
import cn.gson.oasys.ai.security.PasswordHasher;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.LoginRecord;
import cn.gson.oasys.model.entity.user.User;
import cn.gson.oasys.services.user.UserLongRecordService;
import eu.bitwalker.useragentutils.Browser;
import eu.bitwalker.useragentutils.UserAgent;
import eu.bitwalker.useragentutils.Version;

@Controller
@RequestMapping("/")
public class LoginsController {

    @Autowired
    private UserDao uDao;

    @Autowired
    UserLongRecordService ulService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired(required = false)
    private LdapAuthService ldapAuthService;

    public static final String CAPTCHA_KEY = "session_captcha";

    private static final String LOGIN_PAGE = "/app/login.html";
    private static final int MAX_FAILURES = 5;
    private static final long LOCK_MILLIS = 10 * 60 * 1000L;

    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

    private static class Attempt {
        int failures;
        long lockedUntil;
    }

    @RequestMapping(value = "logins", method = RequestMethod.GET)
    public String login(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute("userId") != null) {
            return "redirect:/workspace";
        }
        return "redirect:" + LOGIN_PAGE;
    }

    @RequestMapping("loginout")
    public String loginout(HttpSession session) {
        session.removeAttribute("userId");
        session.invalidate();
        return "redirect:" + LOGIN_PAGE;
    }

    @RequestMapping(value = "logins", method = RequestMethod.POST)
    public String loginCheck(HttpSession session, HttpServletRequest req) throws UnknownHostException {
        String userName = req.getParameter("userName") == null ? "" : req.getParameter("userName").trim();
        String password = req.getParameter("password") == null ? "" : req.getParameter("password");
        String ca = req.getParameter("code") == null ? "" : req.getParameter("code").trim().toLowerCase();
        String attemptKey = userName.toLowerCase() + "|" + (req.getRemoteAddr() == null ? "" : req.getRemoteAddr());
        Attempt attempt = attempts.computeIfAbsent(attemptKey, k -> new Attempt());
        synchronized (attempt) {
            if (attempt.lockedUntil > System.currentTimeMillis()) {
                long minutes = Math.max(1, (attempt.lockedUntil - System.currentTimeMillis()) / 60000 + 1);
                return loginError("登录失败次数过多，请 " + minutes + " 分钟后再试", userName);
            }
        }
        String sessionCode = (String) req.getSession().getAttribute(CAPTCHA_KEY);
        if (sessionCode == null || !ca.equals(sessionCode.toLowerCase())) {
            return loginError("验证码输入错误，请重新输入", userName);
        }
        User user = findUserByAccount(userName);
        boolean localValid = user != null && PasswordHasher.matches(password, user.getPassword());
        boolean ldapValid = false;
        if (!localValid && ldapAuthService != null && ldapAuthService.isEnabled()) {
            LdapAuthService.LdapAuthResult ldapResult = ldapAuthService.authenticate(userName, password);
            if (ldapResult == LdapAuthService.LdapAuthResult.SUCCESS) {
                if (user == null) {
                    return loginError("LDAP 认证成功，但未找到对应的系统账号，请联系管理员", userName);
                }
                ldapValid = true;
            }
        }
        if (!localValid && !ldapValid) {
            recordFailure(attemptKey);
            return loginError("账号或密码错误", userName);
        }
        attempts.remove(attemptKey);
        if (user.getIsLock() == 1) {
            return loginError("账号已被冻结，请联系管理员", userName);
        }
        if (localValid && PasswordHasher.needsUpgrade(user.getPassword())) {
            jdbc.update("UPDATE aoa_user SET password = ? WHERE user_id = ?", PasswordHasher.hash(password), user.getUserId());
        }
        Object sessionId = session.getAttribute("userId");
        if (sessionId != null && sessionId.equals(user.getUserId())) {
            return "redirect:/workspace";
        }
        session.setAttribute("userId", user.getUserId());
        String userAgent = req.getHeader("User-Agent");
        Browser browser = UserAgent.parseUserAgentString(userAgent).getBrowser();
        Version version = browser.getVersion(userAgent);
        String info = browser.getName() + "/" + (version != null ? version.getVersion() : "unknown");
        ulService.save(new LoginRecord(clientIp(req), new Date(), info, user));
        return "redirect:/workspace";
    }

    private User findUserByAccount(String account) {
        if (account == null || account.isEmpty()) {
            return null;
        }
        List<User> users = uDao.findByAccount(account);
        return users == null || users.isEmpty() ? null : users.get(0);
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

    @RequestMapping("handlehas")
    public String handleHas(HttpSession session) {
        return session.getAttribute("userId") != null ? "redirect:/workspace" : "redirect:" + LOGIN_PAGE;
    }

    @RequestMapping("captcha")
    public void captcha(HttpServletRequest request, HttpServletResponse response, HttpSession session) throws IOException {
        response.setHeader("Pragma", "No-cache");
        response.setHeader("Cache-Control", "no-cache");
        response.setDateHeader("Expires", 0);
        response.setContentType("image/jpeg");
        String verifyCode = VerifyCodeUtils.generateVerifyCode(4);
        session.setAttribute(CAPTCHA_KEY, verifyCode.toLowerCase());
        int w = 135, h = 40;
        VerifyCodeUtils.outputImage(w, h, response.getOutputStream(), verifyCode);
    }

    private void recordFailure(String key) {
        Attempt attempt = attempts.computeIfAbsent(key, k -> new Attempt());
        synchronized (attempt) {
            attempt.failures++;
            if (attempt.failures >= MAX_FAILURES) {
                attempt.lockedUntil = System.currentTimeMillis() + LOCK_MILLIS;
                attempt.failures = 0;
            }
        }
    }

    private String loginError(String message, String userName) {
        try {
            String encoded = URLEncoder.encode(message, StandardCharsets.UTF_8.name());
            String user = URLEncoder.encode(userName == null ? "" : userName, StandardCharsets.UTF_8.name());
            return "redirect:" + LOGIN_PAGE + "?error=" + encoded + "&userName=" + user;
        } catch (Exception e) {
            return "redirect:" + LOGIN_PAGE;
        }
    }
}
