package cn.gson.oasys.ai.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class SensitiveMaskerTest {

    @Test
    void masksIdCard() {
        assertEquals("110101********1234", SensitiveMasker.maskIdCard("110101199001011234"));
        assertEquals("110101********123X", SensitiveMasker.maskIdCard("11010119900101123X"));
    }

    @Test
    void masksBankCard() {
        assertEquals("**** **** **** 0567", SensitiveMasker.maskBankCard("6222021234567890567"));
        assertEquals("**** **** **** 1234", SensitiveMasker.maskBankCard("6222 0212 3456 1234"));
    }

    @Test
    void masksPhone() {
        assertEquals("138****5678", SensitiveMasker.maskPhone("13812345678"));
    }

    @Test
    void masksTextWithMixedSensitiveNumbers() {
        String text = "联系人电话 13812345678，身份证 110101199001011234，银行卡 6222021234567890567，金额 5000 元";
        String masked = SensitiveMasker.maskText(text);
        assertFalse(masked.contains("13812345678"));
        assertFalse(masked.contains("110101199001011234"));
        assertFalse(masked.contains("6222021234567890567"));
        assertTrue(masked.contains("138****5678"));
        assertTrue(masked.contains("110101********1234"));
        assertTrue(masked.contains("**** **** **** 0567"));
        assertTrue(masked.contains("5000"));
    }

    @Test
    void masksMapByKeyAndRecursively() {
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("phone", "13812345678");
        nested.put("salary", 12000);
        nested.put("note", "身份证 110101199001011234");
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("name", "小罗");
        source.put("idcard", "110101199001011234");
        source.put("bank", "6222021234567890567");
        source.put("userTel", "13812345678");
        source.put("password", "secret");
        source.put("salary", 15000);
        source.put("detail", nested);
        source.put("phones", Arrays.asList("13812345678", "13900001111"));

        Map<String, Object> masked = SensitiveMasker.maskMap(source);
        assertEquals("小罗", masked.get("name"));
        assertEquals("110101********1234", masked.get("idcard"));
        assertEquals("**** **** **** 0567", masked.get("bank"));
        assertEquals("138****5678", masked.get("userTel"));
        assertEquals("***", masked.get("password"));
        assertEquals("***", masked.get("salary"));
        @SuppressWarnings("unchecked")
        Map<String, Object> maskedNested = (Map<String, Object>) masked.get("detail");
        assertEquals("138****5678", maskedNested.get("phone"));
        assertEquals("***", maskedNested.get("salary"));
        assertTrue(String.valueOf(maskedNested.get("note")).contains("110101********1234"));
        @SuppressWarnings("unchecked")
        java.util.List<Object> phones = (java.util.List<Object>) masked.get("phones");
        assertEquals("138****5678", phones.get(0));
        assertEquals("139****1111", phones.get(1));
    }
}
