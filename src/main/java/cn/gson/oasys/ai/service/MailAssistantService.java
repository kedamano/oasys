package cn.gson.oasys.ai.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;

/**
 * Email assistant: summarizes a mail, extracts actionable todos with due dates
 * and drafts a reply. Uses the configured LLM when available and falls back to
 * deterministic Chinese heuristics so the feature works offline.
 */
@Service
public class MailAssistantService {

    private static final Logger logger = LoggerFactory.getLogger(MailAssistantService.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private static final String[] ACTION_KEYWORDS = {
            "请", "需要", "务必", "尽快", "截止", "前完成", "确认", "提交", "回复", "参加", "准备",
            "处理", "跟进", "审核", "审批", "提供", "发送", "反馈", "落实", "完成", "汇总", "整理", "核对",
            "联系", "通知", "上报", "填写", "签字", "评审", "对接", "推进", "更新", "检查", "出席", "汇报"
    };

    private static final Pattern FULL_DATE = Pattern.compile("(\\d{4})[-/年](\\d{1,2})[-/月](\\d{1,2})[日号]?");
    private static final Pattern MONTH_DAY = Pattern.compile("(\\d{1,2})月(\\d{1,2})[日号]");
    private static final Pattern DAYS_LATER = Pattern.compile("(\\d{1,2})\\s*天内");
    private static final Pattern WEEKDAY = Pattern.compile("(本周|这周|下周)([一二三四五六日天])");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired(required = false)
    private LlmClient llmClient;

    @Autowired(required = false)
    private PromptService promptService;

    public Map<String, Object> assist(Long mailId, Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (mailId == null) {
            result.put("success", false);
            result.put("message", "缺少邮件编号");
            return result;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT mail_id, mail_title, mail_content FROM aoa_in_mail_list WHERE mail_id = ?", mailId);
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "邮件不存在");
            return result;
        }
        Map<String, Object> row = rows.get(0);
        String title = row.get("mail_title") == null ? "" : String.valueOf(row.get("mail_title"));
        String content = row.get("mail_content") == null ? "" : String.valueOf(row.get("mail_content"));
        Map<String, Object> analysis = analyze(title, content, userId);
        result.put("success", true);
        result.put("mailId", mailId);
        result.putAll(analysis);
        return result;
    }

    Map<String, Object> analyze(String title, String content, Long userId) {
        String mailTitle = title == null ? "" : title.trim();
        String mailContent = content == null ? "" : content.trim();
        String summary = null;
        List<Map<String, Object>> todos = null;
        String reply = null;
        String generatedBy = "rule";
        PromptService.Choice choice = null;
        if (llmClient != null && llmClient.isConfigured()) {
            try {
                String defaultPrompt = "你是 OASYS 的邮件助手。请阅读邮件并严格输出 JSON（不要 markdown 代码块或解释）："
                        + "{\"summary\":\"邮件摘要，80字以内\",\"todos\":[{\"title\":\"待办事项，30字以内\",\"dueDate\":\"yyyy-MM-dd 或空字符串\"}],\"reply\":\"建议回复草稿，80字以内\"}。"
                        + "要求：todos 只提取需要收件人采取行动的事项，最多 5 条；没有待办时返回空数组。";
                choice = promptService == null ? null : promptService.choose("mail_assist", defaultPrompt);
                List<Map<String, Object>> messages = new ArrayList<>();
                Map<String, Object> system = new LinkedHashMap<>();
                system.put("role", "system");
                system.put("content", choice == null ? defaultPrompt : choice.getContent());
                messages.add(system);
                Map<String, Object> user = new LinkedHashMap<>();
                user.put("role", "user");
                user.put("content", "邮件主题：" + mailTitle + "\n邮件正文：\n" + mailContent);
                messages.add(user);
                LlmResponse response = llmClient.chat(messages, null, null);
                JSONObject parsed = parseJsonObject(response == null ? null : response.getContent());
                if (parsed != null) {
                    String parsedSummary = trim(parsed.getString("summary"));
                    if (!parsedSummary.isEmpty()) {
                        summary = parsedSummary;
                        reply = trim(parsed.getString("reply"));
                        todos = normalizeTodos(parsed.get("todos"));
                        generatedBy = "ai";
                    }
                }
            } catch (Exception e) {
                logger.warn("Mail assistant LLM call failed, falling back to rules: {}", e.getMessage());
            }
        }
        if (choice != null && promptService != null) {
            promptService.record("mail_assist", choice.getVersion(), userId, "ai".equals(generatedBy));
        }
        if (!"ai".equals(generatedBy)) {
            Map<String, Object> rule = ruleAnalyze(mailTitle, mailContent);
            summary = String.valueOf(rule.get("summary"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> ruleTodos = (List<Map<String, Object>>) rule.get("todos");
            todos = ruleTodos;
            reply = String.valueOf(rule.get("reply"));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("summary", summary);
        result.put("todos", todos);
        result.put("reply", reply);
        result.put("generatedBy", generatedBy);
        return result;
    }

    private Map<String, Object> ruleAnalyze(String title, String content) {
        Map<String, Object> result = new LinkedHashMap<>();
        String cleaned = content.replace("\r", "").replaceAll("[ \\t]+", " ").trim();
        String summary;
        if (cleaned.isEmpty()) {
            summary = "邮件「" + title + "」没有正文内容";
        } else {
            String flat = cleaned.replaceAll("\\s+", " ");
            summary = flat.length() > 90 ? flat.substring(0, 90) + "…" : flat;
        }
        List<Map<String, Object>> todos = new ArrayList<>();
        if (!cleaned.isEmpty()) {
            for (String sentence : cleaned.split("[\\n。；;！!？?]")) {
                String item = sentence.trim().replaceAll("^[\\s\\d]+[.、)）:：\\-]\\s*", "").replaceAll("^[-*•·]\\s*", "").trim();
                if (item.length() < 4 || !containsAction(item)) {
                    continue;
                }
                String todoTitle = item.length() > 40 ? item.substring(0, 40) : item;
                boolean duplicate = false;
                for (Map<String, Object> existing : todos) {
                    if (todoTitle.equals(existing.get("title"))) {
                        duplicate = true;
                        break;
                    }
                }
                if (duplicate) {
                    continue;
                }
                Map<String, Object> todo = new LinkedHashMap<>();
                todo.put("title", todoTitle);
                todo.put("dueDate", extractDueDate(item));
                todos.add(todo);
                if (todos.size() >= 5) {
                    break;
                }
            }
        }
        String reply = todos.isEmpty()
                ? "收到，谢谢！"
                : "收到，已阅。我会按要求尽快处理，如有进展会及时同步。";
        result.put("summary", summary);
        result.put("todos", todos);
        result.put("reply", reply);
        return result;
    }

    private boolean containsAction(String sentence) {
        for (String keyword : ACTION_KEYWORDS) {
            if (sentence.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private String extractDueDate(String sentence) {
        LocalDate today = LocalDate.now();
        Matcher full = FULL_DATE.matcher(sentence);
        if (full.find()) {
            try {
                return LocalDate.of(Integer.parseInt(full.group(1)), Integer.parseInt(full.group(2)), Integer.parseInt(full.group(3))).format(DATE);
            } catch (Exception ignored) {
                // fall through to other patterns
            }
        }
        Matcher monthDay = MONTH_DAY.matcher(sentence);
        if (monthDay.find()) {
            try {
                return LocalDate.of(today.getYear(), Integer.parseInt(monthDay.group(1)), Integer.parseInt(monthDay.group(2))).format(DATE);
            } catch (Exception ignored) {
                // fall through
            }
        }
        Matcher daysLater = DAYS_LATER.matcher(sentence);
        if (daysLater.find()) {
            return today.plusDays(Integer.parseInt(daysLater.group(1))).format(DATE);
        }
        Matcher weekday = WEEKDAY.matcher(sentence);
        if (weekday.find()) {
            int target = weekdayValue(weekday.group(2));
            LocalDate base = today;
            if ("下周".equals(weekday.group(1))) {
                base = today.with(java.time.temporal.TemporalAdjusters.next(DayOfWeek.MONDAY));
            } else {
                base = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            }
            return base.plusDays(target - 1).format(DATE);
        }
        if (sentence.contains("今天")) {
            return today.format(DATE);
        }
        if (sentence.contains("明天")) {
            return today.plusDays(1).format(DATE);
        }
        if (sentence.contains("后天")) {
            return today.plusDays(2).format(DATE);
        }
        return "";
    }

    private int weekdayValue(String text) {
        switch (text) {
            case "一":
                return 1;
            case "二":
                return 2;
            case "三":
                return 3;
            case "四":
                return 4;
            case "五":
                return 5;
            case "六":
                return 6;
            default:
                return 7;
        }
    }

    private List<Map<String, Object>> normalizeTodos(Object raw) {
        List<Map<String, Object>> todos = new ArrayList<>();
        if (!(raw instanceof List)) {
            return todos;
        }
        for (Object entry : (List<?>) raw) {
            if (todos.size() >= 5) {
                break;
            }
            if (entry instanceof Map) {
                Map<?, ?> map = (Map<?, ?>) entry;
                String title = trim(map.get("title") == null ? null : String.valueOf(map.get("title")));
                if (title.isEmpty()) {
                    continue;
                }
                Map<String, Object> todo = new LinkedHashMap<>();
                todo.put("title", title.length() > 60 ? title.substring(0, 60) : title);
                todo.put("dueDate", trim(map.get("dueDate") == null ? null : String.valueOf(map.get("dueDate"))));
                todos.add(todo);
            } else if (entry != null) {
                String title = trim(String.valueOf(entry));
                if (!title.isEmpty()) {
                    Map<String, Object> todo = new LinkedHashMap<>();
                    todo.put("title", title.length() > 60 ? title.substring(0, 60) : title);
                    todo.put("dueDate", "");
                    todos.add(todo);
                }
            }
        }
        return todos;
    }

    private JSONObject parseJsonObject(String content) {
        if (content == null) {
            return null;
        }
        String raw = content.trim();
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            return JSON.parseObject(raw.substring(start, end + 1));
        } catch (Exception e) {
            return null;
        }
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
