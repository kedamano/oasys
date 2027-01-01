package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;

class TaskCollabServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> tasks = new ArrayList<>();
        final List<Map<String, Object>> receivers = new ArrayList<>();
        final List<Map<String, Object>> users = new ArrayList<>();
        final List<Map<String, Object>> subtasks = new ArrayList<>();
        final List<Map<String, Object>> comments = new ArrayList<>();
        final List<Map<String, Object>> logs = new ArrayList<>();
        long nextSubtaskId = 1;
        long nextCommentId = 1;

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            if (sql.contains("FROM aoa_task_list t") && sql.contains("WHERE t.task_id = ?")) {
                return filter(tasks, "task_id", args[0]);
            }
            if (sql.startsWith("SELECT st.id, st.title, st.done")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> row : subtasks) {
                    if (toLong(row.get("task_id")).equals(toLong(args[0]))) {
                        Map<String, Object> copy = new LinkedHashMap<>(row);
                        copy.put("creator", userName(row.get("created_by")));
                        out.add(copy);
                    }
                }
                out.sort((a, b) -> {
                    int cmp = Integer.compare(toInt(a.get("sort_order")), toInt(b.get("sort_order")));
                    return cmp != 0 ? cmp : Long.compare(toLong(a.get("id")), toLong(b.get("id")));
                });
                return out;
            }
            if (sql.startsWith("SELECT id, task_id, title, done FROM ai_task_subtask WHERE id = ? AND task_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> row : subtasks) {
                    if (toLong(row.get("id")).equals(toLong(args[0])) && toLong(row.get("task_id")).equals(toLong(args[1]))) {
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT c.id, c.user_id, c.content")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> row : comments) {
                    if (toLong(row.get("task_id")).equals(toLong(args[0]))) {
                        Map<String, Object> copy = new LinkedHashMap<>(row);
                        copy.put("author", userName(row.get("user_id")));
                        out.add(copy);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT id, task_id, user_id, content FROM ai_task_comment WHERE id = ? AND task_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> row : comments) {
                    if (toLong(row.get("id")).equals(toLong(args[0])) && toLong(row.get("task_id")).equals(toLong(args[1]))) {
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT logger_id, create_time, logger_ticking")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (int i = logs.size() - 1; i >= 0; i--) {
                    Map<String, Object> row = logs.get(i);
                    if (toLong(row.get("task_id")).equals(toLong(args[0]))) {
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT role_id FROM aoa_user WHERE user_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> user : users) {
                    if (toLong(user.get("user_id")).equals(toLong(args[0]))) {
                        out.add(Collections.singletonMap("role_id", user.get("role_id")));
                    }
                }
                return out;
            }
            return new ArrayList<>();
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (sql.startsWith("SELECT COUNT(*) FROM aoa_task_user WHERE task_id = ? AND task_recive_user_id = ?")) {
                int count = 0;
                for (Map<String, Object> row : receivers) {
                    if (toLong(row.get("task_id")).equals(toLong(args[0]))
                            && toLong(row.get("task_recive_user_id")).equals(toLong(args[1]))) {
                        count++;
                    }
                }
                return requiredType.cast(count);
            }
            if (sql.startsWith("SELECT COUNT(*) FROM ai_task_subtask WHERE task_id = ?")) {
                int count = 0;
                for (Map<String, Object> row : subtasks) {
                    if (toLong(row.get("task_id")).equals(toLong(args[0]))) {
                        count++;
                    }
                }
                return requiredType.cast(count);
            }
            if (sql.startsWith("SELECT COALESCE(MAX(sort_order), 0) FROM ai_task_subtask WHERE task_id = ?")) {
                long max = 0;
                for (Map<String, Object> row : subtasks) {
                    if (toLong(row.get("task_id")).equals(toLong(args[0]))) {
                        max = Math.max(max, toLong(row.get("sort_order")));
                    }
                }
                return requiredType.cast(max);
            }
            return null;
        }

        @Override
        public int update(String sql, Object... args) {
            if (sql.startsWith("INSERT INTO ai_task_subtask")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", nextSubtaskId++);
                row.put("task_id", args[0]);
                row.put("title", args[1]);
                row.put("done", 0);
                row.put("sort_order", args[2]);
                row.put("created_by", args[3]);
                row.put("created_at", "2027-01-01 15:00");
                row.put("done_at", null);
                subtasks.add(row);
                return 1;
            }
            if (sql.startsWith("UPDATE ai_task_subtask SET done = ?")) {
                long id = toLong(args[2]);
                long taskId = toLong(args[3]);
                for (Map<String, Object> row : subtasks) {
                    if (toLong(row.get("id")) == id && toLong(row.get("task_id")) == taskId) {
                        row.put("done", args[0]);
                        row.put("done_at", args[1]);
                        return 1;
                    }
                }
                return 0;
            }
            if (sql.startsWith("DELETE FROM ai_task_subtask WHERE id = ? AND task_id = ?")) {
                long id = toLong(args[0]);
                long taskId = toLong(args[1]);
                boolean removed = subtasks.removeIf(row -> toLong(row.get("id")) == id && toLong(row.get("task_id")) == taskId);
                return removed ? 1 : 0;
            }
            if (sql.startsWith("INSERT INTO ai_task_comment")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", nextCommentId++);
                row.put("task_id", args[0]);
                row.put("user_id", args[1]);
                row.put("content", args[2]);
                row.put("created_at", "2027-01-01 15:00");
                comments.add(row);
                return 1;
            }
            if (sql.startsWith("DELETE FROM ai_task_comment WHERE id = ? AND task_id = ?")) {
                long id = toLong(args[0]);
                long taskId = toLong(args[1]);
                boolean removed = comments.removeIf(row -> toLong(row.get("id")) == id && toLong(row.get("task_id")) == taskId);
                return removed ? 1 : 0;
            }
            return 0;
        }

        private String userName(Object userId) {
            for (Map<String, Object> user : users) {
                if (toLong(user.get("user_id")).equals(toLong(userId))) {
                    return String.valueOf(user.get("real_name"));
                }
            }
            return "";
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

        private Long toLong(Object value) {
            if (value instanceof Number) {
                return ((Number) value).longValue();
            }
            return Long.parseLong(String.valueOf(value).trim());
        }

        private int toInt(Object value) {
            if (value instanceof Number) {
                return ((Number) value).intValue();
            }
            return Integer.parseInt(String.valueOf(value).trim());
        }
    }

    private FakeJdbc jdbc;
    private LlmClient llmClient;
    private PromptService promptService;
    private TaskCollabService service;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        llmClient = mock(LlmClient.class);
        when(llmClient.isConfigured()).thenReturn(false);
        promptService = mock(PromptService.class);
        service = new TaskCollabService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        ReflectionTestUtils.setField(service, "llmClient", llmClient);
        ReflectionTestUtils.setField(service, "promptService", promptService);

        jdbc.users.add(user(4L, "李明", 4L));
        jdbc.users.add(user(5L, "小罗", 4L));
        jdbc.users.add(user(10L, "无双", 5L));
        jdbc.tasks.add(task(33L, "整理年度预算评审材料", 5L, "进行中", "公事", "小罗", "李明", "收集各部门预算数据；核对差异并输出评审报告", 4L));
        jdbc.receivers.add(receiver(33L, 4L));
    }

    private Map<String, Object> user(Long id, String name, Long roleId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("user_id", id);
        row.put("real_name", name);
        row.put("role_id", roleId);
        return row;
    }

    private Map<String, Object> task(Long id, String title, Long statusId, String status, String type, String publisher,
            String assignees, String description, Long publisherId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("task_id", id);
        row.put("title", title);
        row.put("status_id", statusId);
        row.put("status_name", status);
        row.put("type_name", type);
        row.put("publisher", publisher);
        row.put("assignees", assignees);
        row.put("description", description);
        row.put("star_time", "2026-12-28 09:00");
        row.put("end_time", "2027-01-05 18:00");
        row.put("publish_time", "2026-12-27 17:00");
        row.put("task_push_user_id", publisherId);
        return row;
    }

    private Map<String, Object> receiver(Long taskId, Long userId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("task_id", taskId);
        row.put("task_recive_user_id", userId);
        return row;
    }

    private Map<String, Object> subtask(Long id, Long taskId, String title, int done, int order, Long creator) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("task_id", taskId);
        row.put("title", title);
        row.put("done", done);
        row.put("sort_order", order);
        row.put("created_by", creator);
        row.put("created_at", "2026-12-29 10:00");
        row.put("done_at", done == 1 ? "2026-12-30 11:00" : null);
        return row;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> subtasks(Map<String, Object> result) {
        return (List<Map<String, Object>>) result.get("subtasks");
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> comments(Map<String, Object> result) {
        return (List<Map<String, Object>>) result.get("comments");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> progress(Map<String, Object> result) {
        return (Map<String, Object>) result.get("progress");
    }

    @Test
    void detailRequiresTaskAccess() {
        assertEquals(false, service.detail(4L, 999L).get("success"));
        assertEquals("任务不存在", service.detail(4L, 999L).get("message"));

        jdbc.users.removeIf(u -> toLong(u.get("user_id")) == 10L);
        jdbc.users.add(user(10L, "无双", 5L));
        Map<String, Object> denied = service.detail(10L, 33L);
        assertEquals(false, denied.get("success"));
        assertEquals("无权查看该任务", denied.get("message"));

        assertEquals(false, service.addSubtask(10L, 33L, "越权子任务").get("success"));
        assertEquals(false, service.addComment(10L, 33L, "越权评论").get("success"));
    }

    @Test
    void detailReturnsSubtasksCommentsLogsAndProgress() {
        jdbc.subtasks.add(subtask(1L, 33L, "收集各部门预算数据", 1, 1, 4L));
        jdbc.subtasks.add(subtask(2L, 33L, "核对差异并输出评审报告", 0, 2, 4L));
        Map<String, Object> comment = new LinkedHashMap<>();
        comment.put("id", 1L);
        comment.put("task_id", 33L);
        comment.put("user_id", 5L);
        comment.put("content", "预算数据已放在共享盘");
        comment.put("created_at", "2026-12-30 09:30");
        jdbc.comments.add(comment);
        Map<String, Object> log = new LinkedHashMap<>();
        log.put("logger_id", 36L);
        log.put("task_id", 33L);
        log.put("create_time", "2026-12-29 10:05");
        log.put("logger_ticking", "状态变更为「进行中」");
        log.put("username", "李明");
        jdbc.logs.add(log);

        Map<String, Object> result = service.detail(4L, 33L);

        assertEquals(true, result.get("success"));
        @SuppressWarnings("unchecked")
        Map<String, Object> task = (Map<String, Object>) result.get("task");
        assertEquals("整理年度预算评审材料", task.get("title"));
        assertEquals("进行中", task.get("status"));
        assertEquals("公事", task.get("type"));
        assertEquals("小罗", task.get("publisher"));
        assertEquals("2027-01-05 18:00", task.get("endTime"));

        List<Map<String, Object>> subtasks = subtasks(result);
        assertEquals(2, subtasks.size());
        assertEquals(true, subtasks.get(0).get("done"));
        assertEquals(false, subtasks.get(1).get("done"));
        assertEquals("李明", subtasks.get(0).get("creator"));
        assertEquals(2, progress(result).get("total"));
        assertEquals(1, progress(result).get("done"));

        List<Map<String, Object>> comments = comments(result);
        assertEquals(1, comments.size());
        assertEquals("小罗", comments.get(0).get("author"));
        assertEquals("预算数据已放在共享盘", comments.get(0).get("content"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> logs = (List<Map<String, Object>>) result.get("logs");
        assertEquals(1, logs.size());
        assertEquals("状态变更为「进行中」", logs.get(0).get("action"));
        assertEquals(true, result.get("isAdmin"));
    }

    @Test
    void addSubtaskValidatesAndEnforcesLimit() {
        assertEquals(false, service.addSubtask(4L, 33L, "  ").get("success"));
        assertEquals("请填写子任务标题", service.addSubtask(4L, 33L, "  ").get("message"));
        assertEquals(false, service.addSubtask(4L, 33L, repeat("超长标题", 30)).get("success"));

        Map<String, Object> added = service.addSubtask(4L, 33L, "收集各部门预算数据");
        assertEquals(true, added.get("success"));
        assertEquals("子任务已添加", added.get("message"));
        assertEquals(1, subtasks(added).size());
        assertEquals("收集各部门预算数据", subtasks(added).get(0).get("title"));
        assertEquals(false, subtasks(added).get(0).get("done"));
        assertEquals(1, progress(added).get("total"));
        assertEquals(0, progress(added).get("done"));

        Map<String, Object> second = service.addSubtask(4L, 33L, "核对差异");
        assertEquals(2, progress(second).get("total"));

        for (int i = 0; i < 18; i++) {
            service.addSubtask(4L, 33L, "子任务 " + i);
        }
        Map<String, Object> limited = service.addSubtask(4L, 33L, "第 21 个子任务");
        assertEquals(false, limited.get("success"));
        assertTrue(String.valueOf(limited.get("message")).contains("上限"));
    }

    @Test
    void toggleAndDeleteSubtask() {
        jdbc.subtasks.add(subtask(1L, 33L, "收集各部门预算数据", 0, 1, 4L));

        Map<String, Object> toggled = service.toggleSubtask(4L, 33L, 1L, true);
        assertEquals(true, toggled.get("success"));
        assertEquals("子任务已完成", toggled.get("message"));
        assertEquals(true, subtasks(toggled).get(0).get("done"));
        assertEquals(1, progress(toggled).get("done"));

        Map<String, Object> reopened = service.toggleSubtask(4L, 33L, 1L, false);
        assertEquals("子任务已恢复为未完成", reopened.get("message"));
        assertEquals(false, subtasks(reopened).get(0).get("done"));

        Map<String, Object> autoToggle = service.toggleSubtask(4L, 33L, 1L, null);
        assertEquals("子任务已完成", autoToggle.get("message"));

        assertEquals(false, service.toggleSubtask(4L, 33L, 999L, true).get("success"));

        Map<String, Object> deleted = service.deleteSubtask(4L, 33L, 1L);
        assertEquals(true, deleted.get("success"));
        assertEquals("子任务已删除", deleted.get("message"));
        assertTrue(subtasks(deleted).isEmpty());
        assertEquals(false, service.deleteSubtask(4L, 33L, 1L).get("success"));
    }

    @Test
    void breakdownUsesLlmArrayWhenConfigured() {
        when(llmClient.isConfigured()).thenReturn(true);
        when(promptService.choose(eq("task_breakdown"), anyString()))
                .thenReturn(new PromptService.Choice("拆解提示词", 1));
        when(llmClient.chat(anyList(), any(), any()))
                .thenReturn(new LlmResponse("[\"收集各部门预算数据\",\"核对差异\",\"输出评审报告\",\"收集各部门预算数据\"]", Collections.emptyList(), "stop"));

        Map<String, Object> result = service.breakdown(4L, 33L);

        assertEquals(true, result.get("success"));
        assertEquals("ai", result.get("generatedBy"));
        assertEquals("已拆解 3 个子任务", result.get("message"));
        List<Map<String, Object>> subtasks = subtasks(result);
        assertEquals(3, subtasks.size());
        assertEquals("收集各部门预算数据", subtasks.get(0).get("title"));
        assertEquals("输出评审报告", subtasks.get(2).get("title"));
        verify(promptService).record("task_breakdown", 1, 4L, true);
    }

    @Test
    void breakdownFallsBackToRulesWhenLlmUnavailable() {
        Map<String, Object> result = service.breakdown(4L, 33L);

        assertEquals(true, result.get("success"));
        assertEquals("rule", result.get("generatedBy"));
        List<Map<String, Object>> subtasks = subtasks(result);
        assertEquals(2, subtasks.size());
        assertEquals("收集各部门预算数据", subtasks.get(0).get("title"));
        assertEquals("核对差异并输出评审报告", subtasks.get(1).get("title"));

        jdbc.tasks.get(0).put("description", "");
        jdbc.subtasks.clear();
        Map<String, Object> generic = service.breakdown(4L, 33L);
        assertEquals(true, generic.get("success"));
        assertEquals(4, subtasks(generic).size());
        assertTrue(String.valueOf(subtasks(generic).get(0).get("title")).contains("整理年度预算评审材料"));
    }

    @Test
    void commentsValidateAndDeleteOwnership() {
        assertEquals(false, service.addComment(4L, 33L, "  ").get("success"));
        assertEquals("请填写评论内容", service.addComment(4L, 33L, " ").get("message"));
        assertEquals(false, service.addComment(4L, 33L, repeat("评", 600)).get("success"));

        Map<String, Object> added = service.addComment(4L, 33L, "评审报告已起草");
        assertEquals(true, added.get("success"));
        assertEquals("评论已发布", added.get("message"));
        assertEquals(1, comments(added).size());
        assertEquals("李明", comments(added).get(0).get("author"));

        jdbc.tasks.get(0).put("task_push_user_id", 5L);
        Map<String, Object> otherComment = service.addComment(5L, 33L, "收到，我补充差异分析");
        assertEquals(2, comments(otherComment).size());

        jdbc.users.get(0).put("role_id", 5L);
        assertEquals(false, service.deleteComment(4L, 33L, 2L).get("success"));
        assertEquals("只能删除自己的评论", service.deleteComment(4L, 33L, 2L).get("message"));
        assertEquals(true, service.deleteComment(4L, 33L, 1L).get("success"));
        assertEquals(1, jdbc.comments.size());
        jdbc.users.get(0).put("role_id", 4L);
        assertEquals(true, service.deleteComment(4L, 33L, 2L).get("success"));
        assertTrue(jdbc.comments.isEmpty());
    }

    private String repeat(String text, int times) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < times; i++) {
            sb.append(text);
        }
        return sb.toString();
    }

    private long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return Long.parseLong(String.valueOf(value).trim());
    }
}
