package cn.gson.oasys.ai.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import cn.gson.oasys.ai.tool.AiTool;

/**
 * Role-based tool permissions for the AI agent. A role without any rows in
 * ai_role_tool keeps full access; once an admin saves a configuration for a
 * role, only the allowed tools are exposed to the model and executable.
 */
@Service
public class ToolPermissionService {

    @Autowired
    private JdbcTemplate jdbc;

    /** Returns the allowed tool names, or null when the role is unrestricted. */
    public Set<String> allowedTools(Long roleId) {
        if (roleId == null) {
            return null;
        }
        try {
            Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM ai_role_tool WHERE role_id = ?", Integer.class, roleId);
            if (total == null || total == 0) {
                return null;
            }
            return new LinkedHashSet<>(
                    jdbc.queryForList("SELECT tool_name FROM ai_role_tool WHERE role_id = ? AND allowed = 1", String.class, roleId));
        } catch (Exception e) {
            return null;
        }
    }

    public boolean isAllowed(Long roleId, String toolName) {
        if (roleId == null || toolName == null) {
            return true;
        }
        Set<String> allowed = allowedTools(roleId);
        return allowed == null || allowed.contains(toolName);
    }

    public List<Map<String, Object>> roles() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT r.role_id AS id, r.role_name AS name, (SELECT COUNT(*) FROM aoa_user u WHERE u.role_id = r.role_id) AS members "
                        + "FROM aoa_role_ r ORDER BY r.role_id")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("members", toLong(row.get("members")));
            rows.add(item);
        }
        return rows;
    }

    public Map<String, Object> matrix(List<AiTool> tools) {
        Map<String, Object> matrix = new LinkedHashMap<>();
        for (Map<String, Object> role : roles()) {
            Long roleId = (Long) role.get("id");
            Set<String> allowed = allowedTools(roleId);
            Map<String, Object> row = new LinkedHashMap<>();
            for (AiTool tool : tools) {
                row.put(tool.name(), allowed == null || allowed.contains(tool.name()));
            }
            matrix.put(String.valueOf(roleId), row);
        }
        return matrix;
    }

    public void save(Long roleId, List<String> allowedTools, List<AiTool> tools) {
        Set<String> allowed = new HashSet<>(allowedTools == null ? Collections.emptyList() : allowedTools);
        jdbc.update("DELETE FROM ai_role_tool WHERE role_id = ?", roleId);
        for (AiTool tool : tools) {
            jdbc.update("INSERT INTO ai_role_tool (role_id, tool_name, allowed, updated_at) VALUES (?, ?, ?, NOW())",
                    roleId, tool.name(), allowed.contains(tool.name()) ? 1 : 0);
        }
    }

    public void reset(Long roleId) {
        jdbc.update("DELETE FROM ai_role_tool WHERE role_id = ?", roleId);
    }

    private Long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return null;
    }
}
