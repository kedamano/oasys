package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

class OperationLogServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> rows = new ArrayList<>();
        boolean failInsert = false;
        long nextId = 1;

        @Override
        public int update(String sql, Object... args) {
            if (failInsert) {
                throw new RuntimeException("db down");
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", nextId++);
            row.put("user_id", args[0]);
            row.put("user_name", args[1]);
            row.put("module", args[2]);
            row.put("action", args[3]);
            row.put("target", args[4]);
            row.put("detail", args[5]);
            row.put("ip", args[6]);
            row.put("created_at", Timestamp.valueOf(LocalDateTime.now()));
            rows.add(row);
            return 1;
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType) {
            return queryForObject(sql, requiredType, new Object[0]);
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (sql.contains("COUNT(*)")) {
                return requiredType.cast((long) rows.size());
            }
            return null;
        }

        @Override
        public <T> List<T> queryForList(String sql, Class<T> elementType) {
            return queryForList(sql, elementType, new Object[0]);
        }

        @Override
        public <T> List<T> queryForList(String sql, Class<T> elementType, Object... args) {
            List<T> result = new ArrayList<>();
            if (sql.contains("SELECT real_name FROM aoa_user")) {
                result.add(elementType.cast("小罗"));
            } else if (sql.contains("SELECT DISTINCT module")) {
                result.add(elementType.cast("用户管理"));
            }
            return result;
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            return new ArrayList<>(rows);
        }
    }

    private FakeJdbc jdbc;
    private OperationLogService service;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        service = new OperationLogService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
    }

    @Test
    void recordsOperationWithUserName() {
        service.record(5L, "用户管理", "创建用户", "soli（小罗）", "角色ID：4");

        assertEquals(1, jdbc.rows.size());
        Map<String, Object> row = jdbc.rows.get(0);
        assertEquals(5L, row.get("user_id"));
        assertEquals("小罗", row.get("user_name"));
        assertEquals("用户管理", row.get("module"));
        assertEquals("创建用户", row.get("action"));
        assertEquals("soli（小罗）", row.get("target"));
        assertEquals("角色ID：4", row.get("detail"));
    }

    @Test
    void truncatesLongFields() {
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 600; i++) {
            longText.append("长");
        }
        service.record(5L, "流程模板", "更新", longText.toString(), longText.toString());

        Map<String, Object> row = jdbc.rows.get(0);
        assertEquals(200, String.valueOf(row.get("target")).length());
        assertEquals(500, String.valueOf(row.get("detail")).length());
    }

    @Test
    void recordNeverThrowsWhenDatabaseFails() {
        jdbc.failInsert = true;
        service.record(5L, "用户管理", "删除用户", "#9", "");
        assertTrue(jdbc.rows.isEmpty());
    }

    @Test
    void listsLogsWithPaginationAndModules() {
        service.record(5L, "用户管理", "创建用户", "soli", "");
        service.record(5L, "流程模板", "更新", "请假审批", "");

        Map<String, Object> result = service.list("用户管理", "soli", 1, 20);

        assertEquals(true, result.get("success"));
        assertEquals(2L, result.get("total"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.get("items");
        assertEquals(2, items.size());
        assertEquals("小罗", items.get(0).get("userName"));
        @SuppressWarnings("unchecked")
        List<String> modules = (List<String>) result.get("modules");
        assertEquals(1, modules.size());
        assertEquals("用户管理", modules.get(0));
    }
}
