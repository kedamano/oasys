package cn.gson.oasys.controller.ai;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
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

import cn.gson.oasys.ai.security.PasswordHasher;
import cn.gson.oasys.ai.service.ApiTokenService;
import cn.gson.oasys.ai.service.OperationLogService;
import cn.gson.oasys.ai.service.ToolPermissionService;
import cn.gson.oasys.ai.tool.AiTool;
import cn.gson.oasys.ai.tool.AiToolRegistry;
import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * JSON APIs for profile, address book and the admin console in the new
 * workspace SPA.
 */
@RestController
@RequestMapping("/api/workspace")
public class AdminController {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AiToolRegistry toolRegistry;

    @Autowired
    private ToolPermissionService toolPermissionService;

    @Autowired
    private ApiTokenService apiTokenService;

    @Autowired
    private OperationLogService operationLogService;

    // ------------------------------------------------------------------
    // Profile
    // ------------------------------------------------------------------

    @GetMapping("/profile")
    public Map<String, Object> profile(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT u.user_id AS id, u.user_name AS username, u.real_name AS name, u.eamil AS email, u.user_tel AS phone, "
                        + "u.address, u.sex, u.user_edu AS education, u.user_school AS school, u.user_sign AS sign, "
                        + "u.hire_time AS hireTime, u.holiday, u.is_lock AS locked, d.dept_name AS dept, p.name AS position, "
                        + "r.role_name AS role, u.role_id AS roleId, u.dept_id AS deptId, u.position_id AS positionId, "
                        + "u.father_id AS leaderId, f.real_name AS leader "
                        + "FROM aoa_user u LEFT JOIN aoa_dept d ON d.dept_id = u.dept_id "
                        + "LEFT JOIN aoa_position p ON p.position_id = u.position_id "
                        + "LEFT JOIN aoa_role_ r ON r.role_id = u.role_id "
                        + "LEFT JOIN aoa_user f ON f.user_id = u.father_id WHERE u.user_id = ?", userId);
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "用户不存在");
            return result;
        }
        Map<String, Object> row = rows.get(0);
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", toLong(row.get("id")));
        user.put("username", row.get("username"));
        user.put("name", row.get("name"));
        user.put("email", row.get("email"));
        user.put("phone", row.get("phone"));
        user.put("address", row.get("address"));
        user.put("sex", row.get("sex"));
        user.put("education", row.get("education"));
        user.put("school", row.get("school"));
        user.put("sign", row.get("sign"));
        user.put("hireTime", fmt(row.get("hireTime")));
        user.put("holiday", row.get("holiday"));
        user.put("dept", row.get("dept"));
        user.put("position", row.get("position"));
        user.put("role", row.get("role"));
        user.put("roleId", toLong(row.get("roleId")));
        user.put("leader", row.get("leader"));
        List<Map<String, Object>> logins = new ArrayList<>();
        for (Map<String, Object> login : jdbc.queryForList(
                "SELECT record_id AS id, browser, ip_addr AS ip, login_time AS time FROM aoa_user_login_record "
                        + "WHERE user_id = ? ORDER BY login_time DESC LIMIT 20", userId)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(login.get("id")));
            item.put("browser", login.get("browser"));
            item.put("ip", login.get("ip"));
            item.put("time", fmt(login.get("time")));
            logins.add(item);
        }
        result.put("success", true);
        result.put("user", user);
        result.put("logins", logins);
        return result;
    }

    @PutMapping("/profile")
    public Map<String, Object> updateProfile(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        int updated = jdbc.update(
                "UPDATE aoa_user SET real_name = COALESCE(?, real_name), eamil = ?, user_tel = ?, address = ?, sex = ?, user_sign = ? WHERE user_id = ?",
                blankToNull(body.get("name")), str(body.get("email")), str(body.get("phone")), str(body.get("address")),
                str(body.get("sex")), str(body.get("sign")), userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", updated > 0);
        result.put("message", updated > 0 ? "资料已保存" : "保存失败");
        return result;
    }

    @PostMapping("/profile/password")
    public Map<String, Object> changePassword(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        String oldPassword = str(body.get("oldPassword"));
        String newPassword = str(body.get("newPassword"));
        Map<String, Object> result = new LinkedHashMap<>();
        if (newPassword.length() < 6) {
            result.put("success", false);
            result.put("message", "新密码至少 6 位");
            return result;
        }
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT password FROM aoa_user WHERE user_id = ?", userId);
        if (rows.isEmpty() || !PasswordHasher.matches(oldPassword, String.valueOf(rows.get(0).get("password")))) {
            result.put("success", false);
            result.put("message", "原密码不正确");
            return result;
        }
        jdbc.update("UPDATE aoa_user SET password = ? WHERE user_id = ?", PasswordHasher.hash(newPassword), userId);
        result.put("success", true);
        result.put("message", "密码已修改");
        return result;
    }

    // ------------------------------------------------------------------
    // Admin: users
    // ------------------------------------------------------------------

    @GetMapping("/admin/users")
    public Map<String, Object> adminUsers(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String q) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        String keyword = q == null ? "" : q.trim();
        List<Map<String, Object>> users = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT u.user_id AS id, u.user_name AS username, u.real_name AS name, u.eamil AS email, u.user_tel AS phone, "
                        + "u.is_lock AS locked, u.dept_id AS deptId, d.dept_name AS dept, u.position_id AS positionId, "
                        + "p.name AS position, u.role_id AS roleId, r.role_name AS role, u.father_id AS leaderId, f.real_name AS leader "
                        + "FROM aoa_user u LEFT JOIN aoa_dept d ON d.dept_id = u.dept_id "
                        + "LEFT JOIN aoa_position p ON p.position_id = u.position_id "
                        + "LEFT JOIN aoa_role_ r ON r.role_id = u.role_id "
                        + "LEFT JOIN aoa_user f ON f.user_id = u.father_id "
                        + "WHERE (? = '' OR u.user_name LIKE ? OR u.real_name LIKE ?) ORDER BY u.user_id",
                keyword, "%" + keyword + "%", "%" + keyword + "%")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("username", row.get("username"));
            item.put("name", row.get("name"));
            item.put("email", row.get("email"));
            item.put("phone", row.get("phone"));
            item.put("locked", toInt(row.get("locked")) == 1);
            item.put("deptId", toLong(row.get("deptId")));
            item.put("dept", row.get("dept"));
            item.put("positionId", toLong(row.get("positionId")));
            item.put("position", row.get("position"));
            item.put("roleId", toLong(row.get("roleId")));
            item.put("role", row.get("role"));
            item.put("leaderId", toLong(row.get("leaderId")));
            item.put("leader", row.get("leader"));
            users.add(item);
        }
        result.put("success", true);
        result.put("users", users);
        result.put("depts", options("SELECT dept_id AS id, dept_name AS name FROM aoa_dept ORDER BY dept_id"));
        result.put("positions", options("SELECT position_id AS id, name FROM aoa_position ORDER BY position_id"));
        result.put("roles", options("SELECT role_id AS id, role_name AS name FROM aoa_role_ ORDER BY role_id"));
        return result;
    }

    @PostMapping("/admin/users")
    public Map<String, Object> createUser(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        String username = str(body.get("username"));
        String name = str(body.get("name"));
        String password = str(body.get("password"));
        if (username.isEmpty() || name.isEmpty()) {
            result.put("success", false);
            result.put("message", "账号和姓名不能为空");
            return result;
        }
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM aoa_user WHERE user_name = ?", Integer.class, username);
        if (exists != null && exists > 0) {
            result.put("success", false);
            result.put("message", "账号已存在");
            return result;
        }
        Long id = insert(
                "INSERT INTO aoa_user (user_name, real_name, password, eamil, user_tel, dept_id, position_id, role_id, father_id, "
                        + "sex, hire_time, is_lock, theme_skin, img_path, pinyin) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(), 0, 'blue', 'oasys.jpg', ?)",
                username, name, PasswordHasher.hash(password.isEmpty() ? "123456" : password), str(body.get("email")), str(body.get("phone")),
                toLong(body.get("deptId")), toLong(body.get("positionId")), toLong(body.get("roleId")),
                toLong(body.get("leaderId")), str(body.get("sex")).isEmpty() ? "男" : str(body.get("sex")), username);
        result.put("success", true);
        result.put("id", id);
        result.put("message", "用户已创建");
        operationLogService.record(userId, "用户管理", "创建用户", username + "（" + name + "）",
                "角色ID：" + toLong(body.get("roleId")) + "，部门ID：" + toLong(body.get("deptId")));
        return result;
    }

    @PutMapping("/admin/users/{id}")
    public Map<String, Object> updateUser(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        int updated = jdbc.update(
                "UPDATE aoa_user SET real_name = COALESCE(?, real_name), eamil = ?, user_tel = ?, dept_id = ?, position_id = ?, "
                        + "role_id = ?, father_id = ?, sex = COALESCE(?, sex) WHERE user_id = ?",
                blankToNull(body.get("name")), str(body.get("email")), str(body.get("phone")), toLong(body.get("deptId")),
                toLong(body.get("positionId")), toLong(body.get("roleId")), toLong(body.get("leaderId")),
                blankToNull(body.get("sex")), id);
        result.put("success", updated > 0);
        result.put("message", updated > 0 ? "用户已更新" : "用户不存在");
        if (updated > 0) {
            operationLogService.record(userId, "用户管理", "更新用户", "#" + id,
                    "姓名：" + str(body.get("name")) + "，角色ID：" + toLong(body.get("roleId")));
        }
        return result;
    }

    @PostMapping("/admin/users/{id}/lock")
    public Map<String, Object> lockUser(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        if (id.equals(userId)) {
            result.put("success", false);
            result.put("message", "不能冻结当前登录账号");
            return result;
        }
        boolean locked = Boolean.TRUE.equals(body.get("locked")) || "true".equals(String.valueOf(body.get("locked")));
        int updated = jdbc.update("UPDATE aoa_user SET is_lock = ? WHERE user_id = ?", locked ? 1 : 0, id);
        result.put("success", updated > 0);
        result.put("message", locked ? "账号已冻结" : "账号已解冻");
        if (updated > 0) {
            operationLogService.record(userId, "用户管理", locked ? "冻结账号" : "解冻账号", "#" + id, "");
        }
        return result;
    }

    @DeleteMapping("/admin/users/{id}")
    public Map<String, Object> deleteUser(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        if (id.equals(userId)) {
            result.put("success", false);
            result.put("message", "不能删除当前登录账号");
            return result;
        }
        int deleted = jdbc.update("DELETE FROM aoa_user WHERE user_id = ?", id);
        result.put("success", deleted > 0);
        result.put("message", deleted > 0 ? "用户已删除" : "用户不存在");
        if (deleted > 0) {
            operationLogService.record(userId, "用户管理", "删除用户", "#" + id, "");
        }
        return result;
    }

    // ------------------------------------------------------------------
    // Admin: depts / positions / roles / menus / statuses / types / logs
    // ------------------------------------------------------------------

    @GetMapping("/admin/depts")
    public Map<String, Object> depts(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT d.dept_id AS id, d.dept_name AS name, d.dept_tel AS tel, d.dept_fax AS fax, d.dept_addr AS addr, "
                        + "d.email, u.real_name AS manager, (SELECT COUNT(*) FROM aoa_user x WHERE x.dept_id = d.dept_id) AS members "
                        + "FROM aoa_dept d LEFT JOIN aoa_user u ON u.user_id = d.deptmanager ORDER BY d.dept_id")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("tel", row.get("tel"));
            item.put("fax", row.get("fax"));
            item.put("addr", row.get("addr"));
            item.put("email", row.get("email"));
            item.put("manager", row.get("manager"));
            item.put("members", toInt(row.get("members")));
            rows.add(item);
        }
        result.put("success", true);
        result.put("depts", rows);
        return result;
    }

    @PostMapping("/admin/depts")
    public Map<String, Object> createDept(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        String name = str(body.get("name"));
        if (name.isEmpty()) {
            result.put("success", false);
            result.put("message", "部门名称不能为空");
            return result;
        }
        Long id = insert("INSERT INTO aoa_dept (dept_name, dept_tel, dept_fax, dept_addr, email, deptmanager, start_time) VALUES (?, ?, ?, ?, ?, ?, NOW())",
                name, str(body.get("tel")), str(body.get("fax")), str(body.get("addr")), str(body.get("email")),
                toLong(body.get("managerId")));
        result.put("success", true);
        result.put("id", id);
        operationLogService.record(userId, "部门管理", "创建部门", name, "");
        return result;
    }

    @PutMapping("/admin/depts/{id}")
    public Map<String, Object> updateDept(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        int updated = jdbc.update(
                "UPDATE aoa_dept SET dept_name = COALESCE(?, dept_name), dept_tel = ?, dept_fax = ?, dept_addr = ?, email = ?, deptmanager = ? WHERE dept_id = ?",
                blankToNull(body.get("name")), str(body.get("tel")), str(body.get("fax")), str(body.get("addr")),
                str(body.get("email")), toLong(body.get("managerId")), id);
        result.put("success", updated > 0);
        if (updated > 0) {
            operationLogService.record(userId, "部门管理", "更新部门", "#" + id, str(body.get("name")));
        }
        return result;
    }

    @DeleteMapping("/admin/depts/{id}")
    public Map<String, Object> deleteDept(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        Integer members = jdbc.queryForObject("SELECT COUNT(*) FROM aoa_user WHERE dept_id = ?", Integer.class, id);
        if (members != null && members > 0) {
            result.put("success", false);
            result.put("message", "该部门下还有 " + members + " 名成员，无法删除");
            return result;
        }
        int deleted = jdbc.update("DELETE FROM aoa_dept WHERE dept_id = ?", id);
        result.put("success", deleted > 0);
        if (deleted > 0) {
            operationLogService.record(userId, "部门管理", "删除部门", "#" + id, "");
        }
        return result;
    }

    @GetMapping("/admin/positions")
    public Map<String, Object> positions(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT p.position_id AS id, p.name, p.level, p.describtion AS description, p.deptid AS deptId, d.dept_name AS dept, "
                        + "(SELECT COUNT(*) FROM aoa_user x WHERE x.position_id = p.position_id) AS members "
                        + "FROM aoa_position p LEFT JOIN aoa_dept d ON d.dept_id = p.deptid ORDER BY p.position_id")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("level", row.get("level"));
            item.put("description", row.get("description"));
            item.put("deptId", toLong(row.get("deptId")));
            item.put("dept", row.get("dept"));
            item.put("members", toInt(row.get("members")));
            rows.add(item);
        }
        result.put("success", true);
        result.put("positions", rows);
        result.put("depts", options("SELECT dept_id AS id, dept_name AS name FROM aoa_dept ORDER BY dept_id"));
        return result;
    }

    @PostMapping("/admin/positions")
    public Map<String, Object> createPosition(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        String name = str(body.get("name"));
        if (name.isEmpty()) {
            result.put("success", false);
            result.put("message", "职位名称不能为空");
            return result;
        }
        Long id = insert("INSERT INTO aoa_position (name, level, describtion, deptid) VALUES (?, ?, ?, ?)",
                name, toLong(body.get("level")) == null ? 1L : toLong(body.get("level")), str(body.get("description")),
                toLong(body.get("deptId")));
        result.put("success", true);
        result.put("id", id);
        operationLogService.record(userId, "职位管理", "创建职位", name, "");
        return result;
    }

    @PutMapping("/admin/positions/{id}")
    public Map<String, Object> updatePosition(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        int updated = jdbc.update("UPDATE aoa_position SET name = COALESCE(?, name), level = ?, describtion = ?, deptid = ? WHERE position_id = ?",
                blankToNull(body.get("name")), toLong(body.get("level")), str(body.get("description")),
                toLong(body.get("deptId")), id);
        result.put("success", updated > 0);
        if (updated > 0) {
            operationLogService.record(userId, "职位管理", "更新职位", "#" + id, str(body.get("name")));
        }
        return result;
    }

    @DeleteMapping("/admin/positions/{id}")
    public Map<String, Object> deletePosition(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        Integer members = jdbc.queryForObject("SELECT COUNT(*) FROM aoa_user WHERE position_id = ?", Integer.class, id);
        if (members != null && members > 0) {
            result.put("success", false);
            result.put("message", "该职位下还有 " + members + " 名成员，无法删除");
            return result;
        }
        int deleted = jdbc.update("DELETE FROM aoa_position WHERE position_id = ?", id);
        result.put("success", deleted > 0);
        if (deleted > 0) {
            operationLogService.record(userId, "职位管理", "删除职位", "#" + id, "");
        }
        return result;
    }

    @GetMapping("/admin/roles")
    public Map<String, Object> roles(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT r.role_id AS id, r.role_name AS name, r.role_value AS value, "
                        + "(SELECT COUNT(*) FROM aoa_user x WHERE x.role_id = r.role_id) AS members FROM aoa_role_ r ORDER BY r.role_id")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("value", row.get("value"));
            item.put("members", toInt(row.get("members")));
            rows.add(item);
        }
        result.put("success", true);
        result.put("roles", rows);
        return result;
    }

    @PostMapping("/admin/roles")
    public Map<String, Object> createRole(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        String name = str(body.get("name"));
        if (name.isEmpty()) {
            result.put("success", false);
            result.put("message", "角色名称不能为空");
            return result;
        }
        Long id = insert("INSERT INTO aoa_role_ (role_name, role_value) VALUES (?, ?)", name, toLong(body.get("value")));
        result.put("success", true);
        result.put("id", id);
        operationLogService.record(userId, "角色管理", "创建角色", name, "");
        return result;
    }

    @PutMapping("/admin/roles/{id}")
    public Map<String, Object> updateRole(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        int updated = jdbc.update("UPDATE aoa_role_ SET role_name = COALESCE(?, role_name), role_value = ? WHERE role_id = ?",
                blankToNull(body.get("name")), toLong(body.get("value")), id);
        result.put("success", updated > 0);
        if (updated > 0) {
            operationLogService.record(userId, "角色管理", "更新角色", "#" + id, str(body.get("name")));
        }
        return result;
    }

    @DeleteMapping("/admin/roles/{id}")
    public Map<String, Object> deleteRole(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        Integer members = jdbc.queryForObject("SELECT COUNT(*) FROM aoa_user WHERE role_id = ?", Integer.class, id);
        if (members != null && members > 0) {
            result.put("success", false);
            result.put("message", "该角色下还有 " + members + " 名成员，无法删除");
            return result;
        }
        int deleted = jdbc.update("DELETE FROM aoa_role_ WHERE role_id = ?", id);
        result.put("success", deleted > 0);
        if (deleted > 0) {
            operationLogService.record(userId, "角色管理", "删除角色", "#" + id, "");
        }
        return result;
    }

    @GetMapping("/admin/menus")
    public Map<String, Object> menus(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT menu_id AS id, menu_name AS name, menu_url AS url, menu_icon AS icon, parent_id AS parentId, "
                        + "menu_grade AS grade, is_show AS visible, sort_id AS sort FROM aoa_sys_menu ORDER BY parent_id, sort_id")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("url", row.get("url"));
            item.put("icon", row.get("icon"));
            item.put("parentId", toLong(row.get("parentId")));
            item.put("grade", row.get("grade"));
            item.put("visible", toInt(row.get("visible")) == 1);
            item.put("sort", row.get("sort"));
            rows.add(item);
        }
        result.put("success", true);
        result.put("menus", rows);
        return result;
    }

    @GetMapping("/admin/statuses")
    public Map<String, Object> statuses(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT status_id AS id, status_name AS name, status_model AS model, status_color AS color, sort_value AS sort FROM aoa_status_list ORDER BY status_model, sort_value")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("model", row.get("model"));
            item.put("color", row.get("color"));
            item.put("sort", row.get("sort"));
            rows.add(item);
        }
        result.put("success", true);
        result.put("statuses", rows);
        return result;
    }

    @GetMapping("/admin/types")
    public Map<String, Object> types(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT type_id AS id, type_name AS name, type_model AS model, type_color AS color, sort_value AS sort FROM aoa_type_list ORDER BY type_model, sort_value")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("model", row.get("model"));
            item.put("color", row.get("color"));
            item.put("sort", row.get("sort"));
            rows.add(item);
        }
        result.put("success", true);
        result.put("types", rows);
        return result;
    }

    @GetMapping("/admin/logs")
    public Map<String, Object> logs(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        List<Map<String, Object>> logins = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT r.record_id AS id, u.real_name AS name, u.user_name AS username, r.browser, r.ip_addr AS ip, r.login_time AS time "
                        + "FROM aoa_user_login_record r LEFT JOIN aoa_user u ON u.user_id = r.user_id ORDER BY r.login_time DESC LIMIT 100")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("username", row.get("username"));
            item.put("browser", row.get("browser"));
            item.put("ip", row.get("ip"));
            item.put("time", fmt(row.get("time")));
            logins.add(item);
        }
        List<Map<String, Object>> logs = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT l.log_id AS id, u.real_name AS name, l.title, l.url, l.ip_addr AS ip, l.log_time AS time "
                        + "FROM aoa_user_log l LEFT JOIN aoa_user u ON u.user_id = l.user_id ORDER BY l.log_time DESC LIMIT 100")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("title", row.get("title"));
            item.put("url", row.get("url"));
            item.put("ip", row.get("ip"));
            item.put("time", fmt(row.get("time")));
            logs.add(item);
        }
        result.put("success", true);
        result.put("logins", logins);
        result.put("logs", logs);
        return result;
    }

    // ------------------------------------------------------------------
    // Address book
    // ------------------------------------------------------------------

    @GetMapping("/address")
    public Map<String, Object> address(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String q) {
        String keyword = q == null ? "" : q.trim();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT d.director_id AS id, d.user_name AS name, d.phone_number AS phone, d.email, d.companyname AS company, "
                        + "d.company_number AS companyNumber, d.address, d.sex, d.remark, du.catelog_name AS catalog, "
                        + "du.is_handle AS handle, du.share_user_id AS shareUserId "
                        + "FROM aoa_director_users du JOIN aoa_director d ON d.director_id = du.director_id "
                        + "WHERE (du.user_id = ? OR du.share_user_id = ?) AND (? = '' OR d.user_name LIKE ? OR d.phone_number LIKE ? OR d.companyname LIKE ?) "
                        + "ORDER BY d.user_name",
                userId, userId, keyword, "%" + keyword + "%", "%" + keyword + "%", "%" + keyword + "%");
        List<Map<String, Object>> contacts = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("phone", row.get("phone"));
            item.put("email", row.get("email"));
            item.put("company", row.get("company"));
            item.put("companyNumber", row.get("companyNumber"));
            item.put("address", row.get("address"));
            item.put("sex", row.get("sex"));
            item.put("remark", row.get("remark"));
            item.put("catalog", row.get("catalog"));
            item.put("handle", toInt(row.get("handle")) == 1);
            item.put("shared", toLong(row.get("shareUserId")) != null);
            contacts.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("contacts", contacts);
        return result;
    }

    @PostMapping("/address")
    public Map<String, Object> createAddress(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        String name = str(body.get("name"));
        Map<String, Object> result = new LinkedHashMap<>();
        if (name.isEmpty()) {
            result.put("success", false);
            result.put("message", "姓名不能为空");
            return result;
        }
        Long directorId = insert(
                "INSERT INTO aoa_director (user_name, phone_number, email, companyname, company_number, address, sex, remark, user_id, pinyin) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                name, str(body.get("phone")), str(body.get("email")), str(body.get("company")),
                str(body.get("companyNumber")), str(body.get("address")), str(body.get("sex")).isEmpty() ? "男" : str(body.get("sex")),
                str(body.get("remark")), userId, name);
        jdbc.update("INSERT INTO aoa_director_users (catelog_name, is_handle, director_id, user_id, sharetime) VALUES (?, 0, ?, ?, NOW())",
                str(body.get("catalog")).isEmpty() ? "默认" : str(body.get("catalog")), directorId, userId);
        result.put("success", true);
        result.put("id", directorId);
        return result;
    }

    @DeleteMapping("/address/{id}")
    public Map<String, Object> deleteAddress(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        int deleted = jdbc.update("DELETE FROM aoa_director_users WHERE director_id = ? AND user_id = ?", id, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", deleted > 0);
        return result;
    }

    // ------------------------------------------------------------------
    // Tool permissions
    // ------------------------------------------------------------------

    @GetMapping("/admin/tool-permissions")
    public Map<String, Object> toolPermissions(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        List<Map<String, Object>> tools = new ArrayList<>();
        for (AiTool tool : toolRegistry.all()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", tool.name());
            item.put("label", tool.label());
            item.put("description", tool.description());
            item.put("requiresConfirmation", tool.requiresConfirmation());
            tools.add(item);
        }
        result.put("success", true);
        result.put("roles", toolPermissionService.roles());
        result.put("tools", tools);
        result.put("matrix", toolPermissionService.matrix(toolRegistry.all()));
        return result;
    }

    @PutMapping("/admin/tool-permissions/{roleId}")
    public Map<String, Object> saveToolPermissions(@SessionAttribute("userId") Long userId,
            @PathVariable("roleId") Long roleId, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        List<String> allowed = new ArrayList<>();
        if (body != null && body.get("tools") instanceof List) {
            for (Object tool : (List<?>) body.get("tools")) {
                if (tool != null) {
                    allowed.add(String.valueOf(tool));
                }
            }
        }
        toolPermissionService.save(roleId, allowed, toolRegistry.all());
        result.put("success", true);
        result.put("message", "工具权限已保存");
        operationLogService.record(userId, "工具权限", "保存", "角色 #" + roleId, "允许工具：" + String.join(",", allowed));
        result.put("matrix", toolPermissionService.matrix(toolRegistry.all()));
        return result;
    }

    @DeleteMapping("/admin/tool-permissions/{roleId}")
    public Map<String, Object> resetToolPermissions(@SessionAttribute("userId") Long userId,
            @PathVariable("roleId") Long roleId) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isManager(userId)) {
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        toolPermissionService.reset(roleId);
        result.put("success", true);
        result.put("message", "已恢复该角色的全部工具权限");
        operationLogService.record(userId, "工具权限", "重置", "角色 #" + roleId, "恢复全部工具权限");
        result.put("matrix", toolPermissionService.matrix(toolRegistry.all()));
        return result;
    }

    // ------------------------------------------------------------------
    // Personal access tokens (Open API) & operation audit log
    // ------------------------------------------------------------------

    @GetMapping("/api-tokens")
    public Map<String, Object> apiTokens(@SessionAttribute("userId") Long userId) {
        return apiTokenService.list(userId);
    }

    @PostMapping("/api-tokens")
    public Map<String, Object> createApiToken(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Integer expiresInDays = body == null || body.get("expiresInDays") == null ? null : toInt(body.get("expiresInDays"));
        Map<String, Object> result = apiTokenService.create(userId, str(body == null ? null : body.get("name")),
                str(body == null ? null : body.get("scopes")), expiresInDays);
        if (Boolean.TRUE.equals(result.get("success"))) {
            operationLogService.record(userId, "API 令牌", "创建", str(body == null ? null : body.get("name")),
                    "权限：" + result.get("scopes"));
        }
        return result;
    }

    @DeleteMapping("/api-tokens/{id}")
    public Map<String, Object> revokeApiToken(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        Map<String, Object> result = apiTokenService.revoke(userId, id);
        if (Boolean.TRUE.equals(result.get("success"))) {
            operationLogService.record(userId, "API 令牌", "吊销", "#" + id, "");
        }
        return result;
    }

    @GetMapping("/admin/operation-logs")
    public Map<String, Object> operationLogs(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false, defaultValue = "1") Integer page,
            @RequestParam(required = false, defaultValue = "20") Integer size) {
        if (!isManager(userId)) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", false);
            result.put("message", "无权限访问管理后台");
            return result;
        }
        return operationLogService.list(module, keyword, page == null ? 1 : page, size == null ? 20 : size);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private boolean isManager(Long userId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT role_id FROM aoa_user WHERE user_id = ?", userId);
            if (rows.isEmpty()) {
                return false;
            }
            Long roleId = toLong(rows.get(0).get("role_id"));
            return roleId != null && roleId <= 4L;
        } catch (Exception e) {
            return false;
        }
    }

    private List<Map<String, Object>> options(String sql) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(sql)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            rows.add(item);
        }
        return rows;
    }

    private Long insert(String sql, Object... args) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, keyHolder);
        Number key = keyHolder.getKey();
        return key == null ? null : key.longValue();
    }

    private String fmt(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof java.time.LocalDateTime) {
            return ((java.time.LocalDateTime) value).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        }
        if (value instanceof java.time.LocalDate) {
            return ((java.time.LocalDate) value).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));
        }
        Date date = value instanceof Timestamp ? new Date(((Timestamp) value).getTime())
                : value instanceof Date ? (Date) value : null;
        return date == null ? String.valueOf(value) : OaToolSupport.formatDateTime(date);
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private String blankToNull(Object value) {
        String text = str(value);
        return text.isEmpty() ? null : text;
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            String text = String.valueOf(value).trim();
            return text.isEmpty() ? null : Long.parseLong(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private int toInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof Boolean) {
            return ((Boolean) value) ? 1 : 0;
        }
        return 0;
    }
}
