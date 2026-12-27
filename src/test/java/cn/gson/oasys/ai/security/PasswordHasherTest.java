package cn.gson.oasys.ai.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PasswordHasherTest {

    @Test
    void hashProducesVersionedPbkdf2Format() {
        String hashed = PasswordHasher.hash("123456");
        assertTrue(hashed.startsWith("pbkdf2$120000$"));
        assertEquals(4, hashed.split("\\$").length);
        assertTrue(PasswordHasher.isHashed(hashed));
    }

    @Test
    void hashUsesRandomSaltSoSamePasswordDiffers() {
        String first = PasswordHasher.hash("123456");
        String second = PasswordHasher.hash("123456");
        assertNotEquals(first, second);
        assertTrue(PasswordHasher.matches("123456", first));
        assertTrue(PasswordHasher.matches("123456", second));
    }

    @Test
    void matchesRejectsWrongPassword() {
        String hashed = PasswordHasher.hash("correct-horse");
        assertFalse(PasswordHasher.matches("wrong-horse", hashed));
        assertFalse(PasswordHasher.matches("", hashed));
        assertFalse(PasswordHasher.matches(null, hashed));
    }

    @Test
    void matchesSupportsLegacyPlaintextPasswords() {
        assertTrue(PasswordHasher.matches("123456", "123456"));
        assertFalse(PasswordHasher.matches("123456", "654321"));
        assertFalse(PasswordHasher.isHashed("123456"));
    }

    @Test
    void needsUpgradeFlagsLegacyAndLowerIterationHashes() {
        assertTrue(PasswordHasher.needsUpgrade("123456"));
        assertTrue(PasswordHasher.needsUpgrade("pbkdf2$1000$c2FsdA==$aGFzaA=="));
        assertTrue(PasswordHasher.needsUpgrade("pbkdf2$broken"));
        assertFalse(PasswordHasher.needsUpgrade(PasswordHasher.hash("123456")));
    }

    @Test
    void matchesRejectsTamperedOrMalformedHashes() {
        String hashed = PasswordHasher.hash("123456");
        String[] parts = hashed.split("\\$");
        String tampered = parts[0] + "$" + parts[1] + "$" + parts[2] + "$" + parts[3].substring(0, parts[3].length() - 2) + "AA";
        assertFalse(PasswordHasher.matches("123456", tampered));
        assertFalse(PasswordHasher.matches("123456", "pbkdf2$notanumber$c2FsdA==$aGFzaA=="));
        assertFalse(PasswordHasher.matches("123456", "pbkdf2$120000$!!!$!!!"));
        assertFalse(PasswordHasher.matches("123456", null));
    }
}
