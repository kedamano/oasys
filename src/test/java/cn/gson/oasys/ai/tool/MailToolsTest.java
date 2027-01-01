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
