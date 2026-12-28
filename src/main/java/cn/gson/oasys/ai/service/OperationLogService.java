package cn.gson.oasys.ai.service;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Records sensitive administrative and configuration operations (users,
 * departments, roles, tool permissions, workflow templates, API tokens) so
 * enterprises can audit who changed what and when.
 */
@Service
public class OperationLogService {

    private static final Logger logger = LoggerFactory.getLogger(OperationLogService.class);
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private JdbcTemplate jdbc;

    public void record(Long userId, String module, String action, String target, String detail) {
        try {
            String userName = "";
            if (userId != null) {
                try {
                    List<String> names = jdbc.queryForList("SELECT real_name FROM aoa_user WHERE user_id = ?", String.class, userId);
                    if (!names.isEmpty() && names.get(0) != null) {
                        userName = names.get(0);
                    }
                } catch (Exception ignored) {
                    // user lookup is best effort
                }
            }
            jdbc.update("INSERT INTO ai_operation_log (user_id, user_name, module, action, target, detail, ip, created_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, NOW())",
                    userId, abbreviate(userName, 80), abbreviate(module, 40), abbreviate(action, 40),
                    abbreviate(target, 200), abbreviate(detail, 500), abbreviate(clientIp(), 64));
        } catch (Exception e) {
            logger.warn("Failed to record operation log: {}", e.getMessage());
        }
    }

    public Map<String, Object> list(String module, String keyword, int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (module != null && !module.trim().isEmpty()) {
            where.append(" AND module = ?");
            args.add(module.trim());
        }
        if (keyword != null && !keyword.trim().isEmpty()) {
            where.append(" AND (user_name LIKE ? OR action LIKE ? OR target LIKE ? OR detail LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM ai_operation_log" + where, Long.class, args.toArray());
        List<Map<String, Object>> items = new ArrayList<>();
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(safeSize);
        pageArgs.add((safePage - 1) * safeSize);
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT id, user_id, user_name, module, action, target, detail, ip, created_at FROM ai_operation_log"
                        + where + " ORDER BY id DESC LIMIT ? OFFSET ?",
                pageArgs.toArray())) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("userId", toLong(row.get("user_id")));
            item.put("userName", row.get("user_name") == null ? "" : row.get("user_name"));
            item.put("module", row.get("module") == null ? "" : row.get("module"));
            item.put("action", row.get("action") == null ? "" : row.get("action"));
            item.put("target", row.get("target") == null ? "" : row.get("target"));
            item.put("detail", row.get("detail") == null ? "" : row.get("detail"));
            item.put("ip", row.get("ip") == null ? "" : row.get("ip"));
            item.put("createdAt", fmt(row.get("created_at")));
            items.add(item);
        }
        List<String> modules = new ArrayList<>();
        try {
            modules = jdbc.queryForList("SELECT DISTINCT module FROM ai_operation_log ORDER BY module", String.class);
        } catch (Exception ignored) {
            // keep empty module list
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("items", items);
        result.put("total", total == null ? 0L : total);
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("modules", modules);
        return result;
    }

    private String clientIp() {
        try {
            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes == null) {
                return "";
            }
            HttpServletRequest request = attributes.getRequest();
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.trim().isEmpty()) {
                return forwarded.split(",")[0].trim();
            }
            String realIp = request.getHeader("X-Real-IP");
            if (realIp != null && !realIp.trim().isEmpty()) {
                return realIp.trim();
            }
            return request.getRemoteAddr() == null ? "" : request.getRemoteAddr();
        } catch (Exception e) {
            return "";
        }
    }

    private String abbreviate(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        return text.length() <= max ? text : text.substring(0, max);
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
        return String.valueOf(value);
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
}
