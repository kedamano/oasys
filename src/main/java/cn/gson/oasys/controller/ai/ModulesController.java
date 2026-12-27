package cn.gson.oasys.controller.ai;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
import org.springframework.web.multipart.MultipartFile;

import cn.gson.oasys.ai.service.MailAssistantService;
import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * JSON APIs for the migrated legacy modules (mail, files, notes, discuss,
 * plans, flows) consumed by the new workspace SPA.
 */
@RestController
@RequestMapping("/api/workspace")
public class ModulesController {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MailAssistantService mailAssistantService;

    @Value("${app.file.root:./uploads}")
    private String fileRoot;

    // ------------------------------------------------------------------
    // Mail
    // ------------------------------------------------------------------

    @GetMapping("/mail")
    public Map<String, Object> mail(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false, defaultValue = "inbox") String folder,
            @RequestParam(required = false) String q) {
        String keyword = q == null ? "" : q.trim();
        String like = "%" + keyword + "%";
        List<Map<String, Object>> rows;
        switch (folder) {
            case "sent":
                rows = jdbc.queryForList(
                        "SELECT m.mail_id AS id, m.mail_title AS title, m.mail_content AS content, "
                                + "m.mail_create_time AS time, m.in_receiver AS receiver, u.real_name AS sender, "
                                + "1 AS readFlag, m.mail_star AS starFlag FROM aoa_in_mail_list m "
                                + "LEFT JOIN aoa_user u ON u.user_id = m.mail_in_push_user_id "
                                + "WHERE m.mail_in_push_user_id = ? AND m.mail_push = 1 AND m.mail_del = 0 "
                                + "AND (? = '' OR m.mail_title LIKE ?) ORDER BY m.mail_create_time DESC LIMIT 100",
                        userId, keyword, like);
                break;
            case "draft":
                rows = jdbc.queryForList(
                        "SELECT m.mail_id AS id, m.mail_title AS title, m.mail_content AS content, "
                                + "m.mail_create_time AS time, m.in_receiver AS receiver, u.real_name AS sender, "
                                + "1 AS readFlag, m.mail_star AS starFlag FROM aoa_in_mail_list m "
                                + "LEFT JOIN aoa_user u ON u.user_id = m.mail_in_push_user_id "
                                + "WHERE m.mail_in_push_user_id = ? AND m.mail_push = 0 AND m.mail_del = 0 "
                                + "AND (? = '' OR m.mail_title LIKE ?) ORDER BY m.mail_create_time DESC LIMIT 100",
                        userId, keyword, like);
                break;
            case "trash":
                rows = jdbc.queryForList(
                        "SELECT m.mail_id AS id, m.mail_title AS title, m.mail_content AS content, "
                                + "m.mail_create_time AS time, m.in_receiver AS receiver, u.real_name AS sender, "
                                + "1 AS readFlag, r.is_star AS starFlag, 'inbox' AS folder FROM aoa_mail_reciver r "
                                + "JOIN aoa_in_mail_list m ON m.mail_id = r.mail_id "
                                + "LEFT JOIN aoa_user u ON u.user_id = m.mail_in_push_user_id "
                                + "WHERE r.mail_reciver_id = ? AND r.is_del = 1 "
                                + "UNION ALL "
                                + "SELECT m.mail_id AS id, m.mail_title AS title, m.mail_content AS content, "
                                + "m.mail_create_time AS time, m.in_receiver AS receiver, u.real_name AS sender, "
                                + "1 AS readFlag, m.mail_star AS starFlag, 'sent' AS folder FROM aoa_in_mail_list m "
                                + "LEFT JOIN aoa_user u ON u.user_id = m.mail_in_push_user_id "
                                + "WHERE m.mail_in_push_user_id = ? AND m.mail_del = 1 "
                                + "ORDER BY time DESC LIMIT 100",
                        userId, userId);
                break;
            case "star":
                rows = jdbc.queryForList(
                        "SELECT m.mail_id AS id, m.mail_title AS title, m.mail_content AS content, "
                                + "m.mail_create_time AS time, m.in_receiver AS receiver, u.real_name AS sender, "
                                + "r.is_read AS readFlag, r.is_star AS starFlag, 'inbox' AS folder FROM aoa_mail_reciver r "
                                + "JOIN aoa_in_mail_list m ON m.mail_id = r.mail_id "
                                + "LEFT JOIN aoa_user u ON u.user_id = m.mail_in_push_user_id "
                                + "WHERE r.mail_reciver_id = ? AND r.is_del = 0 AND r.is_star = 1 "
                                + "UNION ALL "
                                + "SELECT m.mail_id AS id, m.mail_title AS title, m.mail_content AS content, "
                                + "m.mail_create_time AS time, m.in_receiver AS receiver, u.real_name AS sender, "
                                + "1 AS readFlag, m.mail_star AS starFlag, 'sent' AS folder FROM aoa_in_mail_list m "
                                + "LEFT JOIN aoa_user u ON u.user_id = m.mail_in_push_user_id "
                                + "WHERE m.mail_in_push_user_id = ? AND m.mail_del = 0 AND m.mail_star = 1 "
                                + "ORDER BY time DESC LIMIT 100",
                        userId, userId);
                break;
            default:
                rows = jdbc.queryForList(
                        "SELECT m.mail_id AS id, m.mail_title AS title, m.mail_content AS content, "
                                + "m.mail_create_time AS time, m.in_receiver AS receiver, u.real_name AS sender, "
                                + "r.is_read AS readFlag, r.is_star AS starFlag, 'inbox' AS folder FROM aoa_mail_reciver r "
                                + "JOIN aoa_in_mail_list m ON m.mail_id = r.mail_id "
                                + "LEFT JOIN aoa_user u ON u.user_id = m.mail_in_push_user_id "
                                + "WHERE r.mail_reciver_id = ? AND r.is_del = 0 AND m.mail_del = 0 "
                                + "AND (? = '' OR m.mail_title LIKE ?) ORDER BY m.mail_create_time DESC LIMIT 100",
                        userId, keyword, like);
                break;
        }
        List<Map<String, Object>> mails = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("title", row.get("title"));
            String content = row.get("content") == null ? "" : String.valueOf(row.get("content"));
            item.put("preview", content.length() > 90 ? content.substring(0, 90) + "..." : content);
            item.put("sender", row.get("sender") == null ? "系统" : row.get("sender"));
            item.put("receiver", row.get("receiver"));
            item.put("time", fmt(row.get("time")));
            item.put("read", toInt(row.get("readFlag")) == 1);
            item.put("star", toInt(row.get("starFlag")) == 1);
            item.put("folder", row.get("folder") == null ? folder : row.get("folder"));
            mails.add(item);
        }
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("inbox", count("SELECT COUNT(*) FROM aoa_mail_reciver r JOIN aoa_in_mail_list m ON m.mail_id = r.mail_id WHERE r.mail_reciver_id = ? AND r.is_del = 0 AND m.mail_del = 0", userId));
        counts.put("unread", count("SELECT COUNT(*) FROM aoa_mail_reciver r JOIN aoa_in_mail_list m ON m.mail_id = r.mail_id WHERE r.mail_reciver_id = ? AND r.is_del = 0 AND m.mail_del = 0 AND r.is_read = 0", userId));
        counts.put("sent", count("SELECT COUNT(*) FROM aoa_in_mail_list WHERE mail_in_push_user_id = ? AND mail_push = 1 AND mail_del = 0", userId));
        counts.put("draft", count("SELECT COUNT(*) FROM aoa_in_mail_list WHERE mail_in_push_user_id = ? AND mail_push = 0 AND mail_del = 0", userId));
        counts.put("trash", count("SELECT COUNT(*) FROM aoa_mail_reciver WHERE mail_reciver_id = ? AND is_del = 1", userId)
                + count("SELECT COUNT(*) FROM aoa_in_mail_list WHERE mail_in_push_user_id = ? AND mail_del = 1", userId));
        counts.put("star", count("SELECT COUNT(*) FROM aoa_mail_reciver WHERE mail_reciver_id = ? AND is_del = 0 AND is_star = 1", userId)
                + count("SELECT COUNT(*) FROM aoa_in_mail_list WHERE mail_in_push_user_id = ? AND mail_del = 0 AND mail_star = 1", userId));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("folder", folder);
        result.put("mails", mails);
        result.put("counts", counts);
        return result;
    }

    @GetMapping("/mail/users")
    public Map<String, Object> mailUsers(@SessionAttribute("userId") Long userId) {
        List<Map<String, Object>> users = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT user_id AS id, user_name AS username, real_name AS name, dept_id AS deptId FROM aoa_user WHERE is_lock = 0 ORDER BY real_name")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("username", row.get("username"));
            item.put("name", row.get("name"));
            users.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("users", users);
        return result;
    }

    @GetMapping("/mail/{id}")
    public Map<String, Object> mailDetail(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT m.mail_id AS id, m.mail_title AS title, m.mail_content AS content, m.mail_create_time AS time, "
                        + "m.in_receiver AS receiver, u.real_name AS sender, m.mail_in_push_user_id AS senderId "
                        + "FROM aoa_in_mail_list m LEFT JOIN aoa_user u ON u.user_id = m.mail_in_push_user_id WHERE m.mail_id = ?",
                id);
        Map<String, Object> result = new LinkedHashMap<>();
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "邮件不存在");
            return result;
        }
        Map<String, Object> row = rows.get(0);
        jdbc.update("UPDATE aoa_mail_reciver SET is_read = 1 WHERE mail_id = ? AND mail_reciver_id = ?", id, userId);
        Map<String, Object> mail = new LinkedHashMap<>();
        mail.put("id", toLong(row.get("id")));
        mail.put("title", row.get("title"));
        mail.put("content", row.get("content"));
        mail.put("time", fmt(row.get("time")));
        mail.put("receiver", row.get("receiver"));
        mail.put("sender", row.get("sender") == null ? "系统" : row.get("sender"));
        mail.put("mine", toLong(row.get("senderId")) != null && toLong(row.get("senderId")).equals(userId));
        result.put("success", true);
        result.put("mail", mail);
        return result;
    }

    @PostMapping("/mail/{id}/ai-assist")
    public Map<String, Object> mailAssist(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return mailAssistantService.assist(id, userId);
    }

    @PostMapping("/mail/send")
    public Map<String, Object> sendMail(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        String title = str(body.get("title"));
        String content = str(body.get("content"));
        String receiver = str(body.get("receiver"));
        boolean draft = Boolean.TRUE.equals(body.get("draft")) || "true".equals(String.valueOf(body.get("draft")));
        Map<String, Object> result = new LinkedHashMap<>();
        if (title.isEmpty()) {
            result.put("success", false);
            result.put("message", "请填写邮件主题");
            return result;
        }
        if (!draft && receiver.isEmpty()) {
            result.put("success", false);
            result.put("message", "请填写收件人");
            return result;
        }
        Long mailId = insert(
                "INSERT INTO aoa_in_mail_list (mail_title, mail_content, mail_create_time, mail_in_push_user_id, "
                        + "mail_push, mail_del, mail_star, in_receiver, mail_type, mail_status_id) VALUES (?, ?, NOW(), ?, ?, 0, 0, ?, 20, 20)",
                title, content, userId, draft ? 0 : 1, receiver);
        if (!draft && mailId != null) {
            for (String name : receiver.split("[;；,，\\s]+")) {
                String target = name.trim();
                if (target.isEmpty()) {
                    continue;
                }
                List<Map<String, Object>> users = jdbc.queryForList(
                        "SELECT user_id FROM aoa_user WHERE user_name = ? OR real_name = ? LIMIT 1", target, target);
                if (!users.isEmpty()) {
                    Long reciverId = toLong(users.get(0).get("user_id"));
                    jdbc.update("INSERT INTO aoa_mail_reciver (mail_id, mail_reciver_id, is_read, is_star, is_del) VALUES (?, ?, 0, 0, 0)",
                            mailId, reciverId);
                }
            }
        }
        result.put("success", true);
        result.put("id", mailId);
        result.put("message", draft ? "已保存草稿" : "邮件已发送");
        return result;
    }

    @PostMapping("/mail/{id}/star")
    public Map<String, Object> starMail(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        boolean star = Boolean.TRUE.equals(body.get("star")) || "true".equals(String.valueOf(body.get("star")));
        int updated = jdbc.update("UPDATE aoa_mail_reciver SET is_star = ? WHERE mail_id = ? AND mail_reciver_id = ?",
                star ? 1 : 0, id, userId);
        if (updated == 0) {
            jdbc.update("UPDATE aoa_in_mail_list SET mail_star = ? WHERE mail_id = ? AND mail_in_push_user_id = ?",
                    star ? 1 : 0, id, userId);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        return result;
    }

    @DeleteMapping("/mail/{id}")
    public Map<String, Object> deleteMail(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestParam(required = false, defaultValue = "inbox") String folder) {
        if ("trash".equals(folder)) {
            jdbc.update("DELETE FROM aoa_mail_reciver WHERE mail_id = ? AND mail_reciver_id = ?", id, userId);
            jdbc.update("DELETE FROM aoa_in_mail_list WHERE mail_id = ? AND mail_in_push_user_id = ?", id, userId);
        } else if ("sent".equals(folder) || "draft".equals(folder)) {
            jdbc.update("UPDATE aoa_in_mail_list SET mail_del = 1 WHERE mail_id = ? AND mail_in_push_user_id = ?", id, userId);
        } else {
            jdbc.update("UPDATE aoa_mail_reciver SET is_del = 1 WHERE mail_id = ? AND mail_reciver_id = ?", id, userId);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        return result;
    }

    // ------------------------------------------------------------------
    // Files
    // ------------------------------------------------------------------

    @GetMapping("/files")
    public Map<String, Object> files(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) Long pathId) {
        Long rootId = ensureUserRoot(userId);
        Long currentId = pathId == null ? rootId : pathId;
        List<Map<String, Object>> pathRows = jdbc.queryForList(
                "SELECT path_id AS id, path_name AS name, parent_id AS parentId, path_user_id AS userId FROM aoa_file_path WHERE path_id = ?",
                currentId);
        if (pathRows.isEmpty()) {
            currentId = rootId;
            pathRows = jdbc.queryForList(
                    "SELECT path_id AS id, path_name AS name, parent_id AS parentId, path_user_id AS userId FROM aoa_file_path WHERE path_id = ?",
                    currentId);
        }
        Map<String, Object> current = new LinkedHashMap<>();
        current.put("id", toLong(pathRows.get(0).get("id")));
        current.put("name", pathRows.get(0).get("name"));
        current.put("parentId", toLong(pathRows.get(0).get("parentId")));

        List<Map<String, Object>> breadcrumb = new ArrayList<>();
        Long walk = currentId;
        int guard = 0;
        while (walk != null && walk != 1L && guard++ < 20) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT path_id AS id, path_name AS name, parent_id AS parentId FROM aoa_file_path WHERE path_id = ?", walk);
            if (rows.isEmpty()) {
                break;
            }
            Map<String, Object> crumb = new LinkedHashMap<>();
            crumb.put("id", toLong(rows.get(0).get("id")));
            crumb.put("name", rows.get(0).get("name"));
            breadcrumb.add(0, crumb);
            walk = toLong(rows.get(0).get("parentId"));
        }

        List<Map<String, Object>> folders = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT path_id AS id, path_name AS name FROM aoa_file_path WHERE parent_id = ? AND path_istrash = 0 ORDER BY path_name",
                currentId)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            folders.add(item);
        }
        List<Map<String, Object>> files = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT file_id AS id, file_name AS name, size, content_type AS type, upload_time AS time, "
                        + "file_isshare AS share, file_shuffix AS suffix FROM aoa_file_list WHERE path_id = ? AND file_istrash = 0 ORDER BY upload_time DESC",
                currentId)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("size", toLong(row.get("size")));
            item.put("type", row.get("type"));
            item.put("suffix", row.get("suffix"));
            item.put("time", fmt(row.get("time")));
            item.put("share", toInt(row.get("share")) == 1);
            files.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("current", current);
        result.put("breadcrumb", breadcrumb);
        result.put("folders", folders);
        result.put("files", files);
        return result;
    }

    @PostMapping("/files/folder")
    public Map<String, Object> createFolder(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        String name = str(body.get("name"));
        Long parentId = toLong(body.get("parentId"));
        Map<String, Object> result = new LinkedHashMap<>();
        if (name.isEmpty()) {
            result.put("success", false);
            result.put("message", "请输入文件夹名称");
            return result;
        }
        if (parentId == null) {
            parentId = ensureUserRoot(userId);
        }
        Long id = insert("INSERT INTO aoa_file_path (parent_id, path_name, path_user_id, path_istrash) VALUES (?, ?, ?, 0)",
                parentId, name, userId);
        result.put("success", true);
        result.put("id", id);
        return result;
    }

    @PostMapping("/files/upload")
    public Map<String, Object> uploadFile(@SessionAttribute("userId") Long userId,
            @RequestParam("file") MultipartFile file, @RequestParam(required = false) Long pathId) throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        if (file == null || file.isEmpty()) {
            result.put("success", false);
            result.put("message", "请选择文件");
            return result;
        }
        Long targetPath = pathId == null ? ensureUserRoot(userId) : pathId;
        String username = jdbc.queryForObject("SELECT user_name FROM aoa_user WHERE user_id = ?", String.class, userId);
        String original = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
        String suffix = original.contains(".") ? original.substring(original.lastIndexOf('.') + 1) : "";
        String month = new SimpleDateFormat("yyyy/MM").format(new Date());
        Path dir = Paths.get(fileRoot, month, username == null ? "user" : username).toAbsolutePath().normalize();
        Files.createDirectories(dir);
        String stored = UUID.randomUUID().toString().toLowerCase() + (suffix.isEmpty() ? "" : "." + suffix);
        Path target = dir.resolve(stored);
        file.transferTo(target.toFile());
        String relative = "/" + month + "/" + (username == null ? "user" : username) + "/" + stored;
        Long id = insert(
                "INSERT INTO aoa_file_list (file_name, file_path, file_shuffix, content_type, model, path_id, size, upload_time, file_user_id, file_istrash, file_isshare) "
                        + "VALUES (?, ?, ?, ?, 'file', ?, ?, NOW(), ?, 0, 0)",
                original, relative, suffix, file.getContentType(), targetPath, file.getSize(), userId);
        result.put("success", true);
        result.put("id", id);
        result.put("message", "上传成功");
        return result;
    }

    @DeleteMapping("/files/{id}")
    public Map<String, Object> deleteFile(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        jdbc.update("UPDATE aoa_file_list SET file_istrash = 1 WHERE file_id = ? AND file_user_id = ?", id, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        return result;
    }

    @GetMapping("/files/{id}/download")
    public void downloadFile(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            HttpServletResponse response) throws Exception {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT file_name, file_path FROM aoa_file_list WHERE file_id = ?", id);
        if (rows.isEmpty()) {
            response.sendError(404);
            return;
        }
        String name = String.valueOf(rows.get(0).get("file_name"));
        String relative = String.valueOf(rows.get(0).get("file_path"));
        File file = Paths.get(fileRoot).toAbsolutePath().normalize()
                .resolve(relative.startsWith("/") ? relative.substring(1) : relative).toFile();
        if (!file.exists()) {
            response.sendError(404);
            return;
        }
        response.setContentType("application/octet-stream");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''"
                + URLEncoder.encode(name, StandardCharsets.UTF_8.name()).replace("+", "%20"));
        try (InputStream in = new FileInputStream(file); OutputStream out = response.getOutputStream()) {
            byte[] buffer = new byte[8192];
            int len;
            while ((len = in.read(buffer)) > 0) {
                out.write(buffer, 0, len);
            }
        }
    }

    private Long ensureUserRoot(Long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT path_id FROM aoa_file_path WHERE path_user_id = ? AND parent_id = 1 ORDER BY path_id LIMIT 1", userId);
        if (!rows.isEmpty()) {
            return toLong(rows.get(0).get("path_id"));
        }
        String username = jdbc.queryForObject("SELECT user_name FROM aoa_user WHERE user_id = ?", String.class, userId);
        return insert("INSERT INTO aoa_file_path (parent_id, path_name, path_user_id, path_istrash) VALUES (1, ?, ?, 0)",
                username == null ? "我的文件" : username, userId);
    }

    // ------------------------------------------------------------------
    // Notes
    // ------------------------------------------------------------------

    @GetMapping("/notes")
    public Map<String, Object> notes(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) Long catalogId,
            @RequestParam(required = false) String q) {
        String keyword = q == null ? "" : q.trim();
        List<Map<String, Object>> catalogs = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT catalog_id AS id, catalog_name AS name FROM aoa_catalog WHERE cata_user_id = ? ORDER BY catalog_id", userId)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            catalogs.add(item);
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT n.note_id AS id, n.title, n.content, n.catalog_id AS catalogId, c.catalog_name AS catalogName, "
                        + "n.status_id AS statusId, s.status_name AS statusName, n.create_time AS time, n.is_collected AS collected "
                        + "FROM aoa_note_list n LEFT JOIN aoa_catalog c ON c.catalog_id = n.catalog_id "
                        + "LEFT JOIN aoa_status_list s ON s.status_id = n.status_id "
                        + "WHERE n.createman_id = ? AND (? IS NULL OR n.catalog_id = ?) AND (? = '' OR n.title LIKE ?) "
                        + "ORDER BY n.create_time DESC LIMIT 200",
                userId, catalogId, catalogId, keyword, "%" + keyword + "%");
        List<Map<String, Object>> notes = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("title", row.get("title"));
            String content = row.get("content") == null ? "" : String.valueOf(row.get("content"));
            item.put("preview", content.length() > 100 ? content.substring(0, 100) + "..." : content);
            item.put("catalogId", toLong(row.get("catalogId")));
            item.put("catalogName", row.get("catalogName"));
            item.put("statusId", toLong(row.get("statusId")));
            item.put("statusName", row.get("statusName"));
            item.put("time", fmt(row.get("time")));
            item.put("collected", toInt(row.get("collected")) == 1);
            notes.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("catalogs", catalogs);
        result.put("notes", notes);
        return result;
    }

    @GetMapping("/notes/{id}")
    public Map<String, Object> noteDetail(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT n.note_id AS id, n.title, n.content, n.catalog_id AS catalogId, c.catalog_name AS catalogName, "
                        + "n.status_id AS statusId, s.status_name AS statusName, n.create_time AS time, n.is_collected AS collected "
                        + "FROM aoa_note_list n LEFT JOIN aoa_catalog c ON c.catalog_id = n.catalog_id "
                        + "LEFT JOIN aoa_status_list s ON s.status_id = n.status_id WHERE n.note_id = ? AND n.createman_id = ?",
                id, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "便签不存在");
            return result;
        }
        Map<String, Object> row = rows.get(0);
        Map<String, Object> note = new LinkedHashMap<>();
        note.put("id", toLong(row.get("id")));
        note.put("title", row.get("title"));
        note.put("content", row.get("content"));
        note.put("catalogId", toLong(row.get("catalogId")));
        note.put("catalogName", row.get("catalogName"));
        note.put("statusId", toLong(row.get("statusId")));
        note.put("statusName", row.get("statusName"));
        note.put("time", fmt(row.get("time")));
        note.put("collected", toInt(row.get("collected")) == 1);
        result.put("success", true);
        result.put("note", note);
        return result;
    }

    @PostMapping("/notes")
    public Map<String, Object> createNote(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        String title = str(body.get("title"));
        String content = str(body.get("content"));
        Long catalogId = toLong(body.get("catalogId"));
        Long statusId = toLong(body.get("statusId"));
        Map<String, Object> result = new LinkedHashMap<>();
        if (title.isEmpty()) {
            result.put("success", false);
            result.put("message", "请填写便签标题");
            return result;
        }
        Long id = insert(
                "INSERT INTO aoa_note_list (title, content, create_time, status_id, catalog_id, createman_id, is_collected) "
                        + "VALUES (?, ?, NOW(), ?, ?, ?, 0)",
                title, content, statusId == null ? 8L : statusId, catalogId, userId);
        result.put("success", true);
        result.put("id", id);
        return result;
    }

    @PutMapping("/notes/{id}")
    public Map<String, Object> updateNote(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        String title = str(body.get("title"));
        String content = str(body.get("content"));
        Long catalogId = toLong(body.get("catalogId"));
        Long statusId = toLong(body.get("statusId"));
        int updated = jdbc.update(
                "UPDATE aoa_note_list SET title = ?, content = ?, catalog_id = ?, status_id = ? WHERE note_id = ? AND createman_id = ?",
                title, content, catalogId, statusId == null ? 8L : statusId, id, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", updated > 0);
        result.put("message", updated > 0 ? "已保存" : "便签不存在");
        return result;
    }

    @DeleteMapping("/notes/{id}")
    public Map<String, Object> deleteNote(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        int deleted = jdbc.update("DELETE FROM aoa_note_list WHERE note_id = ? AND createman_id = ?", id, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", deleted > 0);
        return result;
    }

    @PostMapping("/notes/catalog")
    public Map<String, Object> createCatalog(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        String name = str(body.get("name"));
        Map<String, Object> result = new LinkedHashMap<>();
        if (name.isEmpty()) {
            result.put("success", false);
            result.put("message", "请输入分类名称");
            return result;
        }
        Long id = insert("INSERT INTO aoa_catalog (catalog_name, parent_id, cata_user_id) VALUES (?, 0, ?)", name, userId);
        result.put("success", true);
        result.put("id", id);
        return result;
    }

    // ------------------------------------------------------------------
    // Discuss
    // ------------------------------------------------------------------

    @GetMapping("/discuss")
    public Map<String, Object> discuss(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String q) {
        String keyword = q == null ? "" : q.trim();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT d.discuss_id AS id, d.title, d.content, d.create_time AS time, d.visit_num AS visits, "
                        + "u.real_name AS author, u.user_id AS authorId, "
                        + "(SELECT COUNT(*) FROM aoa_reply_list r WHERE r.discuss_id = d.discuss_id) AS replies "
                        + "FROM aoa_discuss_list d LEFT JOIN aoa_user u ON u.user_id = d.discuss_user_id "
                        + "WHERE (? = '' OR d.title LIKE ?) ORDER BY d.create_time DESC LIMIT 100",
                keyword, "%" + keyword + "%");
        List<Map<String, Object>> discussions = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("title", row.get("title"));
            String content = row.get("content") == null ? "" : String.valueOf(row.get("content"));
            item.put("preview", content.length() > 100 ? content.substring(0, 100) + "..." : content);
            item.put("author", row.get("author"));
            item.put("authorId", toLong(row.get("authorId")));
            item.put("time", fmt(row.get("time")));
            item.put("visits", toInt(row.get("visits")));
            item.put("replies", toInt(row.get("replies")));
            item.put("mine", toLong(row.get("authorId")) != null && toLong(row.get("authorId")).equals(userId));
            discussions.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("discussions", discussions);
        return result;
    }

    @GetMapping("/discuss/{id}")
    public Map<String, Object> discussDetail(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT d.discuss_id AS id, d.title, d.content, d.create_time AS time, d.visit_num AS visits, "
                        + "u.real_name AS author, u.user_id AS authorId FROM aoa_discuss_list d "
                        + "LEFT JOIN aoa_user u ON u.user_id = d.discuss_user_id WHERE d.discuss_id = ?", id);
        Map<String, Object> result = new LinkedHashMap<>();
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "讨论不存在");
            return result;
        }
        jdbc.update("UPDATE aoa_discuss_list SET visit_num = COALESCE(visit_num, 0) + 1 WHERE discuss_id = ?", id);
        Map<String, Object> row = rows.get(0);
        Map<String, Object> discussion = new LinkedHashMap<>();
        discussion.put("id", toLong(row.get("id")));
        discussion.put("title", row.get("title"));
        discussion.put("content", row.get("content"));
        discussion.put("author", row.get("author"));
        discussion.put("authorId", toLong(row.get("authorId")));
        discussion.put("time", fmt(row.get("time")));
        discussion.put("visits", toInt(row.get("visits")) + 1);
        discussion.put("mine", toLong(row.get("authorId")) != null && toLong(row.get("authorId")).equals(userId));
        List<Map<String, Object>> replies = new ArrayList<>();
        for (Map<String, Object> reply : jdbc.queryForList(
                "SELECT r.reply_id AS id, r.content, r.replay_time AS time, u.real_name AS author, u.user_id AS authorId "
                        + "FROM aoa_reply_list r LEFT JOIN aoa_user u ON u.user_id = r.reply_user_id "
                        + "WHERE r.discuss_id = ? ORDER BY r.replay_time ASC",
                id)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(reply.get("id")));
            item.put("content", reply.get("content"));
            item.put("author", reply.get("author"));
            item.put("time", fmt(reply.get("time")));
            item.put("mine", toLong(reply.get("authorId")) != null && toLong(reply.get("authorId")).equals(userId));
            replies.add(item);
        }
        result.put("success", true);
        result.put("discussion", discussion);
        result.put("replies", replies);
        return result;
    }

    @PostMapping("/discuss")
    public Map<String, Object> createDiscuss(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        String title = str(body.get("title"));
        String content = str(body.get("content"));
        Map<String, Object> result = new LinkedHashMap<>();
        if (title.isEmpty()) {
            result.put("success", false);
            result.put("message", "请填写讨论标题");
            return result;
        }
        Long id = insert(
                "INSERT INTO aoa_discuss_list (title, content, create_time, modify_time, discuss_user_id, visit_num, status_id, type_id) "
                        + "VALUES (?, ?, NOW(), NOW(), ?, 0, 8, 1)",
                title, content, userId);
        result.put("success", true);
        result.put("id", id);
        return result;
    }

    @PostMapping("/discuss/{id}/reply")
    public Map<String, Object> replyDiscuss(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        String content = str(body.get("content"));
        Map<String, Object> result = new LinkedHashMap<>();
        if (content.isEmpty()) {
            result.put("success", false);
            result.put("message", "回复内容不能为空");
            return result;
        }
        Long replyId = insert("INSERT INTO aoa_reply_list (content, replay_time, discuss_id, reply_user_id) VALUES (?, NOW(), ?, ?)",
                content, id, userId);
        result.put("success", true);
        result.put("id", replyId);
        return result;
    }

    @DeleteMapping("/discuss/{id}")
    public Map<String, Object> deleteDiscuss(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        int deleted = jdbc.update("DELETE FROM aoa_discuss_list WHERE discuss_id = ? AND discuss_user_id = ?", id, userId);
        if (deleted > 0) {
            jdbc.update("DELETE FROM aoa_reply_list WHERE discuss_id = ?", id);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", deleted > 0);
        return result;
    }

    // ------------------------------------------------------------------
    // Plans
    // ------------------------------------------------------------------

    @GetMapping("/plans")
    public Map<String, Object> plans(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) Long statusId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT p.plan_id AS id, p.title, p.plan_content AS content, p.plan_summary AS summary, p.label, "
                        + "p.start_time AS startTime, p.end_time AS endTime, p.create_time AS createTime, "
                        + "p.status_id AS statusId, s.status_name AS statusName, u.real_name AS owner "
                        + "FROM aoa_plan_list p LEFT JOIN aoa_status_list s ON s.status_id = p.status_id "
                        + "LEFT JOIN aoa_user u ON u.user_id = p.plan_user_id "
                        + "WHERE p.plan_user_id = ? AND (? IS NULL OR p.status_id = ?) ORDER BY p.start_time DESC LIMIT 200",
                userId, statusId, statusId);
        List<Map<String, Object>> plans = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("title", row.get("title"));
            item.put("content", row.get("content"));
            item.put("summary", row.get("summary"));
            item.put("label", row.get("label"));
            item.put("startTime", fmt(row.get("startTime")));
            item.put("endTime", fmt(row.get("endTime")));
            item.put("createTime", fmt(row.get("createTime")));
            item.put("statusId", toLong(row.get("statusId")));
            item.put("statusName", row.get("statusName"));
            item.put("owner", row.get("owner"));
            plans.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("plans", plans);
        return result;
    }

    @PostMapping("/plans")
    public Map<String, Object> createPlan(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        String title = str(body.get("title"));
        String content = str(body.get("content"));
        String startTime = str(body.get("startTime"));
        String endTime = str(body.get("endTime"));
        String label = str(body.get("label"));
        Map<String, Object> result = new LinkedHashMap<>();
        if (title.isEmpty()) {
            result.put("success", false);
            result.put("message", "请填写计划标题");
            return result;
        }
        Date start = parseDate(startTime);
        Date end = parseDate(endTime);
        if (start == null) {
            start = new Date();
        }
        if (end == null) {
            end = new Date(start.getTime() + 7L * 24 * 3600 * 1000);
        }
        Long id = insert(
                "INSERT INTO aoa_plan_list (title, plan_content, label, start_time, end_time, create_time, plan_user_id, status_id, type_id) "
                        + "VALUES (?, ?, ?, ?, ?, NOW(), ?, 17, 1)",
                title, content, label, new Timestamp(start.getTime()), new Timestamp(end.getTime()), userId);
        result.put("success", true);
        result.put("id", id);
        return result;
    }

    @PutMapping("/plans/{id}")
    public Map<String, Object> updatePlan(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        String title = str(body.get("title"));
        String content = str(body.get("content"));
        String summary = str(body.get("summary"));
        String label = str(body.get("label"));
        Date start = parseDate(str(body.get("startTime")));
        Date end = parseDate(str(body.get("endTime")));
        int updated = jdbc.update(
                "UPDATE aoa_plan_list SET title = ?, plan_content = ?, plan_summary = ?, label = ?, "
                        + "start_time = COALESCE(?, start_time), end_time = COALESCE(?, end_time) WHERE plan_id = ? AND plan_user_id = ?",
                title, content, summary, label,
                start == null ? null : new Timestamp(start.getTime()),
                end == null ? null : new Timestamp(end.getTime()), id, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", updated > 0);
        result.put("message", updated > 0 ? "已保存" : "计划不存在");
        return result;
    }

    @PostMapping("/plans/{id}/status")
    public Map<String, Object> planStatus(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        Long statusId = toLong(body.get("statusId"));
        int updated = jdbc.update("UPDATE aoa_plan_list SET status_id = ? WHERE plan_id = ? AND plan_user_id = ?",
                statusId == null ? 17L : statusId, id, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", updated > 0);
        return result;
    }

    @DeleteMapping("/plans/{id}")
    public Map<String, Object> deletePlan(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        int deleted = jdbc.update("DELETE FROM aoa_plan_list WHERE plan_id = ? AND plan_user_id = ?", id, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", deleted > 0);
        return result;
    }

    // ------------------------------------------------------------------
    // Flows
    // ------------------------------------------------------------------

    @GetMapping("/flows")
    public Map<String, Object> flows(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Long statusId,
            @RequestParam(required = false, defaultValue = "all") String scope) {
        String typeFilter = type == null ? "" : type.trim();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT p.process_id AS id, p.process_name AS title, p.type_name AS type, p.status_id AS statusId, "
                        + "s.status_name AS statusName, u.real_name AS applicant, p.apply_time AS applyTime, "
                        + "p.process_des AS reason, p.procsee_days AS days, p.start_time AS startTime, p.end_time AS endTime "
                        + "FROM aoa_process_list p LEFT JOIN aoa_status_list s ON s.status_id = p.status_id "
                        + "LEFT JOIN aoa_user u ON u.user_id = p.process_user_id "
                        + "WHERE (? = '' OR p.type_name = ?) AND (? IS NULL OR p.status_id = ?) "
                        + "AND (? = 'all' OR p.process_user_id = ?) ORDER BY p.apply_time DESC LIMIT 200",
                typeFilter, typeFilter, statusId, statusId, scope, userId);
        List<Map<String, Object>> flows = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("title", row.get("title"));
            item.put("type", row.get("type"));
            item.put("statusId", toLong(row.get("statusId")));
            item.put("statusName", row.get("statusName"));
            item.put("applicant", row.get("applicant"));
            item.put("applyTime", fmt(row.get("applyTime")));
            item.put("reason", row.get("reason"));
            item.put("days", row.get("days"));
            item.put("startTime", fmt(row.get("startTime")));
            item.put("endTime", fmt(row.get("endTime")));
            flows.add(item);
        }
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("total", count("SELECT COUNT(*) FROM aoa_process_list"));
        counts.put("pending", count("SELECT COUNT(*) FROM aoa_process_list WHERE status_id = 23"));
        counts.put("processing", count("SELECT COUNT(*) FROM aoa_process_list WHERE status_id = 24"));
        counts.put("approved", count("SELECT COUNT(*) FROM aoa_process_list WHERE status_id = 25"));
        counts.put("rejected", count("SELECT COUNT(*) FROM aoa_process_list WHERE status_id = 26"));
        List<Map<String, Object>> types = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT DISTINCT type_name AS name FROM aoa_process_list WHERE type_name IS NOT NULL ORDER BY type_name")) {
            types.add(OaToolSupport.map("name", row.get("name")));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("flows", flows);
        result.put("counts", counts);
        result.put("types", types);
        return result;
    }

    @GetMapping("/flows/{id}")
    public Map<String, Object> flowDetail(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT p.process_id AS id, p.process_name AS title, p.type_name AS type, p.status_id AS statusId, "
                        + "s.status_name AS statusName, u.real_name AS applicant, p.apply_time AS applyTime, "
                        + "p.process_des AS reason, p.procsee_days AS days, p.start_time AS startTime, p.end_time AS endTime, "
                        + "p.shenuser AS approver FROM aoa_process_list p "
                        + "LEFT JOIN aoa_status_list s ON s.status_id = p.status_id "
                        + "LEFT JOIN aoa_user u ON u.user_id = p.process_user_id WHERE p.process_id = ?", id);
        Map<String, Object> result = new LinkedHashMap<>();
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "流程不存在");
            return result;
        }
        Map<String, Object> row = rows.get(0);
        Map<String, Object> flow = new LinkedHashMap<>();
        flow.put("id", toLong(row.get("id")));
        flow.put("title", row.get("title"));
        flow.put("type", row.get("type"));
        flow.put("statusId", toLong(row.get("statusId")));
        flow.put("statusName", row.get("statusName"));
        flow.put("applicant", row.get("applicant"));
        flow.put("applyTime", fmt(row.get("applyTime")));
        flow.put("reason", row.get("reason"));
        flow.put("days", row.get("days"));
        flow.put("startTime", fmt(row.get("startTime")));
        flow.put("endTime", fmt(row.get("endTime")));
        flow.put("approver", row.get("approver"));
        List<Map<String, Object>> bursements = jdbc.queryForList(
                "SELECT all_money AS amount, allinvoices AS invoices, name FROM aoa_bursement WHERE pro_id = ?", id);
        if (!bursements.isEmpty()) {
            flow.put("amount", bursements.get(0).get("amount"));
            flow.put("invoices", bursements.get(0).get("invoices"));
        }
        List<Map<String, Object>> reviews = new ArrayList<>();
        for (Map<String, Object> review : jdbc.queryForList(
                "SELECT r.reviewed_id AS id, r.advice, r.reviewed_time AS time, r.status_id AS statusId, "
                        + "s.status_name AS statusName, u.real_name AS reviewer FROM aoa_reviewed r "
                        + "LEFT JOIN aoa_status_list s ON s.status_id = r.status_id "
                        + "LEFT JOIN aoa_user u ON u.user_id = r.user_id WHERE r.pro_id = ? ORDER BY r.reviewed_id ASC", id)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(review.get("id")));
            item.put("advice", review.get("advice"));
            item.put("time", fmt(review.get("time")));
            item.put("statusId", toLong(review.get("statusId")));
            item.put("statusName", review.get("statusName"));
            item.put("reviewer", review.get("reviewer"));
            reviews.add(item);
        }
        result.put("success", true);
        result.put("flow", flow);
        result.put("reviews", reviews);
        try {
            List<Map<String, Object>> formRows = jdbc.queryForList(
                    "SELECT f.values_json, t.name AS template_name FROM ai_process_form_data f "
                            + "LEFT JOIN ai_process_template t ON t.id = f.template_id WHERE f.process_id = ? ORDER BY f.id DESC LIMIT 1", id);
            if (!formRows.isEmpty()) {
                Map<String, Object> formRow = formRows.get(0);
                flow.put("templateName", formRow.get("template_name") == null ? "" : formRow.get("template_name"));
                Object valuesJson = formRow.get("values_json");
                if (valuesJson != null) {
                    flow.put("formData", com.alibaba.fastjson.JSON.parseObject(String.valueOf(valuesJson)));
                }
            }
        } catch (Exception ignored) {
            // form data is optional
        }
        return result;
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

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

    private int count(String sql, Object... args) {
        try {
            Number value = jdbc.queryForObject(sql, Number.class, args);
            return value == null ? 0 : value.intValue();
        } catch (Exception e) {
            return 0;
        }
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

    private Date parseDate(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        try {
            return OaToolSupport.parseDateTime(text.trim(), false);
        } catch (Exception e) {
            return null;
        }
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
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
