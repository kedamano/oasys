package cn.gson.oasys.ai.service;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import cn.gson.oasys.ai.tool.OaToolSupport;

/**
 * Personal cloud drive operations shared by the files page: name search across
 * folders, renaming files and folders, and inline preview for text and image
 * files.
 */
@Service
public class FileService {

    private static final Logger logger = LoggerFactory.getLogger(FileService.class);
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int MAX_NAME_LENGTH = 120;
    private static final int MAX_TEXT_BYTES = 100 * 1024;
    private static final long MAX_IMAGE_BYTES = 2L * 1024 * 1024;
    private static final Set<String> TEXT_SUFFIXES = new HashSet<>(Arrays.asList(
            "txt", "md", "markdown", "csv", "json", "log", "xml", "yml", "yaml", "properties", "sql",
            "java", "js", "ts", "tsx", "jsx", "html", "htm", "css", "py", "sh", "ini", "conf"));
    private static final Set<String> IMAGE_SUFFIXES = new HashSet<>(Arrays.asList(
            "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg"));

    @Autowired
    private JdbcTemplate jdbc;

    @Value("${app.file.root:./uploads}")
    private String fileRoot;

    public Map<String, Object> search(Long userId, String keyword) {
        Map<String, Object> result = new LinkedHashMap<>();
        String kw = keyword == null ? "" : keyword.trim();
        List<Map<String, Object>> items = new ArrayList<>();
        if (!kw.isEmpty()) {
            try {
                for (Map<String, Object> row : jdbc.queryForList(
                        "SELECT f.file_id AS id, f.file_name AS name, f.size, f.content_type AS type, "
                                + "f.file_shuffix AS suffix, f.upload_time AS time, f.path_id AS pathId, "
                                + "COALESCE(p.path_name, '') AS folder FROM aoa_file_list f "
                                + "LEFT JOIN aoa_file_path p ON p.path_id = f.path_id "
                                + "WHERE f.file_user_id = ? AND f.file_istrash = 0 AND f.file_name LIKE ? "
                                + "ORDER BY f.upload_time DESC LIMIT 50",
                        userId, "%" + kw + "%")) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", toLong(row.get("id")));
                    item.put("name", str(row.get("name")));
                    item.put("size", toLong(row.get("size")));
                    item.put("type", row.get("type"));
                    item.put("suffix", str(row.get("suffix")));
                    item.put("time", fmt(row.get("time")));
                    item.put("pathId", toLong(row.get("pathId")));
                    item.put("folder", str(row.get("folder")));
                    items.add(item);
                }
            } catch (Exception e) {
                logger.warn("Failed to search files: {}", e.getMessage());
                result.put("success", false);
                result.put("message", "搜索文件失败");
                result.put("items", items);
                return result;
            }
        }
        result.put("success", true);
        result.put("keyword", kw);
        result.put("items", items);
        result.put("total", items.size());
        return result;
    }

    public Map<String, Object> renameFile(Long userId, Long id, String name) {
        Map<String, Object> result = new LinkedHashMap<>();
        String next = name == null ? "" : name.trim();
        String invalid = validateName(next, "文件");
        if (invalid != null) {
            return fail(result, invalid);
        }
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT file_name FROM aoa_file_list WHERE file_id = ? AND file_user_id = ? AND file_istrash = 0", id, userId);
            if (rows.isEmpty()) {
                return fail(result, "文件不存在或无权修改");
            }
            String suffix = next.contains(".") ? next.substring(next.lastIndexOf('.') + 1) : "";
            jdbc.update("UPDATE aoa_file_list SET file_name = ?, file_shuffix = ? WHERE file_id = ? AND file_user_id = ?",
                    next, suffix, id, userId);
        } catch (Exception e) {
            logger.warn("Failed to rename file {}: {}", id, e.getMessage());
            return fail(result, "重命名文件失败");
        }
        result.put("success", true);
        result.put("message", "文件已重命名为「" + next + "」");
        result.put("name", next);
        return result;
    }

    public Map<String, Object> renameFolder(Long userId, Long id, String name) {
        Map<String, Object> result = new LinkedHashMap<>();
        String next = name == null ? "" : name.trim();
        String invalid = validateName(next, "文件夹");
        if (invalid != null) {
            return fail(result, invalid);
        }
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT path_id, parent_id FROM aoa_file_path WHERE path_id = ? AND path_user_id = ? AND path_istrash = 0",
                    id, userId);
            if (rows.isEmpty()) {
                return fail(result, "文件夹不存在或无权修改");
            }
            Long parentId = toLong(rows.get(0).get("parent_id"));
            if (parentId != null && parentId == 1L) {
                return fail(result, "不能重命名根目录");
            }
            jdbc.update("UPDATE aoa_file_path SET path_name = ? WHERE path_id = ? AND path_user_id = ?", next, id, userId);
        } catch (Exception e) {
            logger.warn("Failed to rename folder {}: {}", id, e.getMessage());
            return fail(result, "重命名文件夹失败");
        }
        result.put("success", true);
        result.put("message", "文件夹已重命名为「" + next + "」");
        result.put("name", next);
        return result;
    }

    public Map<String, Object> preview(Long userId, Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows;
        try {
            rows = jdbc.queryForList(
                    "SELECT file_name, file_path, file_shuffix, content_type, size FROM aoa_file_list "
                            + "WHERE file_id = ? AND file_user_id = ? AND file_istrash = 0",
                    id, userId);
        } catch (Exception e) {
            logger.warn("Failed to load file {} for preview: {}", id, e.getMessage());
            return fail(result, "加载文件失败");
        }
        if (rows.isEmpty()) {
            return fail(result, "文件不存在或无权预览");
        }
        Map<String, Object> row = rows.get(0);
        String name = str(row.get("file_name"));
        String relative = str(row.get("file_path"));
        String suffix = str(row.get("file_shuffix")).toLowerCase();
        if (suffix.isEmpty() && name.contains(".")) {
            suffix = name.substring(name.lastIndexOf('.') + 1).toLowerCase();
        }
        Long size = toLong(row.get("size"));
        File file = resolveFile(relative);
        if (file == null || !file.exists() || !file.isFile()) {
            return fail(result, "文件已丢失，请重新上传");
        }
        result.put("success", true);
        result.put("id", id);
        result.put("name", name);
        result.put("size", size == null ? file.length() : size);
        result.put("suffix", suffix);
        if (IMAGE_SUFFIXES.contains(suffix)) {
            if (file.length() > MAX_IMAGE_BYTES) {
                return fail(result, "图片过大，暂不支持在线预览，请下载查看");
            }
            try {
                byte[] bytes = readBytes(file, MAX_IMAGE_BYTES);
                String mime = imageMime(suffix);
                result.put("kind", "image");
                result.put("url", "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes));
                return result;
            } catch (Exception e) {
                logger.warn("Failed to read image {}: {}", id, e.getMessage());
                return fail(result, "读取图片失败");
            }
        }
        if (TEXT_SUFFIXES.contains(suffix)) {
            try {
                byte[] bytes = readBytes(file, MAX_TEXT_BYTES);
                boolean truncated = file.length() > bytes.length;
                result.put("kind", "text");
                result.put("content", new String(bytes, StandardCharsets.UTF_8));
                result.put("truncated", truncated);
                return result;
            } catch (Exception e) {
                logger.warn("Failed to read text file {}: {}", id, e.getMessage());
                return fail(result, "读取文件失败");
            }
        }
        result.put("kind", "unsupported");
        result.put("message", "该文件类型暂不支持在线预览，请下载查看");
        return result;
    }

    private String validateName(String name, String label) {
        if (name.isEmpty()) {
            return "请输入新的" + label + "名称";
        }
        if (name.length() > MAX_NAME_LENGTH) {
            return label + "名称不能超过 " + MAX_NAME_LENGTH + " 个字";
        }
        if (name.contains("/") || name.contains("\\")) {
            return label + "名称不能包含斜杠";
        }
        return null;
    }

    private File resolveFile(String relative) {
        if (relative == null || relative.trim().isEmpty()) {
            return null;
        }
        try {
            Path root = Paths.get(fileRoot).toAbsolutePath().normalize();
            String cleaned = relative.trim();
            while (cleaned.startsWith("/")) {
                cleaned = cleaned.substring(1);
            }
            Path target = root.resolve(cleaned).normalize();
            if (!target.startsWith(root)) {
                return null;
            }
            return target.toFile();
        } catch (Exception e) {
            logger.warn("Failed to resolve file path: {}", e.getMessage());
            return null;
        }
    }

    private byte[] readBytes(File file, long limit) throws Exception {
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            long remaining = limit;
            int len;
            while (remaining > 0 && (len = in.read(buffer, 0, (int) Math.min(buffer.length, remaining))) > 0) {
                out.write(buffer, 0, len);
                remaining -= len;
            }
            return out.toByteArray();
        }
    }

    private String imageMime(String suffix) {
        if ("jpg".equals(suffix) || "jpeg".equals(suffix)) {
            return "image/jpeg";
        }
        if ("svg".equals(suffix)) {
            return "image/svg+xml";
        }
        if ("webp".equals(suffix)) {
            return "image/webp";
        }
        if ("gif".equals(suffix)) {
            return "image/gif";
        }
        if ("bmp".equals(suffix)) {
            return "image/bmp";
        }
        return "image/png";
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static Long toLong(Object value) {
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

    private static String fmt(Object value) {
        if (value == null) {
            return "";
        }
        Date date = null;
        if (value instanceof Timestamp) {
            date = new Date(((Timestamp) value).getTime());
        } else if (value instanceof Date) {
            date = (Date) value;
        } else if (value instanceof java.time.LocalDateTime) {
            date = Date.from(((java.time.LocalDateTime) value).atZone(ZoneId.of("Asia/Shanghai")).toInstant());
        }
        if (date == null) {
            return String.valueOf(value);
        }
        return DT.format(Instant.ofEpochMilli(date.getTime()).atZone(OaToolSupport.ZONE));
    }

    private Map<String, Object> fail(Map<String, Object> result, String message) {
        result.put("success", false);
        result.put("message", message);
        return result;
    }
}
