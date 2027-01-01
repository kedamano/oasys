package cn.gson.oasys.ai.service;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Prompt version management and weighted A/B evaluation. Each AI capability
 * asks for a prompt by key; when enabled database versions exist one is picked
 * by weight, otherwise the built-in default prompt is used. Usage and success
 * are recorded per version so variants can be compared.
 */
@Service
public class PromptService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private static final Map<String, String> KEY_LABELS = new LinkedHashMap<>();
    private static final Map<String, String> KEY_DESCRIPTIONS = new LinkedHashMap<>();

    static {
        KEY_LABELS.put("agent", "AI 助理系统提示词");
        KEY_DESCRIPTIONS.put("agent", "AI 办公助理的工具调用规则与回答规范");
        KEY_LABELS.put("writing", "AI 写作");
        KEY_DESCRIPTIONS.put("writing", "审批意见、邮件、通知、总结、纪要、发言稿、便签整理、公文拟稿；支持 {label} 与 {tone} 占位符");
        KEY_LABELS.put("contract", "合同审查");
        KEY_DESCRIPTIONS.put("contract", "合同要素抽取与风险审查，要求输出 JSON");
        KEY_LABELS.put("copilot", "审批 Copilot");
        KEY_DESCRIPTIONS.put("copilot", "审批预审建议与风险分析，要求输出 JSON");
        KEY_LABELS.put("insights", "数据洞察");
        KEY_DESCRIPTIONS.put("insights", "自然语言问数的结论生成");
        KEY_LABELS.put("smart_form", "智能填单");
        KEY_DESCRIPTIONS.put("smart_form", "从自然语言提取表单字段，要求输出 JSON");
        KEY_LABELS.put("rule_gen", "审批规则生成");
        KEY_DESCRIPTIONS.put("rule_gen", "把一句话需求转换为自动审批规则，要求输出 JSON");
        KEY_LABELS.put("workflow_gen", "AI 流程生成");
        KEY_DESCRIPTIONS.put("workflow_gen", "把一句话审批需求转换为可视化流程草稿（表单字段、审批人与节点连线），要求输出 JSON");
        KEY_LABELS.put("mail_assist", "邮件助手");
        KEY_DESCRIPTIONS.put("mail_assist", "邮件摘要、待办提取与回复草稿，要求输出 JSON");
        KEY_LABELS.put("weekly", "AI 周报");
        KEY_DESCRIPTIONS.put("weekly", "根据本周真实工作数据生成 Markdown 工作周报（本周成果、进行中与风险、下周计划）");
        KEY_LABELS.put("task_breakdown", "任务拆解");
        KEY_DESCRIPTIONS.put("task_breakdown", "把任务标题与描述拆解为 3–5 个可执行子任务，要求输出 JSON 数组");
    }

    @Autowired
    private JdbcTemplate jdbc;

    private final Random random = new Random();

    public static class Choice {
        private final String content;
        private final Integer version;

        public Choice(String content, Integer version) {
            this.content = content;
            this.version = version;
        }

        public String getContent() {
            return content;
        }

        public Integer getVersion() {
            return version;
        }
    }

    public Choice choose(String key, String defaultContent) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT version, content, weight FROM ai_prompt_template WHERE prompt_key = ? AND enabled = 1 ORDER BY version ASC",
                    key);
            if (rows.isEmpty()) {
                return new Choice(defaultContent, null);
            }
            int total = 0;
            for (Map<String, Object> row : rows) {
                total += Math.max(1, toInt(row.get("weight")));
            }
            int pick = random.nextInt(total);
            int cursor = 0;
            for (Map<String, Object> row : rows) {
                cursor += Math.max(1, toInt(row.get("weight")));
                if (pick < cursor) {
                    String content = row.get("content") == null ? "" : String.valueOf(row.get("content"));
                    if (content.trim().isEmpty()) {
                        return new Choice(defaultContent, null);
                    }
                    return new Choice(content, toInt(row.get("version")));
                }
            }
        } catch (Exception ignored) {
            // table may not exist yet or query failed: fall back to default prompt
        }
        return new Choice(defaultContent, null);
    }

    public void record(String key, Integer version, Long userId, boolean success) {
        if (version == null) {
            return;
        }
        try {
            jdbc.update("INSERT INTO ai_prompt_usage (prompt_key, version, user_id, success, created_at) VALUES (?, ?, ?, ?, NOW())",
                    key, version, userId, success ? 1 : 0);
        } catch (Exception ignored) {
            // usage tracking must never break the AI call
        }
    }

    public List<Map<String, Object>> list() {
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : KEY_LABELS.entrySet()) {
            Map<String, Object> group = new LinkedHashMap<>();
            group.put("key", entry.getKey());
            group.put("label", entry.getValue());
            group.put("description", KEY_DESCRIPTIONS.getOrDefault(entry.getKey(), ""));
            group.put("versions", new ArrayList<Map<String, Object>>());
            byKey.put(entry.getKey(), group);
        }
        Map<String, int[]> usage = new LinkedHashMap<>();
        try {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT prompt_key, version, COUNT(*) AS uses, SUM(success) AS successes FROM ai_prompt_usage GROUP BY prompt_key, version")) {
                String k = String.valueOf(row.get("prompt_key")) + "#" + row.get("version");
                usage.put(k, new int[] { toInt(row.get("uses")), toInt(row.get("successes")) });
            }
        } catch (Exception ignored) {
            // no usage yet
        }
        try {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT id, prompt_key, name, version, content, weight, enabled, created_at, updated_at FROM ai_prompt_template ORDER BY prompt_key ASC, version DESC")) {
                String key = String.valueOf(row.get("prompt_key"));
                Map<String, Object> group = byKey.get(key);
                if (group == null) {
                    group = new LinkedHashMap<>();
                    group.put("key", key);
                    group.put("label", key);
                    group.put("description", "");
                    group.put("versions", new ArrayList<Map<String, Object>>());
                    byKey.put(key, group);
                }
                int version = toInt(row.get("version"));
                int[] stat = usage.getOrDefault(key + "#" + version, new int[] { 0, 0 });
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", toLong(row.get("id")));
                item.put("key", key);
                item.put("name", row.get("name"));
                item.put("version", version);
                item.put("content", row.get("content"));
                item.put("weight", toInt(row.get("weight")));
                item.put("enabled", toInt(row.get("enabled")) == 1);
                item.put("uses", stat[0]);
                item.put("successes", stat[1]);
                item.put("successRate", stat[0] > 0 ? Math.round(stat[1] * 1000.0 / stat[0]) / 10.0 : 0.0);
                item.put("createdAt", fmt(row.get("created_at")));
                item.put("updatedAt", fmt(row.get("updated_at")));
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> versions = (List<Map<String, Object>>) group.get("versions");
                versions.add(item);
            }
        } catch (Exception ignored) {
            // table may not exist yet
        }
        return new ArrayList<>(byKey.values());
    }

    public Map<String, Object> create(String key, String name, String content, Integer weight, Boolean enabled) {
        Map<String, Object> result = new LinkedHashMap<>();
        String k = key == null ? "" : key.trim();
        if (!KEY_LABELS.containsKey(k)) {
            result.put("success", false);
            result.put("message", "不支持的提示词标识，可选：" + String.join(" / ", KEY_LABELS.keySet()));
            return result;
        }
        if (content == null || content.trim().isEmpty()) {
            result.put("success", false);
            result.put("message", "请填写提示词内容");
            return result;
        }
        int nextVersion = 1;
        try {
            Integer max = jdbc.queryForObject(
                    "SELECT COALESCE(MAX(version), 0) FROM ai_prompt_template WHERE prompt_key = ?", Integer.class, k);
            nextVersion = (max == null ? 0 : max) + 1;
        } catch (Exception ignored) {
            nextVersion = 1;
        }
        String displayName = name == null || name.trim().isEmpty() ? KEY_LABELS.get(k) + " v" + nextVersion : name.trim();
        int w = weight == null ? 50 : Math.max(1, Math.min(100, weight));
        boolean on = enabled == null || enabled;
        jdbc.update("INSERT INTO ai_prompt_template (prompt_key, name, version, content, weight, enabled, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, NOW(), NOW())", k, displayName, nextVersion, content.trim(), w, on ? 1 : 0);
        result.put("success", true);
        result.put("message", "已新增 " + KEY_LABELS.get(k) + " v" + nextVersion);
        result.put("prompts", list());
        return result;
    }

    public Map<String, Object> update(Long id, String name, String content, Integer weight, Boolean enabled) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, name, content, weight, enabled FROM ai_prompt_template WHERE id = ?", id);
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "提示词版本不存在");
            return result;
        }
        Map<String, Object> row = rows.get(0);
        String nextName = name == null || name.trim().isEmpty() ? String.valueOf(row.get("name")) : name.trim();
        String nextContent = content == null || content.trim().isEmpty() ? String.valueOf(row.get("content")) : content.trim();
        int nextWeight = weight == null ? toInt(row.get("weight")) : Math.max(1, Math.min(100, weight));
        boolean nextEnabled = enabled == null ? toInt(row.get("enabled")) == 1 : enabled;
        jdbc.update("UPDATE ai_prompt_template SET name = ?, content = ?, weight = ?, enabled = ?, updated_at = NOW() WHERE id = ?",
                nextName, nextContent, nextWeight, nextEnabled ? 1 : 0, id);
        result.put("success", true);
        result.put("message", "已更新提示词版本");
        result.put("prompts", list());
        return result;
    }

    public Map<String, Object> delete(Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        int deleted = jdbc.update("DELETE FROM ai_prompt_template WHERE id = ?", id);
        result.put("success", deleted > 0);
        result.put("message", deleted > 0 ? "已删除提示词版本" : "提示词版本不存在");
        result.put("prompts", list());
        return result;
    }

    private static String fmt(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) value).toLocalDateTime().format(DT);
        }
        if (value instanceof java.time.LocalDateTime) {
            return ((java.time.LocalDateTime) value).format(DT);
        }
        return String.valueOf(value);
    }

    private static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }

    private static int toInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof Boolean) {
            return ((Boolean) value) ? 1 : 0;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception e) {
            return 0;
        }
    }
}
