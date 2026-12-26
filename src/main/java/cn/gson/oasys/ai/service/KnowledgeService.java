package cn.gson.oasys.ai.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * Lightweight retrieval over the company knowledge base and the user's notices.
 * Uses keyword/bigram scoring so it works without an external vector store.
 */
@Service
public class KnowledgeService {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    public List<Map<String, Object>> search(Long userId, String query, int limit) {
        if (query == null || query.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> docs = new ArrayList<>();
        Long userRoleId = userRoleId(userId);
        for (Map<String, Object> row : jdbcTemplate.queryForList(
                "SELECT id, title, category, content, source, role_id FROM ai_knowledge_doc")) {
            Object docRole = row.get("role_id");
            if (docRole != null && userRoleId != null && !userRoleId.equals(toLong(docRole))) {
                continue;
            }
            docs.add(OaToolSupport.map(
                    "id", "doc-" + row.get("id"),
                    "title", String.valueOf(row.getOrDefault("title", "")),
                    "category", String.valueOf(row.getOrDefault("category", "制度")),
                    "source", String.valueOf(row.getOrDefault("source", "知识库")),
                    "content", String.valueOf(row.getOrDefault("content", ""))));
        }
        String noticeSql = "SELECT n.notice_id, n.title, n.content FROM aoa_notice_list n "
                + "JOIN aoa_notice_user_relation u ON n.notice_id = u.relatin_notice_id WHERE u.relatin_user_id = ?";
        for (Map<String, Object> row : jdbcTemplate.queryForList(noticeSql, userId)) {
            docs.add(OaToolSupport.map(
                    "id", "notice-" + row.get("notice_id"),
                    "title", String.valueOf(row.getOrDefault("title", "")),
                    "category", "通知公告",
                    "source", "通知公告",
                    "content", String.valueOf(row.getOrDefault("content", ""))));
        }

        List<String> terms = tokenize(query);
        List<Map<String, Object>> matches = new ArrayList<>();
        for (Map<String, Object> doc : docs) {
            String title = String.valueOf(doc.get("title"));
            String content = String.valueOf(doc.get("content"));
            String category = String.valueOf(doc.get("category"));
            int score = 0;
            if (!query.trim().isEmpty() && title.contains(query.trim())) {
                score += 5;
            }
            for (String term : terms) {
                if (title.contains(term)) {
                    score += 3;
                }
                if (category.contains(term)) {
                    score += 1;
                }
                if (content.contains(term)) {
                    score += 1;
                }
            }
            if (score <= 0) {
                continue;
            }
            Map<String, Object> match = OaToolSupport.map(
                    "id", doc.get("id"),
                    "title", title,
                    "category", category,
                    "source", doc.get("source"),
                    "snippet", snippet(content, terms, 160),
                    "score", score);
            matches.add(match);
        }
        matches.sort(Comparator.comparingInt((Map<String, Object> m) -> (Integer) m.get("score")).reversed());
        if (matches.size() > limit) {
            return new ArrayList<>(matches.subList(0, limit));
        }
        return matches;
    }

    private Long userRoleId(Long userId) {
        if (userId == null) {
            return null;
        }
        try {
            return jdbcTemplate.queryForObject("SELECT role_id FROM aoa_user WHERE user_id = ?", Long.class, userId);
        } catch (Exception e) {
            return null;
        }
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private List<String> tokenize(String query) {
        String cleaned = query.replaceAll("[\\p{Punct}\\s，。、；：？！“”‘’（）【】《》]+", " ").trim();
        Set<String> terms = new LinkedHashSet<>();
        for (String part : cleaned.split("\\s+")) {
            if (part.isEmpty()) {
                continue;
            }
            if (part.matches(".*[\\u4e00-\\u9fa5].*")) {
                if (part.length() <= 8) {
                    terms.add(part);
                }
                for (int i = 0; i + 1 < part.length(); i++) {
                    String bigram = part.substring(i, i + 2);
                    if (bigram.matches(".*[\\u4e00-\\u9fa5].*")) {
                        terms.add(bigram);
                    }
                }
            } else if (part.length() >= 2) {
                terms.add(part.toLowerCase());
            }
        }
        return new ArrayList<>(terms);
    }

    private String snippet(String content, List<String> terms, int maxLength) {
        if (content == null || content.isEmpty()) {
            return "";
        }
        int index = -1;
        for (String term : terms) {
            int i = content.indexOf(term);
            if (i >= 0 && (index < 0 || i < index)) {
                index = i;
            }
        }
        int start = index < 0 ? 0 : Math.max(0, index - 40);
        int end = Math.min(content.length(), start + maxLength);
        String text = content.substring(start, end).replace('\n', ' ').trim();
        if (start > 0) {
            text = "..." + text;
        }
        if (end < content.length()) {
            text = text + "...";
        }
        return text;
    }
}
