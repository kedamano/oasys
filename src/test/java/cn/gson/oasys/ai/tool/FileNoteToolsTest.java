package cn.gson.oasys.ai.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.FileService;
import cn.gson.oasys.ai.service.WorkspaceNoteService;

class FileNoteToolsTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> files = new ArrayList<>();
        final List<Map<String, Object>> catalogs = new ArrayList<>();
        final List<Map<String, Object>> notes = new ArrayList<>();
        long nextNoteId = 300;
        long lastInsertId = 0;

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            List<Map<String, Object>> out = new ArrayList<>();
            if (sql.contains("FROM aoa_file_list f LEFT JOIN aoa_file_path p")) {
                String kw = String.valueOf(args[1]).replace("%", "");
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
            if (sql.startsWith("SELECT file_name, file_path, file_shuffix, content_type, size FROM aoa_file_list")) {
                for (Map<String, Object> file : files) {
                    if (toLong(file.get("file_id")) == toLong(args[0])
                            && toLong(file.get("file_user_id")) == toLong(args[1])
                            && !Boolean.TRUE.equals(file.get("trash"))) {
                        out.add(file);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT catalog_id, catalog_name FROM aoa_catalog WHERE cata_user_id = ? AND catalog_name = ?")) {
                for (Map<String, Object> catalog : catalogs) {
                    if (toLong(catalog.get("cata_user_id")) == toLong(args[0])
                            && String.valueOf(catalog.get("catalog_name")).equals(String.valueOf(args[1]))) {
                        out.add(catalog);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT catalog_id, catalog_name FROM aoa_catalog WHERE cata_user_id = ? AND catalog_id = ?")) {
                for (Map<String, Object> catalog : catalogs) {
                    if (toLong(catalog.get("cata_user_id")) == toLong(args[0])
                            && toLong(catalog.get("catalog_id")) == toLong(args[1])) {
                        out.add(catalog);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT n.note_id AS id, n.title, n.content, c.catalog_name AS catalogName")) {
                String keyword = String.valueOf(args[1]);
                String kw = String.valueOf(args[2]).replace("%", "");
                for (Map<String, Object> note : notes) {
                    if (toLong(note.get("createman_id")) != toLong(args[0])) {
                        continue;
                    }
                    boolean match = keyword.isEmpty()
                            || String.valueOf(note.get("title")).contains(kw)
                            || String.valueOf(note.get("content")).contains(kw);
                    if (match) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("id", note.get("note_id"));
                        row.put("title", note.get("title"));
                        row.put("content", note.get("content"));
                        row.put("catalogName", note.get("catalogName"));
                        row.put("statusName", note.get("statusName"));
                        row.put("time", note.get("time"));
                        out.add(row);
                    }
                }
                int limit = toInt(args[4]);
                return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
            }
            return out;
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType) {
            return queryForObject(sql, requiredType, new Object[0]);
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (sql.startsWith("SELECT LAST_INSERT_ID()")) {
                return requiredType.cast(lastInsertId);
            }
            return null;
        }

        @Override
        public int update(String sql, Object... args) {
            if (sql.startsWith("INSERT INTO aoa_note_list")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("note_id", nextNoteId++);
                row.put("title", args[0]);
                row.put("content", args[1]);
                row.put("status_id", args[2]);
                row.put("catalog_id", args[3]);
                row.put("createman_id", args[4]);
                String catalogName = "";
                for (Map<String, Object> catalog : catalogs) {
                    if (args[3] != null && toLong(catalog.get("catalog_id")) == toLong(args[3])) {
                        catalogName = String.valueOf(catalog.get("catalog_name"));
                    }
                }
                row.put("catalogName", catalogName);
                row.put("statusName", toLong(args[2]) == 9L ? "重要" : "一般");
                row.put("time", Timestamp.valueOf("2027-01-01 17:10:00"));
                notes.add(row);
                lastInsertId = toLong(row.get("note_id"));
                return 1;
            }
            return 0;
        }

        private int toInt(Object value) {
            if (value instanceof Number) {
                return ((Number) value).intValue();
            }
            return Integer.parseInt(String.valueOf(value).trim());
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
    private FileService fileService;
    private WorkspaceNoteService noteService;
    private SearchFilesTool searchFilesTool;
    private ReadFileTool readFileTool;
    private SearchNotesTool searchNotesTool;
    private CreateNoteTool createNoteTool;
    private ToolContext context;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        fileService = new FileService();
        ReflectionTestUtils.setField(fileService, "jdbc", jdbc);
        ReflectionTestUtils.setField(fileService, "fileRoot", tempDir.toString());
        noteService = new WorkspaceNoteService();
        ReflectionTestUtils.setField(noteService, "jdbc", jdbc);
        searchFilesTool = new SearchFilesTool();
        ReflectionTestUtils.setField(searchFilesTool, "fileService", fileService);
        readFileTool = new ReadFileTool();
        ReflectionTestUtils.setField(readFileTool, "fileService", fileService);
        searchNotesTool = new SearchNotesTool();
        ReflectionTestUtils.setField(searchNotesTool, "jdbc", jdbc);
        createNoteTool = new CreateNoteTool();
        ReflectionTestUtils.setField(createNoteTool, "noteService", noteService);
        context = new ToolContext(4L, 1L, "李明");
    }

    private Map<String, Object> file(Long id, Long userId, String name, String suffix, String relative, boolean trash)
            throws Exception {
        Path target = tempDir.resolve(relative);
        Files.createDirectories(target.getParent());
        String text = "# 项目周会纪要\n确认进度同步方案";
        byte[] bytes = "png".equals(suffix) ? new byte[] { 1, 2, 3, 4, 5 } : text.getBytes(StandardCharsets.UTF_8);
        Files.write(target, bytes);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("file_id", id);
        row.put("file_user_id", userId);
        row.put("file_name", name);
        row.put("file_shuffix", suffix);
        row.put("file_path", relative);
        row.put("content_type", "text/plain");
        row.put("size", (long) bytes.length);
        row.put("upload_time", Timestamp.valueOf("2027-01-01 10:00:00"));
        row.put("path_id", 8L);
        row.put("trash", trash);
        row.put("folder", "项目资料");
        jdbc.files.add(row);
        return row;
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchFilesAndReadFileContent() throws Exception {
        file(1L, 4L, "项目周会纪要.md", "md", "2027/01/liming/a.md", false);
        file(2L, 4L, "项目周会纪要-图片.png", "png", "2027/01/liming/b.png", false);
        file(3L, 5L, "项目周会纪要-他人.md", "md", "2027/01/xiaoluo/c.md", false);
        file(4L, 4L, "项目周会纪要-已删.md", "md", "2027/01/liming/d.md", true);
        file(5L, 4L, "合同扫描.pdf", "pdf", "2027/01/liming/e.pdf", false);

        JSONObject args = new JSONObject();
        args.put("keyword", "周会");
        ToolResult search = searchFilesTool.execute(context, args);
        assertTrue(search.isSuccess());
        assertEquals("找到 2 个与「周会」相关的文件", search.getSummary());
        Map<String, Object> data = (Map<String, Object>) search.getData();
        assertEquals(2, data.get("total"));
        List<Map<String, Object>> items = (List<Map<String, Object>>) data.get("items");
        assertEquals("项目周会纪要.md", items.get(0).get("name"));
        assertEquals("项目资料", items.get(0).get("folder"));

        JSONObject limited = new JSONObject();
        limited.put("keyword", "周会");
        limited.put("limit", 1);
        assertEquals(1, ((List<?>) ((Map<String, Object>) searchFilesTool.execute(context, limited).getData()).get("items")).size());

        JSONObject none = new JSONObject();
        none.put("keyword", "不存在");
        ToolResult empty = searchFilesTool.execute(context, none);
        assertTrue(empty.isSuccess());
        assertEquals("没有找到名称包含「不存在」的文件", empty.getSummary());
        assertThrows(IllegalArgumentException.class, () -> searchFilesTool.execute(context, new JSONObject()));

        JSONObject readArgs = new JSONObject();
        readArgs.put("file_id", 1);
        ToolResult read = readFileTool.execute(context, readArgs);
        assertTrue(read.isSuccess());
        Map<String, Object> readData = (Map<String, Object>) read.getData();
        assertEquals("text", readData.get("kind"));
        assertTrue(String.valueOf(readData.get("content")).contains("确认进度同步方案"));
        assertEquals(Boolean.FALSE, readData.get("truncated"));
        assertTrue(read.getSummary().startsWith("已读取文件「项目周会纪要.md」"));

        JSONObject imageArgs = new JSONObject();
        imageArgs.put("file_id", 2);
        ToolResult image = readFileTool.execute(context, imageArgs);
        assertTrue(image.isSuccess());
        Map<String, Object> imageData = (Map<String, Object>) image.getData();
        assertEquals("image", imageData.get("kind"));
        assertNull(imageData.get("url"));
        assertTrue(image.getSummary().contains("是图片"));

        JSONObject pdfArgs = new JSONObject();
        pdfArgs.put("file_id", 5);
        ToolResult pdf = readFileTool.execute(context, pdfArgs);
        assertFalse(pdf.isSuccess());
        assertTrue(pdf.getError().contains("暂不支持读取内容"));

        JSONObject otherArgs = new JSONObject();
        otherArgs.put("file_id", 3);
        ToolResult other = readFileTool.execute(context, otherArgs);
        assertFalse(other.isSuccess());
        assertEquals("文件不存在或无权预览", other.getError());

        ToolResult missing = readFileTool.execute(context, new JSONObject());
        assertFalse(missing.isSuccess());
        assertEquals("请提供文件 ID（file_id）", missing.getError());
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchNotesAndCreateNote() {
        jdbc.catalogs.add(catalog(1L, 4L, "工作"));
        jdbc.catalogs.add(catalog(2L, 4L, "个人"));
        jdbc.notes.add(note(101L, 4L, "周会待办", "联系客户确认需求\n准备周会材料", "工作", "一般"));
        jdbc.notes.add(note(102L, 4L, "读书笔记", "本周读完《原则》第三章", "个人", "重要"));
        jdbc.notes.add(note(103L, 5L, "周会待办-他人", "不应返回", "工作", "一般"));

        JSONObject searchArgs = new JSONObject();
        searchArgs.put("keyword", "周会");
        ToolResult search = searchNotesTool.execute(context, searchArgs);
        assertTrue(search.isSuccess());
        assertEquals("找到 1 条与「周会」相关的便签", search.getSummary());
        Map<String, Object> data = (Map<String, Object>) search.getData();
        List<Map<String, Object>> items = (List<Map<String, Object>>) data.get("items");
        assertEquals(1, items.size());
        assertEquals("周会待办", items.get(0).get("title"));
        assertEquals("工作", items.get(0).get("catalog"));

        ToolResult latest = searchNotesTool.execute(context, new JSONObject());
        assertTrue(latest.isSuccess());
        assertEquals("返回 2 条最近便签", latest.getSummary());

        JSONObject emptyTitle = new JSONObject();
        emptyTitle.put("title", "  ");
        ToolResult noTitle = createNoteTool.execute(context, emptyTitle);
        assertFalse(noTitle.isSuccess());
        assertEquals("请填写便签标题", noTitle.getError());

        JSONObject longTitle = new JSONObject();
        longTitle.put("title", repeat("长", 120));
        ToolResult tooLong = createNoteTool.execute(context, longTitle);
        assertFalse(tooLong.isSuccess());
        assertTrue(tooLong.getError().contains("不能超过 100"));

        JSONObject unknownCatalog = new JSONObject();
        unknownCatalog.put("title", "测试便签");
        unknownCatalog.put("catalog", "不存在的分类");
        ToolResult badCatalog = createNoteTool.execute(context, unknownCatalog);
        assertFalse(badCatalog.isSuccess());
        assertEquals("便签分类不存在：不存在的分类", badCatalog.getError());

        JSONObject createArgs = new JSONObject();
        createArgs.put("title", "客户沟通要点");
        createArgs.put("content", "1. 确认需求范围\n2. 下周三前提交方案");
        createArgs.put("catalog", "工作");
        createArgs.put("important", true);
        ToolResult created = createNoteTool.execute(context, createArgs);
        assertTrue(created.isSuccess());
        assertEquals("已新建便签「客户沟通要点」（分类：工作）", created.getSummary());
        Map<String, Object> createdData = (Map<String, Object>) created.getData();
        assertEquals(300L, createdData.get("id"));
        assertEquals(9L, createdData.get("statusId"));
        assertEquals(1L, createdData.get("catalogId"));
        Map<String, Object> saved = jdbc.notes.get(jdbc.notes.size() - 1);
        assertEquals("客户沟通要点", saved.get("title"));
        assertEquals(4L, saved.get("createman_id"));
        assertEquals(1L, saved.get("catalog_id"));
        assertEquals(9L, saved.get("status_id"));

        JSONObject plain = new JSONObject();
        plain.put("title", "随手记");
        ToolResult plainCreated = createNoteTool.execute(context, plain);
        assertTrue(plainCreated.isSuccess());
        assertEquals("已新建便签「随手记」", plainCreated.getSummary());
        Map<String, Object> plainData = (Map<String, Object>) plainCreated.getData();
        assertEquals(8L, plainData.get("statusId"));
        assertNull(plainData.get("catalogId"));
    }

    @Test
    void toolMetadataMatchesPermissions() {
        assertEquals("search_files", searchFilesTool.name());
        assertEquals("read_file", readFileTool.name());
        assertEquals("search_notes", searchNotesTool.name());
        assertEquals("create_note", createNoteTool.name());
        assertFalse(searchFilesTool.requiresConfirmation());
        assertFalse(readFileTool.requiresConfirmation());
        assertFalse(searchNotesTool.requiresConfirmation());
        assertTrue(createNoteTool.requiresConfirmation());
    }

    private static Map<String, Object> catalog(Long id, Long userId, String name) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("catalog_id", id);
        row.put("cata_user_id", userId);
        row.put("catalog_name", name);
        return row;
    }

    private static Map<String, Object> note(Long id, Long userId, String title, String content, String catalog, String status) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("note_id", id);
        row.put("createman_id", userId);
        row.put("title", title);
        row.put("content", content);
        row.put("catalogName", catalog);
        row.put("statusName", status);
        row.put("time", Timestamp.valueOf("2027-01-01 16:00:00"));
        return row;
    }

    private static String repeat(String value, int count) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < count; i++) {
            builder.append(value);
        }
        return builder.toString();
    }
}
