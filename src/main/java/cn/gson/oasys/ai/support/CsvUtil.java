package cn.gson.oasys.ai.support;

import java.util.List;

/**
 * CSV rendering helpers for workspace exports: RFC 4180 quoting, spreadsheet
 * formula neutralisation and a UTF-8 BOM so Excel opens Chinese text correctly.
 */
public final class CsvUtil {

    private static final char BOM = '\uFEFF';

    private CsvUtil() {
    }

    public static String cell(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value);
        if (text.isEmpty()) {
            return "";
        }
        char first = text.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t') {
            return "'" + text;
        }
        return text;
    }

    public static String escape(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String text = value.replace("\r\n", "\n").replace('\r', '\n');
        boolean needsQuote = text.indexOf(',') >= 0 || text.indexOf('"') >= 0 || text.indexOf('\n') >= 0
                || text.indexOf(';') >= 0 || text.startsWith(" ") || text.endsWith(" ");
        if (!needsQuote) {
            return text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    public static String row(List<String> cells) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escape(cells.get(i)));
        }
        return sb.append("\r\n").toString();
    }

    public static String document(List<String> headers, List<List<String>> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(BOM);
        sb.append(row(headers));
        if (rows != null) {
            for (List<String> cells : rows) {
                sb.append(row(cells));
            }
        }
        return sb.toString();
    }
}
