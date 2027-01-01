package cn.gson.oasys.ai.security;

import java.util.Hashtable;

import javax.naming.AuthenticationException;
import javax.naming.Context;
import javax.naming.NamingException;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Optional LDAP bind authentication for the login page. Users keep their
 * local OASYS account (matched by username); the password is verified by
 * binding to the configured LDAP server with a DN built from
 * app.ldap.user-dn-pattern, where {0} is replaced by the escaped username.
 */
@Service
public class LdapAuthService {

    private static final Logger logger = LoggerFactory.getLogger(LdapAuthService.class);

    public enum LdapAuthResult {
        SUCCESS,
        INVALID_CREDENTIALS,
        UNAVAILABLE,
        DISABLED
    }

    public interface DirContextFactory {
        DirContext create(Hashtable<String, String> env) throws NamingException;
    }

    @Value("${app.ldap.enabled:false}")
    private boolean enabled;

    @Value("${app.ldap.url:}")
    private String url;

    @Value("${app.ldap.user-dn-pattern:}")
    private String userDnPattern;

    @Value("${app.ldap.timeout-ms:5000}")
    private int timeoutMs;

    private DirContextFactory dirContextFactory = env -> new InitialDirContext(env);

    public boolean isEnabled() {
        return enabled && url != null && !url.trim().isEmpty()
                && userDnPattern != null && userDnPattern.contains("{0}");
    }

    public LdapAuthResult authenticate(String username, String password) {
        if (!isEnabled()) {
            return LdapAuthResult.DISABLED;
        }
        if (username == null || username.trim().isEmpty() || password == null || password.isEmpty()) {
            return LdapAuthResult.INVALID_CREDENTIALS;
        }
        String dn = userDnPattern.replace("{0}", escapeDn(username.trim()));
        Hashtable<String, String> env = new Hashtable<>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
        env.put(Context.PROVIDER_URL, url.trim());
        env.put(Context.SECURITY_AUTHENTICATION, "simple");
        env.put(Context.SECURITY_PRINCIPAL, dn);
        env.put(Context.SECURITY_CREDENTIALS, password);
        env.put("com.sun.jndi.ldap.connect.timeout", String.valueOf(Math.max(500, timeoutMs)));
        env.put("com.sun.jndi.ldap.read.timeout", String.valueOf(Math.max(500, timeoutMs)));
        DirContext context = null;
        try {
            context = dirContextFactory.create(env);
            return LdapAuthResult.SUCCESS;
        } catch (AuthenticationException e) {
            return LdapAuthResult.INVALID_CREDENTIALS;
        } catch (NamingException | RuntimeException e) {
            logger.warn("LDAP authentication unavailable: {}", e.getMessage());
            return LdapAuthResult.UNAVAILABLE;
        } finally {
            if (context != null) {
                try {
                    context.close();
                } catch (NamingException ignored) {
                    // ignore close failures
                }
            }
        }
    }

    public static String escapeDn(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean special = c == '\\' || c == ',' || c == '+' || c == '"' || c == '<' || c == '>' || c == ';' || c == '=';
            boolean leading = i == 0 && (c == ' ' || c == '#');
            boolean trailing = i == value.length() - 1 && c == ' ';
            if (special || leading || trailing) {
                builder.append('\\');
            }
            builder.append(c);
        }
        return builder.toString();
    }
}
