package cn.gson.oasys.ai.service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;
import cn.gson.oasys.ai.tool.OaToolSupport;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.User;

/**
 * Smart form filling: turns a free-form sentence (or pasted receipt/email text)
 * into structured fields for expense, leave, task or schedule requests.
 */
@Service
public class SmartFormService {

    private static final Logger logger = LoggerFactory.getLogger(SmartFormService.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Pattern AMOUNT = Pattern.compile("(?:¥|￥|RMB|rmb)?\\s*(\\d+(?:\\.\\d+)?)\\s*(?:元|块|RMB|rmb)");
    private static final Pattern YEN_PREFIX = Pattern.compile("[¥￥]\\s*(\\d+(?:\\.\\d+)?)");
    private static final Pattern FULL_DATE = Pattern.compile("(\\d{4})[-/年](\\d{1,2})[-/月](\\d{1,2})日?");
    private static final Pattern MONTH_DAY = Pattern.compile("(\\d{1,2})月(\\d{1,2})[日号]");
    private static final Pattern DAYS = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*天");
    private static final Pattern INVOICES = Pattern.compile("(\\d+)\\s*张");
    private static final Pattern TIME = Pattern.compile("(\\d{1,2})[:：点](\\d{1,2})?");

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private PromptService promptService;

    @Autowired
    private UserDao userDao;

    public Map<String, Object> extract(Long userId, String text, String type) {
        String raw = text == null ? "" : text.trim();
        String resolvedType = type == null || type.trim().isEmpty() || "auto".equals(type.trim())
                ? detectType(raw)
                : type.trim();
        Map<String, Object> fields = ruleExtract(userId, raw, resolvedType);
        String generatedBy = "rule";

        if (llmClient.isConfigured() && !raw.isEmpty()) {
            try {
                Map<String, Object> aiFields = llmExtract(raw, resolvedType);
                if (aiFields != null && !aiFields.isEmpty()) {
                    for (Map.Entry<String, Object> entry : aiFields.entrySet()) {
                        Object value = entry.getValue();
                        if (value == null || String.valueOf(value).trim().isEmpty() || "null".equals(String.valueOf(value))) {
                            continue;
                        }
                        if ("invoices".equals(entry.getKey()) && value instanceof Number && ((Number) value).intValue() <= 0) {
                            continue;
                        }
                        fields.put(entry.getKey(), value);
                    }
                    generatedBy = "ai";
                }
            } catch (Exception e) {
                logger.warn("AI smart form extraction failed, using rule result: {}", e.getMessage());
            }
        }

        List<String> missing = new ArrayList<>();
        for (String required : requiredFields(resolvedType)) {
            Object value = fields.get(required);
            if (value == null || String.valueOf(value).trim().isEmpty()) {
                missing.add(required);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("type", resolvedType);
        result.put("fields", fields);
        result.put("missing", missing);
        result.put("generatedBy", generatedBy);
        result.put("rawText", raw);
        return result;
    }

    public String detectType(String text) {
        if (text == null) {
            return "expense";
        }
        if (containsAny(text, "请假", "休假", "年假", "事假", "病假", "婚假", "产假", "陪产假", "丧假", "假")) {
            return "leave";
        }
        if (containsAny(text, "任务", "待办", "负责", "跟进")) {
            return "task";
        }
        if (containsAny(text, "日程", "会议", "开会", "约见", "提醒我")) {
            return "schedule";
        }
        if (containsAny(text, "报销", "发票", "费用", "打车", "餐费", "差旅", "电话费", "金额", "元")) {
            return "expense";
        }
        return "expense";
    }

    private List<String> requiredFields(String type) {
        switch (type) {
            case "leave":
                return Arrays.asList("leave_type", "start_time", "end_time", "reason");
            case "task":
                return Arrays.asList("title", "assignees");
            case "schedule":
                return Arrays.asList("title", "start_time", "end_time");
            default:
                return Arrays.asList("title", "amount", "reason");
        }
    }

    private Map<String, Object> ruleExtract(Long userId, String text, String type) {
        Map<String, Object> fields = new LinkedHashMap<>();
        LocalDate today = LocalDate.now(OaToolSupport.ZONE);
        switch (type) {
            case "leave":
                extractLeave(fields, text, today);
                break;
            case "task":
                extractTask(userId, fields, text, today);
                break;
            case "schedule":
                extractSchedule(fields, text, today);
                break;
            default:
                extractExpense(fields, text);
                break;
        }
        return fields;
    }

    private void extractExpense(Map<String, Object> fields, String text) {
        Double amount = findAmount(text);
        if (amount != null) {
            fields.put("amount", amount);
        }
        String title = expenseTitle(text);
        if (!title.isEmpty()) {
            fields.put("title", title);
        }
        String reason = text;
        int idx = text.indexOf("事由");
        if (idx >= 0) {
            reason = text.substring(idx + 2).replaceFirst("^[是为：:\\s]+", "");
        }
        if (!reason.trim().isEmpty()) {
            fields.put("reason", reason.trim());
        }
        fields.put("expense_type", containsAny(text, "银行卡", "转账", "打卡") ? "银行卡" : "现金");
        Matcher invoices = INVOICES.matcher(text);
        if (invoices.find()) {
            fields.put("invoices", Integer.parseInt(invoices.group(1)));
        } else {
            fields.put("invoices", 1);
        }
    }

    private String expenseTitle(String text) {
        if (containsAny(text, "打车", "出租车", "滴滴")) {
            return "打车费报销";
        }
        if (containsAny(text, "餐费", "吃饭", "聚餐", "餐饮")) {
            return "餐费报销";
        }
        if (containsAny(text, "差旅", "出差", "机票", "火车", "酒店", "住宿")) {
            return "差旅费报销";
        }
        if (containsAny(text, "电话费", "话费", "通讯")) {
            return "电话费报销";
        }
        if (containsAny(text, "办公用品", "文具")) {
            return "办公用品报销";
        }
        String cleaned = text.replaceAll("^(帮我|我要|我想|请|申请|提交|报销)+", "").trim();
        if (cleaned.length() > 16) {
            cleaned = cleaned.substring(0, 16);
        }
        return cleaned.isEmpty() ? "费用报销" : cleaned + "报销";
    }

    private void extractLeave(Map<String, Object> fields, String text, LocalDate today) {
        String leaveType = "事假";
        for (String candidate : new String[] { "年假", "病假", "婚假", "产假及哺乳假", "陪产假", "丧假", "事假" }) {
            if (text.contains(candidate)) {
                leaveType = candidate;
                break;
            }
        }
        if (text.contains("产假") && !text.contains("陪产假")) {
            leaveType = "产假及哺乳假";
        }
        fields.put("leave_type", leaveType);

        LocalDate date = findDate(text, today);
        boolean halfDay = containsAny(text, "上午", "下午", "半天");
        LocalDate startDate = date == null ? today.plusDays(1) : date;
        LocalDate endDate = startDate;
        if (text.contains("到") || text.contains("至") || text.contains("~") || text.contains("-")) {
            LocalDate second = findSecondDate(text, today);
            if (second != null && !second.isBefore(startDate)) {
                endDate = second;
            }
        }
        LocalTime startTime = LocalTime.of(9, 0);
        LocalTime endTime = LocalTime.of(18, 0);
        if (text.contains("下午") && halfDay) {
            startTime = LocalTime.of(13, 0);
        } else if (text.contains("上午") && halfDay) {
            endTime = LocalTime.of(12, 0);
        }
        fields.put("start_time", DATETIME.format(LocalDateTime.of(startDate, startTime)));
        fields.put("end_time", DATETIME.format(LocalDateTime.of(endDate, endTime)));

        Matcher days = DAYS.matcher(text);
        if (days.find()) {
            fields.put("days", Double.parseDouble(days.group(1)));
        } else if (halfDay && startDate.equals(endDate)) {
            fields.put("days", 0.5);
        } else {
            long span = java.time.temporal.ChronoUnit.DAYS.between(startDate, endDate) + 1;
            fields.put("days", (double) span);
        }

        String reason = text;
        int idx = text.indexOf("事由");
        if (idx >= 0) {
            reason = text.substring(idx + 2).replaceFirst("^[是为：:\\s]+", "");
        } else if (text.contains("因为")) {
            reason = text.substring(text.indexOf("因为") + 2);
        }
        fields.put("reason", reason.trim().isEmpty() ? leaveType : reason.trim());
    }

    private void extractTask(Long userId, Map<String, Object> fields, String text, LocalDate today) {
        String title = text.replaceAll("^(帮我|请|新建|创建|添加|安排|一个|一下)+", "")
                .replaceFirst("^(任务|待办)[：:]\\s*", "")
                .replaceAll("(任务|待办)$", "").trim();
        if (title.length() > 24) {
            title = title.substring(0, 24);
        }
        fields.put("title", title.isEmpty() ? "新任务" : title);
        fields.put("description", text);
        LocalDate due = findDate(text, today);
        fields.put("due_date", DATE.format(due == null ? today.plusDays(3) : due));
        fields.put("type", containsAny(text, "私事", "个人") ? "私事" : "公事");
        List<String> assignees = new ArrayList<>();
        User user = userDao.findById(userId).orElse(null);
        if (user != null && user.getUserName() != null) {
            assignees.add(user.getUserName());
        }
        fields.put("assignees", assignees);
    }

    private void extractSchedule(Map<String, Object> fields, String text, LocalDate today) {
        String title = text.replaceAll("^(帮我|请|新建|创建|添加|安排|提醒我)+", "")
                .replaceFirst("^(日程|会议)[：:]\\s*", "")
                .replaceAll("(日程|会议|提醒)$", "").trim();
        if (title.length() > 24) {
            title = title.substring(0, 24);
        }
        fields.put("title", title.isEmpty() ? "新日程" : title);
        LocalDate date = findDate(text, today);
        LocalDate day = date == null ? today : date;
        LocalTime start = LocalTime.of(9, 0);
        Matcher time = TIME.matcher(text);
        if (time.find()) {
            int hour = Integer.parseInt(time.group(1));
            int minute = time.group(2) == null ? 0 : Integer.parseInt(time.group(2));
            if (text.contains("下午") || text.contains("晚上")) {
                hour = hour < 12 ? hour + 12 : hour;
            }
            if (hour >= 0 && hour < 24 && minute >= 0 && minute < 60) {
                start = LocalTime.of(hour, minute);
            }
        }
        fields.put("start_time", DATETIME.format(LocalDateTime.of(day, start)));
        fields.put("end_time", DATETIME.format(LocalDateTime.of(day, start.plusHours(1))));
        fields.put("description", text);
        fields.put("remind", true);
        fields.put("priority", containsAny(text, "紧急") ? "紧急" : containsAny(text, "重要") ? "重要" : "一般");
    }

    private Double findAmount(String text) {
        Matcher m = AMOUNT.matcher(text);
        if (m.find()) {
            return Double.parseDouble(m.group(1));
        }
        m = YEN_PREFIX.matcher(text);
        if (m.find()) {
            return Double.parseDouble(m.group(1));
        }
        return null;
    }

    private LocalDate findDate(String text, LocalDate today) {
        Matcher full = FULL_DATE.matcher(text);
        if (full.find()) {
            return LocalDate.of(Integer.parseInt(full.group(1)), Integer.parseInt(full.group(2)),
                    Integer.parseInt(full.group(3)));
        }
        Matcher monthDay = MONTH_DAY.matcher(text);
        if (monthDay.find()) {
            return LocalDate.of(today.getYear(), Integer.parseInt(monthDay.group(1)), Integer.parseInt(monthDay.group(2)));
        }
        if (text.contains("后天")) {
            return today.plusDays(2);
        }
        if (text.contains("明天")) {
            return today.plusDays(1);
        }
        if (text.contains("今天")) {
            return today;
        }
        if (text.contains("下周")) {
            return today.plusWeeks(1).with(DayOfWeek.MONDAY);
        }
        return null;
    }

    private LocalDate findSecondDate(String text, LocalDate today) {
        Matcher full = FULL_DATE.matcher(text);
        int count = 0;
        while (full.find()) {
            count++;
            if (count == 2) {
                return LocalDate.of(Integer.parseInt(full.group(1)), Integer.parseInt(full.group(2)),
                        Integer.parseInt(full.group(3)));
            }
        }
        Matcher monthDay = MONTH_DAY.matcher(text);
        count = 0;
        while (monthDay.find()) {
            count++;
            if (count == 2) {
                return LocalDate.of(today.getYear(), Integer.parseInt(monthDay.group(1)),
                        Integer.parseInt(monthDay.group(2)));
            }
        }
        return null;
    }

    private Map<String, Object> llmExtract(String text, String type) {
        String schema;
        switch (type) {
            case "leave":
                schema = "{\"leave_type\":\"年假|事假|病假|婚假|产假及哺乳假|陪产假|丧假\",\"start_time\":\"yyyy-MM-dd HH:mm\",\"end_time\":\"yyyy-MM-dd HH:mm\",\"days\":number,\"reason\":\"string\"}";
                break;
            case "task":
                schema = "{\"title\":\"string\",\"description\":\"string\",\"due_date\":\"yyyy-MM-dd\",\"type\":\"公事|私事\",\"assignees\":[\"账号或姓名\"]}";
                break;
            case "schedule":
                schema = "{\"title\":\"string\",\"start_time\":\"yyyy-MM-dd HH:mm\",\"end_time\":\"yyyy-MM-dd HH:mm\",\"description\":\"string\",\"priority\":\"一般|重要|紧急\",\"remind\":boolean}";
                break;
            default:
                schema = "{\"title\":\"string\",\"amount\":number,\"reason\":\"string\",\"expense_type\":\"银行卡|现金|其他\",\"invoices\":integer}";
                break;
        }
        LocalDateTime now = Instant.now().atZone(OaToolSupport.ZONE).toLocalDateTime();
        List<Map<String, Object>> messages = new ArrayList<>();
        String defaultPrompt = "你是 OASYS 的智能填单助手。请从用户输入中提取结构化字段，只输出一个 JSON 对象，不要输出解释或 Markdown。"
                + "当前时间：" + DATETIME.format(now) + "（Asia/Shanghai）。字段格式：" + schema
                + "。无法确定的字段留空或省略，不要编造。";
        PromptService.Choice promptChoice = promptService == null ? null : promptService.choose("smart_form", defaultPrompt);
        messages.add(message("system", promptChoice == null ? defaultPrompt : promptChoice.getContent()));
        messages.add(message("user", text));
        LlmResponse response = llmClient.chat(messages, null, null);
        String content = response.getContent();
        if (content == null || content.trim().isEmpty()) {
            if (promptChoice != null && promptService != null) {
                promptService.record("smart_form", promptChoice.getVersion(), null, false);
            }
            return null;
        }
        String json = content.trim();
        int start = json.indexOf('{');
        int end = json.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        json = json.substring(start, end + 1);
        JSONObject parsed = JSON.parseObject(json);
        Map<String, Object> fields = new LinkedHashMap<>();
        for (String key : parsed.keySet()) {
            fields.put(key, parsed.get(key));
        }
        if (promptChoice != null && promptService != null) {
            promptService.record("smart_form", promptChoice.getVersion(), null, !fields.isEmpty());
        }
        return fields;
    }

    private boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private Map<String, Object> message(String role, String content) {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("role", role);
        msg.put("content", content);
        return msg;
    }
}
