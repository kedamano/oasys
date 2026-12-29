package cn.gson.oasys.controller.ai;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import cn.gson.oasys.ai.service.SystemMonitorService;

/**
 * Admin-only runtime monitor endpoint backing the "系统监控" tab in the admin
 * console.
 */
@RestController
@RequestMapping("/api/workspace/admin")
public class SystemMonitorController {

    @Autowired
    private SystemMonitorService monitorService;

    @Autowired
    private JdbcTemplate jdbc;

    @GetMapping("/system-status")
    public Map<String, Object> status(@SessionAttribute("userId") Long userId) {
        if (!isManager(userId)) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        return monitorService.status();
    }

    private boolean isManager(Long userId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT role_id FROM aoa_user WHERE user_id = ?", userId);
            if (rows.isEmpty()) {
                return false;
            }
            Object value = rows.get(0).get("role_id");
            long roleId = value instanceof Number ? ((Number) value).longValue() : Long.parseLong(String.valueOf(value));
            return roleId <= 4L;
        } catch (Exception e) {
            return false;
        }
    }
}
