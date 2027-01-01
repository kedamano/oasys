package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

class AnnouncementServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> users = new ArrayList<>();
        final List<Map<String, Object>> depts = new ArrayList<>();
        final List<Map<String, Object>> notices = new ArrayList<>();
        final List<Map<String, Object>> relations = new ArrayList<>();
        final List<Map<String, Object>> announcements = new ArrayList<>();
        String lastInsertTable = "";
        long nextNoticeId = 1000;
        long nextAnnouncementId = 1;
        long nextRelationId = 1;

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            if (sql.startsWith("SELECT user_id FROM aoa_user WHERE is_lock IS NULL OR is_lock = 0")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> u : users) {
                    if (isActive(u)) {
                        out.add(map("user_id", u.get("user_id")));
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT dept_name FROM aoa_dept WHERE dept_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> d : depts) {
                    if (d.get("dept_id").equals(toLong(args[0]))) {
                        out.add(map("dept_name", d.get("dept_name")));
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT user_id FROM aoa_user WHERE dept_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> u : users) {
                    if (u.get("dept_id").equals(toLong(args[0])) && isActive(u)) {
                        out.add(map("user_id", u.get("user_id")));
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT real_name FROM aoa_user WHERE user_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> u : users) {
                    if (u.get("user_id").equals(toLong(args[0])) && isActive(u)) {
                        out.add(map("real_name", u.get("real_name")));
                    }
                }
                return out;
            }
            if (sql.contains("SELECT d.dept_id, d.dept_name")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> d : depts) {
                    long count = 0;
                    for (Map<String, Object> u : users) {
                        if (u.get("dept_id").equals(d.get("dept_id")) && isActive(u)) {
                            count++;
                        }
                    }
                    Map<String, Object> row = map("dept_id", d.get("dept_id"), "dept_name", d.get("dept_name"));
                    row.put("user_count", count);
                    out.add(row);
                }
                return out;
            }
            if (sql.contains("SELECT u.user_id, u.real_name, COALESCE(d.dept_name")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> u : users) {
                    if (!isActive(u)) {
                        continue;
                    }
                    Map<String, Object> row = map("user_id", u.get("user_id"), "real_name", u.get("real_name"));
                    row.put("dept_name", deptName(u.get("dept_id")));
                    row.put("position_name", "");
                    out.add(row);
                }
                return out;
            }
            if (sql.contains("SELECT role_id FROM aoa_user WHERE user_id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> u : users) {
                    if (u.get("user_id").equals(toLong(args[0]))) {
                        out.add(map("role_id", u.get("role_id")));
                    }
                }
                return out;
            }
            if (sql.contains("SELECT a.id, a.notice_id, a.publisher_id, a.target_type, a.target_desc, a.priority, a.created_at, n.title, n.content, n.is_top, n.notice_time, COALESCE(u.real_name, '') AS publisher_name, r.is_read AS is_read")) {
                long userId = toLong(args[0]);
                String kw = String.valueOf(args[1]);
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> a : announcements) {
                    Map<String, Object> rel = findRelation(toLong(a.get("notice_id")), userId);
                    if (rel == null) {
                        continue;
                    }
                    Map<String, Object> notice = findNotice(toLong(a.get("notice_id")));
                    if (notice == null || !matchesKeyword(notice, kw)) {
                        continue;
                    }
                    Map<String, Object> row = baseRow(a, notice);
                    row.put("is_read", rel.get("is_read"));
                    row.put("relatin_id", rel.get("relatin_id"));
                    out.add(row);
                }
                return out;
            }
            if (sql.contains("FROM ai_announcement a JOIN aoa_notice_list n") && sql.contains("(SELECT COUNT(*) FROM aoa_notice_user_relation x")) {
                long userId = toLong(args[0]);
                String kw = String.valueOf(args[1]);
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> a : announcements) {
                    Map<String, Object> notice = findNotice(toLong(a.get("notice_id")));
                    if (notice == null || !matchesKeyword(notice, kw)) {
                        continue;
                    }
                    Map<String, Object> row = baseRow(a, notice);
                    Map<String, Object> rel = findRelation(toLong(a.get("notice_id")), userId);
                    row.put("is_read", rel == null ? 0 : rel.get("is_read"));
                    row.put("relatin_id", rel == null ? null : rel.get("relatin_id"));
                    long total = 0;
                    long read = 0;
                    for (Map<String, Object> r : relations) {
                        if (r.get("relatin_notice_id").equals(a.get("notice_id"))) {
                            total++;
                            if (toLong(r.get("is_read")) == 1L) {
                                read++;
                            }
                        }
                    }
                    row.put("target_count", total);
                    row.put("read_count", read);
                    out.add(row);
                }
                return out;
            }
            if (sql.startsWith("SELECT a.id, a.notice_id, a.publisher_id, n.title FROM ai_announcement a")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> a : announcements) {
                    if (a.get("id").equals(toLong(args[0]))) {
                        Map<String, Object> notice = findNotice(toLong(a.get("notice_id")));
                        Map<String, Object> row = map("id", a.get("id"), "notice_id", a.get("notice_id"),
                                "publisher_id", a.get("publisher_id"), "title", notice == null ? "" : notice.get("title"));
                        out.add(row);
                    }
                }
                return out;
            }
            if (sql.contains("FROM ai_announcement a JOIN aoa_notice_list n") && sql.contains("WHERE a.id = ?")) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> a : announcements) {
                    if (a.get("id").equals(toLong(args[0]))) {
                        Map<String, Object> notice = findNotice(toLong(a.get("notice_id")));
                        if (notice != null) {
                            out.add(baseRow(a, notice));
                        }
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT r.relatin_user_id, COALESCE(u.real_name, '') AS real_name")) {
                long noticeId = toLong(args[0]);
                List<Map<String, Object>> out = new ArrayList<>();
                for (Map<String, Object> r : relations) {
                    if (!r.get("relatin_notice_id").equals(noticeId)) {
                        continue;
                    }
                    Map<String, Object> user = findUser(toLong(r.get("relatin_user_id")));
                    Map<String, Object> row = map("relatin_user_id", r.get("relatin_user_id"),
                            "real_name", user == null ? "" : user.get("real_name"),
                            "is_read", r.get("is_read"));
                    row.put("dept_name", user == null ? "" : deptName(user.get("dept_id")));
                    out.add(row);
                }
                return out;
            }
            return new ArrayList<>();
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql) {
            return queryForList(sql, new Object[0]);
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (sql.contains("LAST_INSERT_ID()")) {
                if ("announcement".equals(lastInsertTable)) {
                    return requiredType.cast(Long.valueOf(nextAnnouncementId - 1));
                }
                return requiredType.cast(Long.valueOf(nextNoticeId - 1));
            }
            return null;
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType) {
            return queryForObject(sql, requiredType, new Object[0]);
        }

        @Override
        public int update(String sql, Object... args) {
            if (sql.startsWith("INSERT INTO aoa_notice_list")) {
                Map<String, Object> notice = new LinkedHashMap<>();
                notice.put("notice_id", nextNoticeId++);
                notice.put("title", args[0]);
                notice.put("content", args[1]);
                notice.put("user_id", args[2]);
                notice.put("status_id", args[3]);
                notice.put("type_id", args[4]);
                notice.put("is_top", args[5]);
                notice.put("notice_time", Timestamp.valueOf(LocalDateTime.of(2026, 12, 30, 9, 0)));
                notice.put("modify_time", Timestamp.valueOf(LocalDateTime.of(2026, 12, 30, 9, 0)));
                notices.add(notice);
                lastInsertTable = "notice";
                return 1;
            }
            if (sql.startsWith("INSERT INTO aoa_notice_user_relation")) {
                Map<String, Object> rel = new LinkedHashMap<>();
                rel.put("relatin_id", nextRelationId++);
                rel.put("relatin_notice_id", toLong(args[0]));
                rel.put("relatin_user_id", toLong(args[1]));
                rel.put("is_read", 0);
                relations.add(rel);
                return 1;
            }
            if (sql.startsWith("INSERT INTO ai_announcement")) {
                Map<String, Object> a = new LinkedHashMap<>();
                a.put("id", nextAnnouncementId++);
                a.put("notice_id", toLong(args[0]));
                a.put("publisher_id", toLong(args[1]));
                a.put("target_type", args[2]);
                a.put("target_desc", args[3]);
                a.put("priority", args[4]);
                a.put("created_at", Timestamp.valueOf(LocalDateTime.of(2026, 12, 30, 9, 0)));
                announcements.add(a);
                lastInsertTable = "announcement";
                return 1;
            }
            if (sql.startsWith("DELETE FROM aoa_notice_user_relation WHERE relatin_notice_id = ?")) {
                long noticeId = toLong(args[0]);
                int before = relations.size();
                relations.removeIf(r -> r.get("relatin_notice_id").equals(noticeId));
                return before - relations.size();
            }
            if (sql.startsWith("DELETE FROM ai_announcement WHERE id = ?")) {
                long id = toLong(args[0]);
                int before = announcements.size();
                announcements.removeIf(a -> a.get("id").equals(id));
                return before - announcements.size();
            }
            if (sql.startsWith("DELETE FROM aoa_notice_list WHERE notice_id = ?")) {
                long noticeId = toLong(args[0]);
                int before = notices.size();
                notices.removeIf(n -> n.get("notice_id").equals(noticeId));
                return before - notices.size();
            }
            return 0;
        }

        void markRead(long noticeId, long userId) {
            for (Map<String, Object> r : relations) {
                if (r.get("relatin_notice_id").equals(noticeId) && r.get("relatin_user_id").equals(userId)) {
                    r.put("is_read", 1);
                }
            }
        }

        private boolean matchesKeyword(Map<String, Object> notice, String kw) {
            if (kw == null || kw.isEmpty()) {
                return true;
            }
            return String.valueOf(notice.get("title")).contains(kw) || String.valueOf(notice.get("content")).contains(kw);
        }

        private Map<String, Object> baseRow(Map<String, Object> a, Map<String, Object> notice) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", a.get("id"));
            row.put("notice_id", a.get("notice_id"));
            row.put("publisher_id", a.get("publisher_id"));
            row.put("target_type", a.get("target_type"));
            row.put("target_desc", a.get("target_desc"));
            row.put("priority", a.get("priority"));
            row.put("created_at", a.get("created_at"));
            row.put("title", notice.get("title"));
            row.put("content", notice.get("content"));
            row.put("is_top", notice.get("is_top"));
            row.put("notice_time", notice.get("notice_time"));
            Map<String, Object> publisher = findUser(toLong(a.get("publisher_id")));
            row.put("publisher_name", publisher == null ? "" : publisher.get("real_name"));
            return row;
        }

        private Map<String, Object> findNotice(long noticeId) {
            for (Map<String, Object> n : notices) {
                if (n.get("notice_id").equals(noticeId)) {
                    return n;
                }
            }
            return null;
        }

        private Map<String, Object> findRelation(long noticeId, long userId) {
            for (Map<String, Object> r : relations) {
                if (r.get("relatin_notice_id").equals(noticeId) && r.get("relatin_user_id").equals(userId)) {
                    return r;
                }
            }
            return null;
        }

        private Map<String, Object> findUser(long userId) {
            for (Map<String, Object> u : users) {
                if (u.get("user_id").equals(userId)) {
                    return u;
                }
            }
            return null;
        }

        private String deptName(Object deptId) {
            for (Map<String, Object> d : depts) {
                if (d.get("dept_id").equals(deptId)) {
                    return String.valueOf(d.get("dept_name"));
                }
            }
            return "";
        }

        private boolean isActive(Map<String, Object> u) {
            Object lock = u.get("is_lock");
            return lock == null || toLong(lock) == 0L;
        }

        private static Map<String, Object> map(Object... pairs) {
            Map<String, Object> m = new LinkedHashMap<>();
            for (int i = 0; i + 1 < pairs.length; i += 2) {
                m.put(String.valueOf(pairs[i]), pairs[i + 1]);
            }
            return m;
        }

        private static long toLong(Object value) {
            if (value instanceof Number) {
                return ((Number) value).longValue();
            }
            return Long.parseLong(String.valueOf(value));
        }
    }

    private FakeJdbc jdbc;
    private AnnouncementService service;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        jdbc.depts.add(row("dept_id", 1L, "dept_name", "总经办"));
        jdbc.depts.add(row("dept_id", 2L, "dept_name", "研发部"));
        jdbc.depts.add(row("dept_id", 3L, "dept_name", "财务部"));
        jdbc.users.add(user(1L, "小明", 1L, 1L, 0));
        jdbc.users.add(user(2L, "小梅", 1L, 2L, 0));
        jdbc.users.add(user(3L, "芳芳", 1L, 3L, 0));
        jdbc.users.add(user(4L, "李明", 2L, 4L, 0));
        jdbc.users.add(user(5L, "小罗", 3L, 4L, 0));
        jdbc.users.add(user(6L, "小红", 2L, 5L, 0));
        jdbc.users.add(user(7L, "冻结用户", 2L, 5L, 1));
        service = new AnnouncementService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
    }

    private static Map<String, Object> row(Object... pairs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            m.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return m;
    }

    private static Map<String, Object> user(long id, String name, long deptId, long roleId, int locked) {
        return row("user_id", id, "real_name", name, "dept_id", deptId, "role_id", roleId, "is_lock", locked);
    }

    private static Map<String, Object> publishBody(String title, String content, String targetType, List<Long> ids) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("content", content);
        body.put("targetType", targetType);
        body.put("targetIds", ids);
        return body;
    }

    @Test
    void publishRejectsNonManagerAndInvalidInput() {
        Map<String, Object> denied = service.publish(6L, publishBody("标题", "正文", "all", null));
        assertEquals(false, denied.get("success"));
        assertTrue(String.valueOf(denied.get("message")).contains("无权限"));

        assertEquals(false, service.publish(4L, publishBody("", "正文", "all", null)).get("success"));
        assertEquals(false, service.publish(4L, publishBody("标题", "   ", "all", null)).get("success"));
        StringBuilder longTitle = new StringBuilder();
        for (int i = 0; i < 101; i++) {
            longTitle.append('标');
        }
        assertTrue(String.valueOf(service.publish(4L, publishBody(longTitle.toString(), "正文", "all", null)).get("message")).contains("100"));
        StringBuilder longContent = new StringBuilder();
        for (int i = 0; i < 2001; i++) {
            longContent.append('文');
        }
        assertTrue(String.valueOf(service.publish(4L, publishBody("标题", longContent.toString(), "all", null)).get("message")).contains("2000"));
        assertEquals(0, jdbc.notices.size());
    }

    @Test
    void publishToAllCreatesNoticeRelationsAndAnnouncement() {
        Map<String, Object> body = publishBody("关于元旦放假的通知", "1 月 1 日放假一天，请提前安排好工作。", "all", null);
        Map<String, Object> result = service.publish(4L, body);
        assertEquals(true, result.get("success"));
        assertEquals(6, result.get("recipients"));
        assertEquals("全员", result.get("targetDesc"));
        assertEquals(1, jdbc.notices.size());
        Map<String, Object> notice = jdbc.notices.get(0);
        assertEquals("关于元旦放假的通知", notice.get("title"));
        assertEquals(4L, notice.get("user_id"));
        assertEquals(14L, notice.get("status_id"));
        assertEquals(10L, notice.get("type_id"));
        assertEquals(0, ((Number) notice.get("is_top")).intValue());
        assertEquals(6, jdbc.relations.size());
        List<Long> recipientIds = new ArrayList<>();
        for (Map<String, Object> rel : jdbc.relations) {
            recipientIds.add((Long) rel.get("relatin_user_id"));
        }
        assertTrue(recipientIds.containsAll(Arrays.asList(1L, 2L, 3L, 4L, 5L, 6L)));
        assertFalse(recipientIds.contains(7L));
        assertEquals(1, jdbc.announcements.size());
        Map<String, Object> ann = jdbc.announcements.get(0);
        assertEquals("all", ann.get("target_type"));
        assertEquals("全员", ann.get("target_desc"));
        assertEquals("normal", ann.get("priority"));
    }

    @Test
    void publishToDeptResolvesMembersAndTargetDesc() {
        Map<String, Object> result = service.publish(4L, publishBody("研发部周会", "周五下午 3 点会议室见", "dept", Arrays.asList(2L)));
        assertEquals(true, result.get("success"));
        assertEquals(2, result.get("recipients"));
        assertEquals("部门：研发部", result.get("targetDesc"));
        List<Long> recipientIds = new ArrayList<>();
        for (Map<String, Object> rel : jdbc.relations) {
            recipientIds.add((Long) rel.get("relatin_user_id"));
        }
        assertEquals(Arrays.asList(4L, 6L), recipientIds);
        Map<String, Object> noTarget = service.publish(4L, publishBody("标题", "正文", "dept", new ArrayList<>()));
        assertEquals(false, noTarget.get("success"));
        Map<String, Object> badDept = service.publish(4L, publishBody("标题", "正文", "dept", Arrays.asList(99L)));
        assertEquals(false, badDept.get("success"));
    }

    @Test
    void publishToUsersSkipsFrozenAndFormatsDesc() {
        Map<String, Object> result = service.publish(4L, publishBody("项目通知", "请项目组同事查看", "users", Arrays.asList(4L, 6L, 7L)));
        assertEquals(true, result.get("success"));
        assertEquals(2, result.get("recipients"));
        assertEquals("成员：李明、小红", result.get("targetDesc"));
        Map<String, Object> many = service.publish(4L, publishBody("多人通知", "请查收", "users", Arrays.asList(1L, 2L, 3L, 4L)));
        assertEquals("指定成员 4 人", many.get("targetDesc"));
        Map<String, Object> onlyFrozen = service.publish(4L, publishBody("标题", "正文", "users", Arrays.asList(7L)));
        assertEquals(false, onlyFrozen.get("success"));
    }

    @Test
    void publishMapsPriorityAndTopFlag() {
        Map<String, Object> urgentBody = publishBody("紧急停电通知", "今晚 8 点停电检修", "all", null);
        urgentBody.put("priority", "urgent");
        urgentBody.put("top", true);
        Map<String, Object> result = service.publish(1L, urgentBody);
        assertEquals(true, result.get("success"));
        Map<String, Object> notice = jdbc.notices.get(0);
        assertEquals(16L, notice.get("status_id"));
        assertEquals(1, ((Number) notice.get("is_top")).intValue());
        Map<String, Object> importantBody = publishBody("重要通知", "请关注", "all", null);
        importantBody.put("priority", "重要");
        service.publish(1L, importantBody);
        assertEquals(15L, jdbc.notices.get(1).get("status_id"));
        Map<String, Object> normalBody = publishBody("普通通知", "请查收", "all", null);
        normalBody.put("priority", "unknown");
        service.publish(1L, normalBody);
        assertEquals(14L, jdbc.notices.get(2).get("status_id"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void listShowsReadStatsForManagersAndOnlyOwnForMembers() {
        service.publish(4L, publishBody("关于年会的通知", "年会定于下周五举行", "all", null));
        long noticeId = (Long) jdbc.notices.get(0).get("notice_id");
        jdbc.markRead(noticeId, 5L);
        jdbc.markRead(noticeId, 6L);

        Map<String, Object> managerList = service.list(4L, "");
        assertEquals(true, managerList.get("success"));
        assertEquals(true, managerList.get("canPublish"));
        List<Map<String, Object>> items = (List<Map<String, Object>>) managerList.get("items");
        assertEquals(1, items.size());
        Map<String, Object> item = items.get(0);
        assertEquals(6L, item.get("targetCount"));
        assertEquals(2L, item.get("readCount"));
        assertEquals(33, item.get("readRate"));
        assertEquals(true, item.get("canManage"));
        assertEquals(false, item.get("read"));
        assertEquals(true, item.get("recipient"));
        assertEquals("一般", item.get("priorityLabel"));
        assertEquals("2026-12-30 09:00", item.get("noticeTime"));

        Map<String, Object> memberList = service.list(6L, "");
        assertEquals(false, memberList.get("canPublish"));
        List<Map<String, Object>> memberItems = (List<Map<String, Object>>) memberList.get("items");
        assertEquals(1, memberItems.size());
        assertEquals(true, memberItems.get(0).get("read"));
        assertEquals(true, memberItems.get(0).get("recipient"));
        assertFalse(memberItems.get(0).containsKey("readRate"));
        assertFalse(memberItems.get(0).containsKey("targetCount"));

        Map<String, Object> filtered = service.list(4L, "不存在");
        assertEquals(0, filtered.get("total"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void detailListsReadersAndUnreadersWithPermissionCheck() {
        service.publish(4L, publishBody("关于体检的通知", "本周六上午体检", "dept", Arrays.asList(2L)));
        long announcementId = (Long) jdbc.announcements.get(0).get("id");
        long noticeId = (Long) jdbc.notices.get(0).get("notice_id");
        jdbc.markRead(noticeId, 4L);

        Map<String, Object> detail = service.detail(4L, announcementId);
        assertEquals(true, detail.get("success"));
        assertEquals(1, detail.get("readCount"));
        assertEquals(2, detail.get("targetCount"));
        assertEquals(50, detail.get("readRate"));
        List<Map<String, Object>> readers = (List<Map<String, Object>>) detail.get("readers");
        List<Map<String, Object>> unreaders = (List<Map<String, Object>>) detail.get("unreaders");
        assertEquals(1, readers.size());
        assertEquals("李明", readers.get(0).get("name"));
        assertEquals("研发部", readers.get(0).get("dept"));
        assertEquals(1, unreaders.size());
        assertEquals("小红", unreaders.get(0).get("name"));
        assertEquals(false, ((Map<String, Object>) detail.get("announcement")).get("recipient"));

        Map<String, Object> denied = service.detail(6L, announcementId);
        assertEquals(false, denied.get("success"));
        assertTrue(String.valueOf(denied.get("message")).contains("已读统计"));
        Map<String, Object> missing = service.detail(4L, 999L);
        assertEquals(false, missing.get("success"));
    }

    @Test
    void deleteRemovesRelationsNoticeAndAnnouncementWithPermissionCheck() {
        service.publish(4L, publishBody("待删除公告", "内容", "all", null));
        long announcementId = (Long) jdbc.announcements.get(0).get("id");
        Map<String, Object> denied = service.delete(6L, announcementId);
        assertEquals(false, denied.get("success"));
        assertTrue(String.valueOf(denied.get("message")).contains("删除公告"));
        assertEquals(1, jdbc.announcements.size());

        Map<String, Object> removed = service.delete(4L, announcementId);
        assertEquals(true, removed.get("success"));
        assertEquals(0, jdbc.announcements.size());
        assertEquals(0, jdbc.notices.size());
        assertEquals(0, jdbc.relations.size());

        assertEquals(false, service.delete(4L, announcementId).get("success"));
    }

    @Test
    void targetsReturnsDeptsWithUserCountsAndActiveUsers() {
        Map<String, Object> denied = service.targets(6L);
        assertEquals(false, denied.get("success"));
        Map<String, Object> result = service.targets(4L);
        assertEquals(true, result.get("success"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> depts = (List<Map<String, Object>>) result.get("depts");
        assertEquals(3, depts.size());
        assertEquals("研发部", depts.get(1).get("name"));
        assertEquals(2L, depts.get(1).get("userCount"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> users = (List<Map<String, Object>>) result.get("users");
        assertEquals(6, users.size());
        assertEquals("小明", users.get(0).get("name"));
        assertEquals("总经办", users.get(0).get("dept"));
    }
}
