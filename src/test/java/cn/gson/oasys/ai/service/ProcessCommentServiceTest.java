package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

class ProcessCommentServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> processes = new ArrayList<>();
        final List<Map<String, Object>> users = new ArrayList<>();
        final List<Map<String, Object>> reviewers = new ArrayList<>();
        final List<Map<String, Object>> assignees = new ArrayList<>();
        final List<Map<String, Object>> comments = new ArrayList<>();
        final List<Map<String, Object>> notices = new ArrayList<>();
        final List<Map<String, Object>> relations = new ArrayList<>();
        long nextCommentId = 1;
        long nextNoticeId = 100;

        @Override
        public List<Map<String, Object>> queryForList(String sql) {
            return queryForList(sql, new Object[0]);
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            if (sql.startsWith("SELECT process_id, process_name, process_user_id, status_id FROM aoa_process_list WHERE process_id = ?")) {
                return filter(processes, "process_id", args[0]);
            }
            if (sql.startsWith("SELECT c.id, c.user_id, c.content, c.created_at")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> row : comments) {
                    if (toLong(row.get("process_id")).equals(toLong(args[0]))) {
                        Map<String, Object> copy = new LinkedHashMap<>(row);
                        copy.put("author", userName(row.get("user_id")));
                        out.add(copy);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT id, process_id, user_id, content FROM ai_process_comment WHERE id = ? AND process_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> row : comments) {
                    if (toLong(row.get("id")).equals(toLong(args[0])) && toLong(row.get("process_id")).equals(toLong(args[1]))) {
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT role_id FROM aoa_user WHERE user_id = ?")) {
                for (Map<String, Object> user : users) {
                    if (toLong(user.get("user_id")).equals(toLong(args[0]))) {
                        return new ArrayList<>(java.util.Collections.singletonList(
                                java.util.Collections.singletonMap("role_id", user.get("role_id"))));
                    }
                }
                return new ArrayList<>();
            }
            if (sql.startsWith("SELECT DISTINCT user_id FROM aoa_reviewed WHERE pro_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> row : reviewers) {
                    if (toLong(row.get("pro_id")).equals(toLong(args[0])) && toInt(row.get("del")) == 0) {
                        Map<String, Object> copy = new LinkedHashMap<>();
                        copy.put("user_id", row.get("user_id"));
                        out.add(copy);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT real_name FROM aoa_user WHERE user_id = ?")) {
                for (Map<String, Object> user : users) {
                    if (toLong(user.get("user_id")).equals(toLong(args[0]))) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("real_name", user.get("real_name"));
                        return new ArrayList<>(java.util.Collections.singletonList(row));
                    }
                }
                return new ArrayList<>();
            }
            return new ArrayList<>();
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType) {
            if (sql.startsWith("SELECT LAST_INSERT_ID()")) {
                return requiredType.cast(nextNoticeId - 1);
            }
            return null;
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (sql.startsWith("SELECT COUNT(*) FROM aoa_reviewed WHERE pro_id = ? AND user_id = ?")) {
                int count = 0;
                for (Map<String, Object> row : reviewers) {
                    if (toLong(row.get("pro_id")).equals(toLong(args[0])) && toLong(row.get("user_id")).equals(toLong(args[1]))
                            && toInt(row.get("del")) == 0) {
                        count++;
                    }
                }
                return requiredType.cast(count);
            }
            if (sql.startsWith("SELECT COUNT(*) FROM ai_workflow_task WHERE process_id = ? AND assignee_id = ?")) {
                int count = 0;
                for (Map<String, Object> row : assignees) {
                    if (toLong(row.get("process_id")).equals(toLong(args[0]))
                            && toLong(row.get("assignee_id")).equals(toLong(args[1]))) {
                        count++;
                    }
                }
                return requiredType.cast(count);
            }
            return null;
        }

        @Override
        public int update(String sql, Object... args) {
            if (sql.startsWith("INSERT INTO ai_process_comment")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", nextCommentId++);
                row.put("process_id", args[0]);
                row.put("user_id", args[1]);
                row.put("content", args[2]);
                row.put("created_at", "2027-01-01 15:30");
                comments.add(row);
                return 1;
            }
            if (sql.startsWith("DELETE FROM ai_process_comment WHERE id = ? AND process_id = ?")) {
                long id = toLong(args[0]);
                long processId = toLong(args[1]);
                boolean removed = comments.removeIf(row -> toLong(row.get("id")) == id && toLong(row.get("process_id")) == processId);
                return removed ? 1 : 0;
            }
            if (sql.startsWith("INSERT INTO aoa_notice_list")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("notice_id", nextNoticeId++);
                row.put("title", args[0]);
                row.put("content", args[1]);
                row.put("user_id", args[2]);
                notices.add(row);
                return 1;
            }
            if (sql.startsWith("INSERT INTO aoa_notice_user_relation")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("notice_id", args[0]);
                row.put("user_id", args[1]);
                relations.add(row);
                return 1;
            }
            return 0;
        }

        private List<Map<String, Object>> filter(List<Map<String, Object>> rows, String key, Object value) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                if (toLong(row.get(key)).equals(toLong(value))) {
                    out.add(row);
                }
            }
            return out;
        }

        private String userName(Object userId) {
            for (Map<String, Object> user : users) {
                if (toLong(user.get("user_id")).equals(toLong(userId))) {
                    return String.valueOf(user.get("real_name"));
                }
            }
            return "";
        }

        private Long toLong(Object value) {
            if (value instanceof Number) {
                return ((Number) value).longValue();
            }
            return Long.parseLong(String.valueOf(value).trim());
        }

        private int toInt(Object value) {
            if (value == null) {
                return 0;
            }
            if (value instanceof Number) {
                return ((Number) value).intValue();
            }
            return Integer.parseInt(String.valueOf(value).trim());
        }
    }

    private FakeJdbc jdbc;
    private ProcessCommentService service;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        service = new ProcessCommentService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);

        jdbc.users.add(user(1L, "小明", 1L));
        jdbc.users.add(user(4L, "李明", 4L));
        jdbc.users.add(user(5L, "小罗", 4L));
        jdbc.users.add(user(6L, "小红", 4L));
        jdbc.users.add(user(10L, "无双", 5L));
        jdbc.users.add(user(11L, "小张", 5L));
        Map<String, Object> process = new LinkedHashMap<>();
        process.put("process_id", 8L);
        process.put("process_name", "小张的请假申请");
        process.put("process_user_id", 11L);
        process.put("status_id", 24L);
        jdbc.processes.add(process);
        jdbc.reviewers.add(reviewer(8L, 5L, 0));
        jdbc.reviewers.add(reviewer(8L, 6L, 0));
        jdbc.reviewers.add(reviewer(8L, 1L, 1));
        jdbc.assignees.add(assignee(8L, 6L));
    }

    private Map<String, Object> user(Long id, String name, Long roleId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("user_id", id);
        row.put("real_name", name);
        row.put("role_id", roleId);
        return row;
    }

    private Map<String, Object> reviewer(Long proId, Long userId, int del) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("pro_id", proId);
        row.put("user_id", userId);
        row.put("del", del);
        return row;
    }

    private Map<String, Object> assignee(Long processId, Long assigneeId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("process_id", processId);
        row.put("assignee_id", assigneeId);
        return row;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> comments(Map<String, Object> result) {
        return (List<Map<String, Object>>) result.get("comments");
    }

    @Test
    void listRequiresProcessAndAccess() {
        assertEquals("流程不存在", service.list(4L, 999L).get("message"));

        Map<String, Object> denied = service.list(10L, 8L);
        assertEquals(false, denied.get("success"));
        assertEquals("无权查看该流程讨论", denied.get("message"));

        assertEquals(true, service.list(11L, 8L).get("success"));
        assertEquals(true, service.list(5L, 8L).get("success"));
        assertEquals(true, service.list(6L, 8L).get("success"));
        assertEquals(true, service.list(1L, 8L).get("success"));
    }

    @Test
    void addValidatesAndNotifiesOtherParticipants() {
        assertEquals("请填写评论内容", service.add(11L, 8L, "  ").get("message"));
        assertEquals(false, service.add(11L, 8L, repeat("评", 600)).get("success"));
        assertTrue(jdbc.comments.isEmpty());

        Map<String, Object> added = service.add(11L, 8L, "补充说明：请假期间工作已交接给小罗");
        assertEquals(true, added.get("success"));
        assertEquals("评论已发布", added.get("message"));
        assertEquals(1, comments(added).size());
        assertEquals("小张", comments(added).get(0).get("author"));
        assertEquals("2027-01-01 15:30", comments(added).get(0).get("createdAt"));

        assertEquals(1, jdbc.notices.size());
        assertEquals("【审批讨论】小张的请假申请", jdbc.notices.get(0).get("title"));
        assertTrue(String.valueOf(jdbc.notices.get(0).get("content")).contains("小张 在「小张的请假申请」下评论"));
        assertEquals(2, jdbc.relations.size());
        List<Long> recipients = new ArrayList<>();
        for (Map<String, Object> relation : jdbc.relations) {
            recipients.add(((Number) relation.get("user_id")).longValue());
        }
        assertTrue(recipients.contains(5L));
        assertTrue(recipients.contains(6L));
        assertTrue(!recipients.contains(11L));

        jdbc.notices.clear();
        jdbc.relations.clear();
        Map<String, Object> adminComment = service.add(1L, 8L, "请补充医院证明");
        assertEquals(true, adminComment.get("success"));
        assertEquals(1, jdbc.notices.size());
        assertEquals(3, jdbc.relations.size());
        List<Long> adminRecipients = new ArrayList<>();
        for (Map<String, Object> relation : jdbc.relations) {
            adminRecipients.add(((Number) relation.get("user_id")).longValue());
        }
        assertTrue(adminRecipients.contains(11L));
        assertTrue(adminRecipients.contains(5L));
        assertTrue(adminRecipients.contains(6L));
    }

    @Test
    void addRejectsOutsider() {
        Map<String, Object> denied = service.add(10L, 8L, "我来评论一下");
        assertEquals(false, denied.get("success"));
        assertEquals("无权评论该流程", denied.get("message"));
        assertTrue(jdbc.comments.isEmpty());
        assertTrue(jdbc.notices.isEmpty());
    }

    @Test
    void listReturnsCommentsWithCanManageFlag() {
        service.add(11L, 8L, "第一条评论");
        service.add(5L, 8L, "第二条评论");

        Map<String, Object> normal = service.list(11L, 8L);
        assertEquals(true, normal.get("success"));
        assertEquals(2, normal.get("total"));
        assertEquals(false, normal.get("canManage"));
        assertEquals("小张", comments(normal).get(0).get("author"));
        assertEquals("小罗", comments(normal).get(1).get("author"));

        Map<String, Object> admin = service.list(1L, 8L);
        assertEquals(true, admin.get("canManage"));
    }

    @Test
    void deleteRequiresAuthorOrAdmin() {
        service.add(11L, 8L, "申请人评论");
        service.add(5L, 8L, "审批人评论");

        Map<String, Object> denied = service.delete(11L, 8L, 2L);
        assertEquals(false, denied.get("success"));
        assertEquals("只能删除自己的评论", denied.get("message"));

        assertEquals("评论不存在", service.delete(11L, 8L, 999L).get("message"));

        Map<String, Object> own = service.delete(11L, 8L, 1L);
        assertEquals(true, own.get("success"));
        assertEquals("评论已删除", own.get("message"));
        assertEquals(1, comments(own).size());

        Map<String, Object> adminDelete = service.delete(1L, 8L, 2L);
        assertEquals(true, adminDelete.get("success"));
        assertEquals(0, comments(adminDelete).size());
        assertTrue(jdbc.comments.isEmpty());
    }

    private String repeat(String text, int times) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < times; i++) {
            sb.append(text);
        }
        return sb.toString();
    }
}
