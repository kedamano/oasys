package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Masks sensitive personal data (ID card numbers, bank cards, phone numbers,
 * salary and passwords) before it reaches the LLM context or audit records.
 */
public final class SensitiveMasker {

    private static final Pattern ID_CARD = Pattern.compile("(?<!\\d)([1-9]\\d{5})\\d{8}(\\d{3}[\\dXx])(?!\\d)");
    private static final Pattern BANK_CARD = Pattern.compile("(?<!\\d)\\d{12,15}(\\d{4})(?!\\d)");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");

    private static final Set<String> SECRET_KEYS = new HashSet<>(Arrays.asList("salary", "password", "passwd", "pwd"));
    private static final Set<String> SENSITIVE_KEYS = new HashSet<>(Arrays.asList(
            "idcard", "id_card", "useridcard", "user_idcard", "idcardno", "id_card_no",
            "bank", "bankcard", "bank_card", "bankno", "bank_no",
            "phone", "usertel", "user_tel", "tel", "mobile", "telephone"));

    private SensitiveMasker() {
    }

    public static String maskIdCard(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.matches("[1-9]\\d{5}\\d{8}\\d{3}[\\dXx]")) {
            return trimmed.substring(0, 6) + "********" + trimmed.substring(trimmed.length() - 4);
        }
        return maskText(value);
    }

    public static String maskBankCard(String value) {
        if (value == null) {
            return null;
        }
        String digits = value.replaceAll("[\\s-]", "");
        if (digits.matches("\\d{16,19}")) {
            return "**** **** **** " + digits.substring(digits.length() - 4);
        }
        return maskText(value);
    }

    public static String maskPhone(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.matches("1[3-9]\\d{9}")) {
            return trimmed.substring(0, 3) + "****" + trimmed.substring(7);
        }
        return maskText(value);
    }

    public static String maskText(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String s = replace(ID_CARD, text, m -> m.group(1) + "********" + m.group(2));
        s = replace(BANK_CARD, s, m -> "**** **** **** " + m.group(1));
        s = replace(PHONE, s, m -> m.group(1) + "****" + m.group(2));
        return s;
    }

    public static Object maskValue(String key, Object value) {
        if (value == null) {
            return null;
        }
        String k = key == null ? "" : key.toLowerCase();
        if (SECRET_KEYS.contains(k)) {
            return "***";
        }
        if (value instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = (Map<String, Object>) value;
            return maskMap(map);
        }
        if (value instanceof List) {
            List<Object> list = new ArrayList<>();
            for (Object item : (List<?>) value) {
                if (item instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> map = (Map<String, Object>) item;
                    list.add(maskMap(map));
                } else if (item instanceof String) {
                    list.add(maskText((String) item));
                } else {
                    list.add(item);
                }
            }
            return list;
        }
        if (value instanceof String) {
            String s = (String) value;
            if (SENSITIVE_KEYS.contains(k)) {
                if (k.contains("bank")) {
                    return maskBankCard(s);
                }
                if (k.contains("idcard") || k.contains("id_card")) {
                    return maskIdCard(s);
                }
                return maskPhone(s);
            }
            return maskText(s);
        }
        return value;
    }

    public static Map<String, Object> maskMap(Map<String, Object> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (source == null) {
            return result;
        }
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            result.put(entry.getKey(), maskValue(entry.getKey(), entry.getValue()));
        }
        return result;
    }

    private static String replace(Pattern pattern, String text, Function<Matcher, String> replacer) {
        Matcher matcher = pattern.matcher(text);
        StringBuffer sb = new StringBuffer();
        while (matcher.find()) {
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacer.apply(matcher)));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }
}
