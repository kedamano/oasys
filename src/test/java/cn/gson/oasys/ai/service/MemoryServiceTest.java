package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

class MemoryServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> rows = new ArrayList<>();
        long nextId = 1;

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            List<Map<String, Object>> out = new ArrayList<>();
            if (sql.contains("SELECT id FROM ai_user_memory WHERE user_id = ? AND content = ?")) {
                for (Map<String, Object> row : rows) {
                    if (row.get("user_id").equals(args[0]) && row.get("content").equals(args[1])) {
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.contains("SELECT content FROM ai_user_memory")) {
                int limit = 10;
                int idx = sql.indexOf("LIMIT ");
                if (idx >= 0) {
                    limit = Integer.parseInt(sql.substring(idx + 6).trim());
                }
                for (int i = rows.size() - 1; i >= 0 && out.size() < limit; i--) {
                    Map<String, Object> row = rows.get(i);
                    if (row.get("user_id").equals(args[0])) {
                        out.add(row);
                    }
                }
                return out;
            }
            for (int i = rows.size() - 1; i >= 0; i--) {
                Map<String, Object> row = rows.get(i);
                if (row.get("user_id").equals(args[0])) {
                    out.add(row);
                }
            }
            return out;
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (sql.contains("COUNT(*)")) {
                int count = 0;
                for (Map<String, Object> row : rows) {
                    if (row.get("user_id").equals(args[0])) {
                        count++;
                    }
                }
                return requiredType.cast(Integer.valueOf(count));
            }
            if (sql.contains("LAST_INSERT_ID()")) {
                return requiredType.cast(Long.valueOf(nextId - 1));
            }
            return null;
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType) {
            return queryForObject(sql, requiredType, new Object[0]);
        }

        @Override
        public int update(String sql, Object... args) {
            if (sql.startsWith("INSERT INTO ai_user_memory")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", nextId++);
                row.put("user_id", args[0]);
                row.put("content", args[1]);
                row.put("source", args[2]);
                row.put("created_at", Timestamp.valueOf(LocalDateTime.of(2026, 12, 29, 10, 0)));
                row.put("updated_at", Timestamp.valueOf(LocalDateTime.of(2026, 12, 29, 10, 0)));
                rows.add(row);
                return 1;
            }
            if (sql.startsWith("UPDATE ai_user_memory SET updated_at")) {
                for (Map<String, Object> row : rows) {
                    if (row.get("id").equals(args[0]) && row.get("user_id").equals(args[1])) {
                        row.put("updated_at", Timestamp.valueOf(LocalDateTime.of(2026, 12, 29, 11, 0)));
                        return 1;
                    }
                }
                return 0;
            }
            if (sql.startsWith("DELETE FROM ai_user_memory WHERE id = ? AND user_id = ?")) {
                for (int i = 0; i < rows.size(); i++) {
                    Map<String, Object> row = rows.get(i);
                    if (row.get("id").equals(args[0]) && row.get("user_id").equals(args[1])) {
                        rows.remove(i);
                        return 1;
                    }
                }
                return 0;
            }
            if (sql.startsWith("DELETE FROM ai_user_memory WHERE user_id = ?")) {
                int before = rows.size();
                rows.removeIf(row -> row.get("user_id").equals(args[0]));
                return before - rows.size();
            }
            return 0;
        }
    }

    private FakeJdbc jdbc;
    private MemoryService service;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        service = new MemoryService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
    }

    @Test
    void addRejectsEmptyAndTooLongContent() {
        Map<String, Object> empty = service.add(5L, "   ", "manual");
        assertEquals(false, empty.get("success"));
        assertTrue(String.valueOf(empty.get("message")).contains("不能为空"));

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 201; i++) {
            sb.append('字');
        }
        Map<String, Object> tooLong = service.add(5L, sb.toString(), "manual");
        assertEquals(false, tooLong.get("success"));
        assertTrue(String.valueOf(tooLong.get("message")).contains("200"));
        assertEquals(0, jdbc.rows.size());
    }

    @Test
    void addTrimsCollapsesWhitespaceAndDefaultsSource() {
        Map<String, Object> result = service.add(5L, "  我偏好   简洁的列表回复\n", "unknown");
        assertEquals(true, result.get("success"));
        assertEquals(1L, result.get("id"));
        assertEquals("我偏好 简洁的列表回复", jdbc.rows.get(0).get("content"));
        assertEquals("manual", jdbc.rows.get(0).get("source"));
        assertTrue(String.valueOf(result.get("message")).startsWith("已记住："));
    }

    @Test
    void addDeduplicatesExistingMemory() {
        service.add(5L, "报销时提醒我核对发票抬头", "manual");
        Map<String, Object> second = service.add(5L, "报销时提醒我核对发票抬头", "assistant");
        assertEquals(true, second.get("success"));
        assertEquals(true, second.get("duplicate"));
        assertEquals(1, jdbc.rows.size());
        assertEquals("manual", jdbc.rows.get(0).get("source"));
    }

    @Test
    void addEnforcesMemoryLimit() {
        for (int i = 0; i < MemoryService.MAX_MEMORIES; i++) {
            service.add(5L, "记忆 " + i, "manual");
        }
        Map<String, Object> overflow = service.add(5L, "第 51 条", "manual");
        assertEquals(false, overflow.get("success"));
        assertTrue(String.valueOf(overflow.get("message")).contains(String.valueOf(MemoryService.MAX_MEMORIES)));
        assertEquals(MemoryService.MAX_MEMORIES, jdbc.rows.size());
    }

    @Test
    void removeAndClearOnlyAffectOwner() {
        service.add(5L, "记忆 A", "manual");
        service.add(6L, "记忆 B", "manual");
        Long firstId = (Long) jdbc.rows.get(0).get("id");

        Map<String, Object> wrongOwner = service.remove(6L, firstId);
        assertEquals(false, wrongOwner.get("success"));
        assertEquals(2, jdbc.rows.size());

        Map<String, Object> removed = service.remove(5L, firstId);
        assertEquals(true, removed.get("success"));
        assertEquals(1, jdbc.rows.size());

        Map<String, Object> cleared = service.clear(6L);
        assertEquals(true, cleared.get("success"));
        assertEquals(1, cleared.get("removed"));
        assertEquals(0, jdbc.rows.size());
    }

    @Test
    void listMapsSourceLabelsAndFormattedTimes() {
        service.add(5L, "手动添加的记忆", "manual");
        service.add(5L, "助理保存的记忆", "assistant");
        Map<String, Object> list = service.list(5L);
        assertEquals(true, list.get("success"));
        assertEquals(2, list.get("total"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) list.get("memories");
        assertEquals(2, items.size());
        boolean sawAssistant = false;
        boolean sawManual = false;
        for (Map<String, Object> item : items) {
            if ("assistant".equals(item.get("source"))) {
                sawAssistant = true;
                assertEquals("AI 助理", item.get("sourceLabel"));
            } else {
                sawManual = true;
                assertEquals("手动添加", item.get("sourceLabel"));
            }
            assertEquals("2026-12-29 10:00", item.get("updatedAt"));
        }
        assertTrue(sawAssistant && sawManual);
    }

    @Test
    void promptBlockIsEmptyWithoutMemoryAndFormattedWithMemory() {
        assertEquals("", service.promptBlock(5L));
        service.add(5L, "审批报销时关注发票抬头与税号", "manual");
        service.add(5L, "回复尽量简洁，使用要点列表", "assistant");
        String block = service.promptBlock(5L);
        assertTrue(block.startsWith("用户长期记忆"));
        assertTrue(block.contains("- 审批报销时关注发票抬头与税号"));
        assertTrue(block.contains("- 回复尽量简洁，使用要点列表"));
    }

    @Test
    void promptBlockCapsAtTenItemsAndCharBudget() {
        for (int i = 0; i < 14; i++) {
            service.add(5L, "记忆条目 " + i, "manual");
        }
        String block = service.promptBlock(5L);
        String[] lines = block.split("\n");
        assertEquals(11, lines.length);
        long bulletLines = 0;
        for (String line : lines) {
            if (line.startsWith("- ")) {
                bulletLines++;
            }
        }
        assertEquals(10, bulletLines);
    }

    @Test
    void promptBlockReturnsEmptyWhenDatabaseFails() {
        MemoryService broken = new MemoryService();
        ReflectionTestUtils.setField(broken, "jdbc", new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                throw new IllegalStateException("db down");
            }
        });
        assertEquals("", broken.promptBlock(5L));
        assertFalse(broken.promptBlock(5L).contains("用户长期记忆"));
    }
}
