package cn.gson.oasys.ai.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.Hashtable;
import java.util.concurrent.atomic.AtomicReference;

import javax.naming.AuthenticationException;
import javax.naming.CommunicationException;
import javax.naming.Context;
import javax.naming.directory.DirContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class LdapAuthServiceTest {

    private LdapAuthService service;

    @BeforeEach
    void setUp() {
        service = new LdapAuthService();
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "url", "ldap://ldap.example.com:389");
        ReflectionTestUtils.setField(service, "userDnPattern", "uid={0},ou=users,dc=example,dc=com");
        ReflectionTestUtils.setField(service, "timeoutMs", 3000);
    }

    @Test
    void reportsDisabledWhenNotConfigured() {
        ReflectionTestUtils.setField(service, "enabled", false);
        assertEquals(LdapAuthService.LdapAuthResult.DISABLED, service.authenticate("liming", "123456"));
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "url", "");
        assertEquals(LdapAuthService.LdapAuthResult.DISABLED, service.authenticate("liming", "123456"));
        ReflectionTestUtils.setField(service, "url", "ldap://ldap.example.com:389");
        ReflectionTestUtils.setField(service, "userDnPattern", "cn=users,dc=example,dc=com");
        assertEquals(LdapAuthService.LdapAuthResult.DISABLED, service.authenticate("liming", "123456"));
    }

    @Test
    void rejectsBlankCredentialsWithoutBinding() {
        assertEquals(LdapAuthService.LdapAuthResult.INVALID_CREDENTIALS, service.authenticate("", "123456"));
        assertEquals(LdapAuthService.LdapAuthResult.INVALID_CREDENTIALS, service.authenticate("liming", ""));
        assertEquals(LdapAuthService.LdapAuthResult.INVALID_CREDENTIALS, service.authenticate(null, null));
    }

    @Test
    void escapesDnSpecialCharacters() {
        assertEquals("li\\,ming", LdapAuthService.escapeDn("li,ming"));
        assertEquals("\\#admin", LdapAuthService.escapeDn("#admin"));
        assertEquals("\\ lead\\ ", LdapAuthService.escapeDn(" lead "));
        assertEquals("a\\+b\\=c\\\\d", LdapAuthService.escapeDn("a+b=c\\d"));
        assertEquals("", LdapAuthService.escapeDn(""));
    }

    @Test
    void bindsWithEscapedDnAndClosesContext() throws Exception {
        AtomicReference<Hashtable<String, String>> captured = new AtomicReference<>();
        DirContext context = mock(DirContext.class);
        ReflectionTestUtils.setField(service, "dirContextFactory",
                (LdapAuthService.DirContextFactory) env -> {
                    captured.set(env);
                    return context;
                });
        LdapAuthService.LdapAuthResult result = service.authenticate("li,ming", "secret-pass");
        assertEquals(LdapAuthService.LdapAuthResult.SUCCESS, result);
        Hashtable<String, String> env = captured.get();
        assertEquals("ldap://ldap.example.com:389", env.get(Context.PROVIDER_URL));
        assertEquals("uid=li\\,ming,ou=users,dc=example,dc=com", env.get(Context.SECURITY_PRINCIPAL));
        assertEquals("secret-pass", env.get(Context.SECURITY_CREDENTIALS));
        assertEquals("simple", env.get(Context.SECURITY_AUTHENTICATION));
        assertEquals("3000", env.get("com.sun.jndi.ldap.connect.timeout"));
        assertEquals("3000", env.get("com.sun.jndi.ldap.read.timeout"));
        verify(context).close();
    }

    @Test
    void mapsInvalidCredentialsAndUnavailableErrors() throws Exception {
        ReflectionTestUtils.setField(service, "dirContextFactory",
                (LdapAuthService.DirContextFactory) env -> {
                    throw new AuthenticationException("invalid credentials");
                });
        assertEquals(LdapAuthService.LdapAuthResult.INVALID_CREDENTIALS, service.authenticate("liming", "wrong"));

        ReflectionTestUtils.setField(service, "dirContextFactory",
                (LdapAuthService.DirContextFactory) env -> {
                    throw new CommunicationException("connection refused");
                });
        assertEquals(LdapAuthService.LdapAuthResult.UNAVAILABLE, service.authenticate("liming", "123456"));
        assertTrue(service.isEnabled());
    }
}
