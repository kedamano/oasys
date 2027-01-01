package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

class FileServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> files = new ArrayList<>();
        final List<Map<String, Object>> folders = new ArrayList<>();
        int updateCalls = 0;

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            if (sql.contains("FROM aoa_file_list f LEFT JOIN aoa_file_path p")) {
                String kw = String.valueOf(args[1]).replace("%", "");
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> file : files) {
                    if (toLong(file.get("file_user_id")) == toLong(args[0])
                            && !Boolean.TRUE.equals(file.get("trash"))
                            && String.valueOf(file.get("file_name")).contains(kw)) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("id", file.get("file_id"));
                        row.put("name", file.get("file_name"));
                        row.put("size", file.get("size"));
                        row.put("type", file.get("content_type"));
                        row.put("suffix", file.get("file_shuffix"));
                        row.put("time", file.get("upload_time"));
                        row.put("pathId", file.get("path_id"));
                        row.put("folder", file.get("folder"));
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT file_name FROM aoa_file_list WHERE file_id = ? AND file_user_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> file : files) {
                    if (toLong(file.get("file_id")) == toLong(args[0])
                            && toLong(file.get("file_user_id")) == toLong(args[1])
                            && !Boolean.TRUE.equals(file.get("trash"))) {
                        out.add(file);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT path_id, parent_id FROM aoa_file_path WHERE path_id = ? AND path_user_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> folder : folders) {
                    if (toLong(folder.get("path_id")) == toLong(args[0])
                            && toLong(folder.get("path_user_id")) == toLong(args[1])
                            && !Boolean.TRUE.equals(folder.get("trash"))) {
                        out.add(folder);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT file_name, file_path, file_shuffix, content_type, size FROM aoa_file_list")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> file : files) {
                    if (toLong(file.get("file_id")) == toLong(args[0])
                            && toLong(file.get("file_user_id")) == toLong(args[1])
                            && !Boolean.TRUE.equals(file.get("trash"))) {
                        out.add(file);
                    }
                }
                return out;
            }
            return new ArrayList<>();
        }

        @Override
        public int update(String sql, Object... args) {
            updateCalls++;
            if (sql.startsWith("UPDATE aoa_file_list SET file_name = ?, file_shuffix = ?")) {
                for (Map<String, Object> file : files) {
                    if (toLong(file.get("file_id")) == toLong(args[2])
                            && toLong(file.get("file_user_id")) == toLong(args[3])) {
                        file.put("file_name", args[0]);
                        file.put("file_shuffix", args[1]);
                        return 1;
                    }
                }
                return 0;
            }
            if (sql.startsWith("UPDATE aoa_file_path SET path_name = ?")) {
                for (Map<String, Object> folder : folders) {
                    if (toLong(folder.get("path_id")) == toLong(args[1])
                            && toLong(folder.get("path_user_id")) == toLong(args[2])) {
                        folder.put("path_name", args[0]);
                        return 1;
                    }
                }
                return 0;
            }
            return 0;
        }

        private long toLong(Object value) {
            if (value instanceof Number) {
                return ((Number) value).longValue();
            }
            return Long.parseLong(String.valueOf(value).trim());
        }
    }

    @TempDir
    Path tempDir;

    private FakeJdbc jdbc;
    private FileService service;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        service = new FileService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        ReflectionTestUtils.setField(service, "fileRoot", tempDir.toString());
    }

    private Map<String, Object> file(Long id, Long userId, String name, String suffix, String relative, Long size, boolean trash) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("file_id", id);
        row.put("file_user_id", userId);
        row.put("file_name", name);
        row.put("file_shuffix", suffix);
        row.put("file_path", relative);
        row.put("content_type", "text/plain");
        row.put("size", size);
        row.put("upload_time", Timestamp.valueOf("2027-01-01 10:00:00"));
        row.put("path_id", 8L);
        row.put("trash", trash);
        row.put("folder", "项目资料");
        jdbc.files.add(row);
        return row;
    }

    private Map<String, Object> folder(Long id, Long userId, String name, Long parentId, boolean trash) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("path_id", id);
        row.put("path_user_id", userId);
        row.put("path_name", name);
        row.put("parent_id", parentId);
        row.put("trash", trash);
        jdbc.folders.add(row);
        return row;
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchFindsOwnFilesByName() {
        file(1L, 4L, "项目周会纪要.md", "md", "/2027/01/liming/a.md", 120L, false);
        file(2L, 4L, "报销制度.txt", "txt", "/2027/01/liming/b.txt", 90L, false);
        file(3L, 5L, "项目周会纪要-他人.md", "md", "/2027/01/xiaoluo/c.md", 100L, false);
        file(4L, 4L, "项目周会纪要-已删.md", "md", "/2027/01/liming/d.md", 100L, true);

        Map<String, Object> result = service.search(4L, "周会");
        assertEquals(Boolean.TRUE, result.get("success"));
        assertEquals(1, result.get("total"));
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.get("items");
        assertEquals("项目周会纪要.md", items.get(0).get("name"));
        assertEquals("项目资料", items.get(0).get("folder"));
        assertEquals(8L, items.get(0).get("pathId"));

        Map<String, Object> empty = service.search(4L, "  ");
        assertEquals(Boolean.TRUE, empty.get("success"));
        assertEquals(0, empty.get("total"));
    }

    @Test
    void renameFileValidatesAndUpdatesNameAndSuffix() {
        file(1L, 4L, "旧纪要.md", "md", "/2027/01/liming/a.md", 120L, false);

        assertEquals("请输入新的文件名称", service.renameFile(4L, 1L, "  ").get("message"));
        assertTrue(String.valueOf(service.renameFile(4L, 1L, repeat("长", 130)).get("message")).contains("不能超过 120"));
        assertEquals("文件名称不能包含斜杠", service.renameFile(4L, 1L, "a/b.txt").get("message"));
        assertEquals("文件不存在或无权修改", service.renameFile(5L, 1L, "新名字.txt").get("message"));

        Map<String, Object> result = service.renameFile(4L, 1L, "周会纪要.txt");
        assertEquals(Boolean.TRUE, result.get("success"));
        assertEquals("文件已重命名为「周会纪要.txt」", result.get("message"));
        assertEquals("周会纪要.txt", jdbc.files.get(0).get("file_name"));
        assertEquals("txt", jdbc.files.get(0).get("file_shuffix"));
    }

    @Test
    void renameFolderValidatesOwnershipAndRoot() {
        folder(1L, 4L, "根目录", 1L, false);
        folder(8L, 4L, "旧文件夹", 1L, false);
        folder(9L, 4L, "子文件夹", 8L, false);

        assertEquals("文件夹不存在或无权修改", service.renameFolder(5L, 9L, "新名称").get("message"));
        assertEquals("不能重命名根目录", service.renameFolder(4L, 1L, "新根目录").get("message"));
        assertEquals("请输入新的文件夹名称", service.renameFolder(4L, 9L, "").get("message"));

        Map<String, Object> result = service.renameFolder(4L, 9L, "新名称");
        assertEquals(Boolean.TRUE, result.get("success"));
        assertEquals("文件夹已重命名为「新名称」", result.get("message"));
        assertEquals("新名称", jdbc.folders.get(2).get("path_name"));
    }

    @Test
    void previewTextImageUnsupportedAndOwnership() throws Exception {
        Path dir = tempDir.resolve("2027/01/liming");
        Files.createDirectories(dir);
        Files.write(dir.resolve("notes.md"), "# 周会纪要\n- 进度同步".getBytes(StandardCharsets.UTF_8));
        Files.write(dir.resolve("logo.png"), new byte[] { 1, 2, 3, 4, 5 });
        Files.write(dir.resolve("archive.zip"), new byte[] { 9, 9 });
        Files.write(dir.resolve("big.txt"), new byte[150 * 1024]);

        file(1L, 4L, "notes.md", "md", "/2027/01/liming/notes.md", 20L, false);
        file(2L, 4L, "logo.png", "png", "/2027/01/liming/logo.png", 5L, false);
        file(3L, 4L, "archive.zip", "zip", "/2027/01/liming/archive.zip", 2L, false);
        file(4L, 4L, "big.txt", "txt", "/2027/01/liming/big.txt", 153600L, false);
        file(5L, 4L, "missing.txt", "txt", "/2027/01/liming/missing.txt", 10L, false);
        file(6L, 4L, "escape.txt", "txt", "/../secret.txt", 10L, false);

        Map<String, Object> text = service.preview(4L, 1L);
        assertEquals(Boolean.TRUE, text.get("success"));
        assertEquals("text", text.get("kind"));
        assertTrue(String.valueOf(text.get("content")).contains("周会纪要"));
        assertEquals(Boolean.FALSE, text.get("truncated"));

        Map<String, Object> big = service.preview(4L, 4L);
        assertEquals("text", big.get("kind"));
        assertEquals(Boolean.TRUE, big.get("truncated"));

        Map<String, Object> image = service.preview(4L, 2L);
        assertEquals("image", image.get("kind"));
        assertTrue(String.valueOf(image.get("url")).startsWith("data:image/png;base64,"));

        Map<String, Object> unsupported = service.preview(4L, 3L);
        assertEquals(Boolean.TRUE, unsupported.get("success"));
        assertEquals("unsupported", unsupported.get("kind"));
        assertEquals("该文件类型暂不支持在线预览，请下载查看", unsupported.get("message"));

        assertFalse(Boolean.TRUE.equals(service.preview(5L, 1L).get("success")));
        assertEquals("文件不存在或无权预览", service.preview(5L, 1L).get("message"));
        assertEquals("文件已丢失，请重新上传", service.preview(4L, 5L).get("message"));
        assertEquals("文件已丢失，请重新上传", service.preview(4L, 6L).get("message"));
    }

    private String repeat(String text, int times) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < times; i++) {
            sb.append(text);
        }
        return sb.toString();
    }
}
