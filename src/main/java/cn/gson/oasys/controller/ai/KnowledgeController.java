package cn.gson.oasys.controller.ai;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import cn.gson.oasys.ai.service.KnowledgeService;

@RestController
@RequestMapping("/api/workspace")
public class KnowledgeController {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private KnowledgeService knowledgeService;

    @GetMapping("/knowledge/docs")
    public Map<String, Object> list(@RequestParam(required = false) String keyword) {
        Map<String, Object> result = new LinkedHashMap<>();
        String kw = keyword == null ? "" : keyword.trim();
        String like = "%" + kw + "%";
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT d.id, d.title, d.category, d.source, d.role_id, r.role_name, d.updated_at, LEFT(d.content, 160) AS preview "
                        + "FROM ai_knowledge_doc d LEFT JOIN aoa_role_ r ON r.role_id = d.role_id "
                        + "WHERE (? = '' OR d.title LIKE ? OR d.content LIKE ? OR d.category LIKE ?) "
                        + "ORDER BY d.updated_at DESC, d.id DESC", kw, like, like, like);
        List<Map<String, Object>> docs = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("title", row.get("title"));
            item.put("category", row.get("category") == null ? "" : row.get("category"));
            item.put("source", row.get("source") == null ? "" : row.get("source"));
            item.put("roleId", toLong(row.get("role_id")));
            item.put("roleName", row.get("role_name") == null ? "" : row.get("role_name"));
            item.put("updatedAt", fmt(row.get("updated_at")));
            item.put("preview", row.get("preview") == null ? "" : row.get("preview"));
            docs.add(item);
        }
        result.put("success", true);
        result.put("docs", docs);
        return result;
    }

    @GetMapping("/knowledge/roles")
    public Map<String, Object> roles() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> roles = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT role_id, role_name FROM aoa_role_ ORDER BY role_id")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("role_id")));
            item.put("name", row.get("role_name"));
            roles.add(item);
        }
        result.put("success", true);
        result.put("roles", roles);
        return result;
    }

    @GetMapping("/knowledge/{id}")
    public Map<String, Object> detail(@PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT d.id, d.title, d.category, d.source, d.role_id, r.role_name, d.content, d.updated_at "
                        + "FROM ai_knowledge_doc d LEFT JOIN aoa_role_ r ON r.role_id = d.role_id WHERE d.id = ?", id);
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "知识文档不存在");
            return result;
        }
        Map<String, Object> row = rows.get(0);
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("id", toLong(row.get("id")));
        doc.put("title", row.get("title"));
        doc.put("category", row.get("category") == null ? "" : row.get("category"));
        doc.put("source", row.get("source") == null ? "" : row.get("source"));
        doc.put("roleId", toLong(row.get("role_id")));
        doc.put("roleName", row.get("role_name") == null ? "" : row.get("role_name"));
        doc.put("content", row.get("content") == null ? "" : row.get("content"));
        doc.put("updatedAt", fmt(row.get("updated_at")));
        result.put("success", true);
        result.put("doc", doc);
        return result;
    }

    @PostMapping("/knowledge")
    public Map<String, Object> create(@RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        String title = optString(body, "title");
        String content = optString(body, "content");
        if (title.isEmpty()) {
            return fail(result, "请填写文档标题");
        }
        if (content.isEmpty()) {
            return fail(result, "请填写文档内容");
        }
        Long roleId = toLong(body == null ? null : body.get("roleId"));
        jdbc.update("INSERT INTO ai_knowledge_doc (title, category, content, source, role_id, updated_at) VALUES (?, ?, ?, ?, ?, NOW())",
                title, optString(body, "category"), content, optString(body, "source"), roleId);
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        result.put("success", true);
        result.put("id", id);
        result.put("message", "已新增知识文档「" + title + "」");
        return result;
    }

    @PutMapping("/knowledge/{id}")
    public Map<String, Object> update(@PathVariable("id") Long id, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM ai_knowledge_doc WHERE id = ?", Integer.class, id);
        if (exists == null || exists == 0) {
            return fail(result, "知识文档不存在");
        }
        String title = optString(body, "title");
        String content = optString(body, "content");
        if (title.isEmpty() || content.isEmpty()) {
            return fail(result, "标题和内容不能为空");
        }
        Long roleId = toLong(body == null ? null : body.get("roleId"));
        jdbc.update("UPDATE ai_knowledge_doc SET title = ?, category = ?, content = ?, source = ?, role_id = ?, updated_at = NOW() WHERE id = ?",
                title, optString(body, "category"), content, optString(body, "source"), roleId, id);
        result.put("success", true);
        result.put("message", "已更新知识文档「" + title + "」");
        return result;
    }

    @DeleteMapping("/knowledge/{id}")
    public Map<String, Object> delete(@PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        int deleted = jdbc.update("DELETE FROM ai_knowledge_doc WHERE id = ?", id);
        result.put("success", deleted > 0);
        result.put("message", deleted > 0 ? "已删除知识文档" : "知识文档不存在");
        return result;
    }

    @PostMapping("/knowledge/search")
    public Map<String, Object> search(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        String query = optString(body, "query");
        if (query.isEmpty()) {
            return fail(result, "请输入检索关键词");
        }
        List<Map<String, Object>> hits = knowledgeService.search(userId, query, 5);
        result.put("success", true);
        result.put("query", query);
        result.put("hits", hits);
        return result;
    }

    private String fmt(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime().format(DT);
        }
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).format(DT);
        }
        if (value instanceof java.util.Date) {
            return new Timestamp(((java.util.Date) value).getTime()).toLocalDateTime().format(DT);
        }
        return String.valueOf(value);
    }

    private String optString(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return "";
        }
        return String.valueOf(body.get(key)).trim();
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

    private Map<String, Object> fail(Map<String, Object> result, String message) {
        result.put("success", false);
        result.put("message", message);
        return result;
    }
}
