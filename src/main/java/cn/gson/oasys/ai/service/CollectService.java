package cn.gson.oasys.ai.service;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Industry information collection: fetches RSS/Atom feeds from configured
 * sources, stores new items and pushes selected items to in-app notices.
 */
@Service
public class CollectService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern ITEM = Pattern.compile("<item[^>]*>(.*?)</item>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern ENTRY = Pattern.compile("<entry[^>]*>(.*?)</entry>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    @Autowired
    private JdbcTemplate jdbc;

    public List<Map<String, Object>> sources() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT s.id, s.name, s.url, s.category, s.enabled, s.last_fetch_at, s.last_status, s.created_at, "
                        + "(SELECT COUNT(*) FROM ai_collect_item i WHERE i.source_id = s.id) AS item_count "
                        + "FROM ai_collect_source s ORDER BY s.id");
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("url", row.get("url"));
            item.put("category", row.get("category") == null ? "" : row.get("category"));
            item.put("enabled", toInt(row.get("enabled")) == 1);
            item.put("lastFetchAt", fmt(row.get("last_fetch_at")));
            item.put("lastStatus", row.get("last_status") == null ? "" : row.get("last_status"));
            item.put("itemCount", toInt(row.get("item_count")));
            item.put("createdAt", fmt(row.get("created_at")));
            list.add(item);
        }
        return list;
    }

    public Map<String, Object> createSource(String name, String url, String category) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (name == null || name.trim().isEmpty() || url == null || !url.trim().matches("https?://.+")) {
            result.put("success", false);
            result.put("message", "请填写采集源名称与 http(s) 开头的 RSS/Atom 地址");
            return result;
        }
        jdbc.update("INSERT INTO ai_collect_source (name, url, category, enabled, created_at) VALUES (?, ?, ?, 1, NOW())",
                name.trim(), url.trim(), category == null || category.trim().isEmpty() ? "行业资讯" : category.trim());
        result.put("success", true);
        result.put("sources", sources());
        return result;
    }

    public Map<String, Object> deleteSource(Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        jdbc.update("DELETE FROM ai_collect_item WHERE source_id = ?", id);
        jdbc.update("DELETE FROM ai_collect_source WHERE id = ?", id);
        result.put("success", true);
        result.put("sources", sources());
        return result;
    }

    public Map<String, Object> fetchSource(Long sourceId) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, name, url, category, enabled FROM ai_collect_source WHERE id = ?", sourceId);
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "采集源不存在");
            return result;
        }
        Map<String, Object> source = rows.get(0);
        String url = String.valueOf(source.get("url"));
        String status;
        int fetched = 0;
        int inserted = 0;
        try {
            String body = httpGet(url);
            List<Map<String, String>> entries = parseFeed(body);
            fetched = entries.size();
            for (Map<String, String> entry : entries) {
                String title = truncate(entry.get("title"), 280);
                String link = truncate(entry.get("link"), 480);
                if (title.isEmpty()) {
                    continue;
                }
                if (link.isEmpty()) {
                    link = url;
                }
                String summary = truncate(entry.get("summary"), 900);
                String published = truncate(entry.get("published"), 60);
                inserted += jdbc.update(
                        "INSERT IGNORE INTO ai_collect_item (source_id, title, link, summary, published_at, pushed, created_at) VALUES (?, ?, ?, ?, ?, 0, NOW())",
                        sourceId, title, link, summary, published);
            }
            status = "成功：抓取 " + fetched + " 条，新增 " + inserted + " 条";
            result.put("success", true);
        } catch (Exception e) {
            status = "失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            result.put("success", false);
            result.put("message", status);
        }
        if (status.length() > 190) {
            status = status.substring(0, 190);
        }
        jdbc.update("UPDATE ai_collect_source SET last_fetch_at = NOW(), last_status = ? WHERE id = ?", status, sourceId);
        result.put("fetched", fetched);
        result.put("inserted", inserted);
        result.put("status", status);
        result.put("sources", sources());
        return result;
    }

    public Map<String, Object> fetchAll() {
        Map<String, Object> result = new LinkedHashMap<>();
        int totalInserted = 0;
        int totalFetched = 0;
        List<Map<String, Object>> details = new ArrayList<>();
        for (Map<String, Object> source : jdbc.queryForList("SELECT id, name FROM ai_collect_source WHERE enabled = 1 ORDER BY id")) {
            Map<String, Object> r = fetchSource(toLong(source.get("id")));
            totalInserted += toInt(r.get("inserted"));
            totalFetched += toInt(r.get("fetched"));
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("sourceId", source.get("id"));
            d.put("name", source.get("name"));
            d.put("success", r.get("success"));
            d.put("status", r.get("status"));
            details.add(d);
        }
        result.put("success", true);
        result.put("fetched", totalFetched);
        result.put("inserted", totalInserted);
        result.put("details", details);
        result.put("sources", sources());
        return result;
    }

    @Scheduled(cron = "${ai.collect.cron:0 30 8 * * *}")
    public void scheduledFetch() {
        long start = System.currentTimeMillis();
        try {
            Map<String, Object> result = fetchAll();
            Object fetched = result == null ? null : result.get("fetched");
            Object inserted = result == null ? null : result.get("inserted");
            JobRuns.mark("智能采集", true, "抓取 " + (fetched == null ? 0 : fetched) + " 条，新增 " + (inserted == null ? 0 : inserted) + " 条",
                    System.currentTimeMillis() - start);
        } catch (Exception e) {
            JobRuns.mark("智能采集", false, e.getMessage(), System.currentTimeMillis() - start);
            // scheduled fetch must never break the scheduler
        }
    }

    public List<Map<String, Object>> items(String keyword, Long sourceId) {
        String kw = keyword == null ? "" : keyword.trim();
        String like = "%" + kw + "%";
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT i.id, i.source_id, i.title, i.link, i.summary, i.published_at, i.pushed, i.created_at, s.name AS source_name, s.category "
                        + "FROM ai_collect_item i LEFT JOIN ai_collect_source s ON s.id = i.source_id "
                        + "WHERE (? = '' OR i.title LIKE ? OR i.summary LIKE ?) AND (? IS NULL OR i.source_id = ?) "
                        + "ORDER BY i.id DESC LIMIT 200", kw, like, like, sourceId, sourceId);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("sourceId", toLong(row.get("source_id")));
            item.put("sourceName", row.get("source_name") == null ? "" : row.get("source_name"));
            item.put("category", row.get("category") == null ? "" : row.get("category"));
            item.put("title", row.get("title"));
            item.put("link", row.get("link") == null ? "" : row.get("link"));
            item.put("summary", row.get("summary") == null ? "" : row.get("summary"));
            item.put("publishedAt", row.get("published_at") == null ? "" : row.get("published_at"));
            item.put("pushed", toInt(row.get("pushed")) == 1);
            item.put("createdAt", fmt(row.get("created_at")));
            list.add(item);
        }
        return list;
    }

    public Map<String, Object> pushItem(Long itemId) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, title, link, summary FROM ai_collect_item WHERE id = ?", itemId);
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "资讯不存在");
            return result;
        }
        Map<String, Object> item = rows.get(0);
        String title = "资讯推送：" + truncate(String.valueOf(item.get("title")), 80);
        String content = (item.get("summary") == null ? "" : String.valueOf(item.get("summary")))
                + (item.get("link") == null ? "" : "\n原文链接：" + item.get("link"));
        List<Long> userIds = jdbc.queryForList("SELECT user_id FROM aoa_user ORDER BY user_id", Long.class);
        int pushed = 0;
        for (Long uid : userIds) {
            jdbc.update("INSERT INTO aoa_notice_list (title, content, modify_time, notice_time, status_id, type_id, user_id, is_top) "
                    + "VALUES (?, ?, NOW(), NOW(), 14, 10, ?, 0)", title, content, uid);
            Long noticeId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            jdbc.update("INSERT INTO aoa_notice_user_relation (relatin_notice_id, relatin_user_id, is_read) VALUES (?, ?, 0)",
                    noticeId, uid);
            pushed++;
        }
        jdbc.update("UPDATE ai_collect_item SET pushed = 1 WHERE id = ?", itemId);
        result.put("success", true);
        result.put("pushed", pushed);
        result.put("message", "已推送到 " + pushed + " 位用户的通知");
        return result;
    }

    private String httpGet(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(12000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; OASYS-Collector/1.0)");
        conn.setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*");
        int code = conn.getResponseCode();
        if (code >= 400) {
            throw new IllegalStateException("HTTP " + code);
        }
        String charset = "UTF-8";
        String contentType = conn.getContentType();
        if (contentType != null) {
            Matcher m = Pattern.compile("charset=([\\w-]+)", Pattern.CASE_INSENSITIVE).matcher(contentType);
            if (m.find()) {
                charset = m.group(1);
            }
        }
        StringBuilder sb = new StringBuilder();
        try (InputStream in = conn.getInputStream();
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, charset))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
                if (sb.length() > 2_000_000) {
                    break;
                }
            }
        } finally {
            conn.disconnect();
        }
        return sb.toString();
    }

    private List<Map<String, String>> parseFeed(String body) {
        List<Map<String, String>> entries = new ArrayList<>();
        Matcher m = ITEM.matcher(body);
        boolean rss = m.find();
        if (rss) {
            collectEntries(m, entries, true);
        } else {
            Matcher e = ENTRY.matcher(body);
            collectEntries(e, entries, false);
        }
        return entries;
    }

    private void collectEntries(Matcher matcher, List<Map<String, String>> entries, boolean rss) {
        do {
            String block = matcher.group(1);
            Map<String, String> entry = new LinkedHashMap<>();
            entry.put("title", clean(tag(block, "title")));
            String link = tag(block, "link");
            if (link == null || link.trim().isEmpty() || link.contains("<")) {
                Matcher href = Pattern.compile("<link[^>]*href=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(block);
                link = href.find() ? href.group(1) : "";
            }
            entry.put("link", clean(link));
            String summary = tag(block, "description");
            if (summary == null || summary.trim().isEmpty()) {
                summary = tag(block, "summary");
            }
            if (summary == null || summary.trim().isEmpty()) {
                summary = tag(block, "content");
            }
            entry.put("summary", clean(summary));
            String published = tag(block, "pubDate");
            if (published == null || published.trim().isEmpty()) {
                published = tag(block, "published");
            }
            if (published == null || published.trim().isEmpty()) {
                published = tag(block, "updated");
            }
            entry.put("published", clean(published));
            entries.add(entry);
            if (entries.size() >= 50) {
                break;
            }
        } while (matcher.find());
    }

    private static String tag(String block, String name) {
        Matcher m = Pattern.compile("<" + name + "[^>]*>(.*?)</" + name + ">", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(block);
        return m.find() ? m.group(1) : "";
    }

    private static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.replaceAll("(?s)<!\\[CDATA\\[(.*?)]]>", "$1");
        s = decodeEntities(s);
        s = s.replaceAll("(?s)<[^>]+>", " ");
        s = decodeEntities(s);
        s = s.replaceAll("\\s+", " ").trim();
        return s;
    }

    private static String decodeEntities(String text) {
        return text.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#34;", "\"").replace("&#39;", "'").replace("&#x27;", "'")
                .replace("&apos;", "'").replace("&amp;", "&");
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        String s = value.trim();
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String fmt(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) value).toLocalDateTime().format(DT);
        }
        if (value instanceof java.time.LocalDateTime) {
            return ((java.time.LocalDateTime) value).format(DT);
        }
        if (value instanceof java.util.Date) {
            return new java.sql.Timestamp(((java.util.Date) value).getTime()).toLocalDateTime().format(DT);
        }
        return String.valueOf(value);
    }

    private static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }

    private static int toInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception e) {
            return 0;
        }
    }
}
