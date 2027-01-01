package cn.gson.oasys.ai.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.MailService;

class MailToolsTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> users = new ArrayList<>();
        final List<Map<String, Object>> mails = new ArrayList<>();
        final List<Map<String, Object>> receivers = new ArrayList<>();
        long nextMailId = 200;
        long lastInsertId = 0;

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            List<Map<String, Object>> out = new ArrayList<>();
            if (sql.startsWith("SELECT user_id, real_name, user_name FROM aoa_user WHERE user_name = ? OR real_name = ?")) {
                for (Map<String, Object> user : users) {
                    if (String.valueOf(user.get("user_name")).equals(String.valueOf(args[0]))
                            || String.valueOf(user.get("real_name")).equals(String.valueOf(args[1]))) {
                        out.add(user);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT mail_id, mail_push, mail_del FROM aoa_in_mail_list WHERE mail_id = ? AND mail_in_push_user_id = ?")) {
                for (Map<String, Object> mail : mails) {
                    if (toLong(mail.get("mail_id")) == toLong(args[0])
                            && toLong(mail.get("mail_in_push_user_id")) == toLong(args[1])) {
                        out.add(mail);
                    }
                }
                return out;
            }
            if (sql.startsWith("SELECT user_id, real_name, user_name FROM aoa_user WHERE real_name LIKE ? OR user_name LIKE ?")) {
                String kw = String.valueOf(args[0]).replace("%", "");
                for (Map<String, Object> user : users) {
                    if (String.valueOf(user.get("real_name")).contains(kw) || String.valueOf(user.get("user_name")).contains(kw)) {
                        out.add(user);
                    }
                }
                return out;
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
            if (sql.startsWith("INSERT INTO aoa_in_mail_list")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("mail_id", nextMailId++);
                row.put("mail_title", args[0]);
                row.put("mail_content", args[1]);
                row.put("mail_in_push_user_id", args[2]);
                row.put("mail_push", args[3]);
                row.put("in_receiver", args[4]);
                mails.add(row);
                lastInsertId = toLong(row.get("mail_id"));
                return 1;
            }
            if (sql.startsWith("UPDATE aoa_in_mail_list SET mail_title = ?, mail_content = ?, mail_push = ?, in_receiver = ?")) {
                for (Map<String, Object> mail : mails) {
                    if (toLong(mail.get("mail_id")) == toLong(args[4])
                            && toLong(mail.get("mail_in_push_user_id")) == toLong(args[5])) {
                        mail.put("mail_title", args[0]);
                        mail.put("mail_content", args[1]);
                        mail.put("mail_push", args[2]);
                        mail.put("in_receiver", args[3]);
                        return 1;
                    }
                }
                return 0;
            }
            if (sql.startsWith("DELETE FROM aoa_mail_reciver WHERE mail_id = ?")) {
                int before = receivers.size();
                receivers.removeIf(row -> toLong(row.get("mail_id")) == toLong(args[0]));
                return before - receivers.size();
            }
            if (sql.startsWith("INSERT INTO aoa_mail_reciver")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("mail_id", args[0]);
                row.put("mail_reciver_id", args[1]);
                receivers.add(row);
                return 1;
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

    private FakeJdbc jdbc;
    private MailService service;
    private SendMailTool tool;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        jdbc.users.add(user(4L, "李明", "liming"));
        jdbc.users.add(user(5L, "小罗", "xiaoluo"));
        jdbc.users.add(user(10L, "花红", "huahong"));
        service = new MailService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        tool = new SendMailTool();
        ReflectionTestUtils.setField(tool, "mailService", service);
    }

    private Map<String, Object> user(Long id, String name, String userName) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("user_id", id);
        row.put("real_name", name);
        row.put("user_name", userName);
        return row;
    }

    private ToolContext context() {
        return new ToolContext(4L, null, "李明");
    }

    private JSONObject args(Object... kv) {
        JSONObject json = new JSONObject();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            json.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return json;
    }

    @Test
    void sendMailValidatesTitleReceiverAndUnknownRecipients() {
        ToolResult noTitle = tool.execute(context(), args("receiver", "小罗", "title", " ", "content", "内容"));
        assertFalse(noTitle.isSuccess());
        assertEquals("请填写邮件主题", noTitle.getError());

        ToolResult noReceiver = tool.execute(context(), args("receiver", "", "title", "周会安排", "content", "内容"));
        assertFalse(noReceiver.isSuccess());
        assertEquals("请填写收件人", noReceiver.getError());

        ToolResult unknown = tool.execute(context(), args("receiver", "小罗;张三", "title", "周会安排", "content", "内容"));
        assertFalse(unknown.isSuccess());
        assertEquals("未找到收件人：张三，请核对账号或姓名", unknown.getError());
        assertTrue(jdbc.mails.isEmpty());
        assertTrue(jdbc.receivers.isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendMailDeliversToMatchedRecipients() {
        ToolResult result = tool.execute(context(),
                args("receiver", "小罗,liming", "title", "周会安排", "content", "明天下午 3 点三楼会议室开项目周会"));
        assertTrue(result.isSuccess());
        assertEquals("已向 2 位收件人发送邮件「周会安排」：小罗、李明", result.getSummary());
        assertEquals(1, jdbc.mails.size());
        Map<String, Object> mail = jdbc.mails.get(0);
        assertEquals("周会安排", mail.get("mail_title"));
        assertEquals(1, ((Number) mail.get("mail_push")).intValue());
        assertEquals("小罗,liming", mail.get("in_receiver"));
        assertEquals(2, jdbc.receivers.size());
        assertEquals(200L, ((Number) jdbc.receivers.get(0).get("mail_id")).longValue());
        assertEquals(5L, ((Number) jdbc.receivers.get(0).get("mail_reciver_id")).longValue());
        assertEquals(4L, ((Number) jdbc.receivers.get(1).get("mail_reciver_id")).longValue());
        Map<String, Object> data = (Map<String, Object>) result.getData();
        assertEquals("邮件已发送", data.get("message"));
        assertEquals(200L, ((Number) data.get("id")).longValue());
    }

    private Map<String, Object> draftRow(Long id, Long userId, String title) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("mail_id", id);
        row.put("mail_title", title);
        row.put("mail_content", "");
        row.put("mail_in_push_user_id", userId);
        row.put("mail_push", 0);
        row.put("in_receiver", "");
        jdbc.mails.add(row);
        return row;
    }

    private Map<String, Object> body(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return map;
    }

    @Test
    void updateDraftThenSendAndRejectAlreadySent() {
        draftRow(300L, 4L, "旧草稿");
        draftRow(301L, 4L, "另一草稿");
        draftRow(302L, 5L, "别人的草稿");

        Map<String, Object> sent = service.send(4L, body("id", 300L, "receiver", "小罗", "title", "周会通知", "content", "内容", "draft", false));
        assertEquals(Boolean.TRUE, sent.get("success"));
        assertEquals("邮件已发送", sent.get("message"));
        assertEquals(300L, sent.get("id"));
        assertEquals(3, jdbc.mails.size());
        Map<String, Object> first = jdbc.mails.get(0);
        assertEquals("周会通知", first.get("mail_title"));
        assertEquals(1, ((Number) first.get("mail_push")).intValue());
        assertEquals("小罗", first.get("in_receiver"));
        assertEquals(1, jdbc.receivers.size());
        assertEquals(300L, ((Number) jdbc.receivers.get(0).get("mail_id")).longValue());

        Map<String, Object> saved = service.send(4L, body("id", 301L, "receiver", "", "title", "改过的草稿", "content", "草稿内容", "draft", true));
        assertEquals(Boolean.TRUE, saved.get("success"));
        assertEquals("已保存草稿", saved.get("message"));
        assertEquals("改过的草稿", jdbc.mails.get(1).get("mail_title"));
        assertEquals(0, ((Number) jdbc.mails.get(1).get("mail_push")).intValue());
        assertEquals(1, jdbc.receivers.size());

        Map<String, Object> alreadySent = service.send(4L, body("id", 300L, "receiver", "小罗", "title", "再改", "content", "内容", "draft", true));
        assertEquals(Boolean.FALSE, alreadySent.get("success"));
        assertEquals("该邮件已发送，不能再作为草稿修改", alreadySent.get("message"));

        Map<String, Object> foreign = service.send(4L, body("id", 302L, "receiver", "小罗", "title", "越权", "content", "内容", "draft", true));
        assertEquals(Boolean.FALSE, foreign.get("success"));
        assertEquals("草稿不存在或无权操作", foreign.get("message"));

        Map<String, Object> missing = service.send(4L, body("id", 999L, "receiver", "小罗", "title", "不存在", "content", "内容", "draft", true));
        assertEquals("草稿不存在或无权操作", missing.get("message"));
    }

    @Test
    void saveDraftSkipsRecipientValidationAndDelivery() {
        ToolResult result = tool.execute(context(),
                args("receiver", "外部联系人", "title", "周报草稿", "content", "本周进展", "draft", true));
        assertTrue(result.isSuccess());
        assertEquals("已保存邮件草稿「周报草稿」", result.getSummary());
        assertEquals(1, jdbc.mails.size());
        assertEquals(0, ((Number) jdbc.mails.get(0).get("mail_push")).intValue());
        assertTrue(jdbc.receivers.isEmpty());
    }
}
