package cn.gson.oasys.ai.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;

@Service
public class AiWritingService {

    private static final Logger logger = LoggerFactory.getLogger(AiWritingService.class);

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private PromptService promptService;

    public Map<String, Object> write(String scene, String prompt, String tone, String context) {
        String normalized = scene == null || scene.trim().isEmpty() ? "notice" : scene.trim().toLowerCase();
        String label = sceneLabel(normalized);
        String toneText = tone == null || tone.trim().isEmpty() ? "正式" : tone.trim();
        String text = null;
        String generatedBy = "rule";
        PromptService.Choice promptChoice = null;
        if (llmClient.isConfigured()) {
            try {
                List<Map<String, Object>> messages = new ArrayList<>();
                String defaultPrompt;
                if ("official".equals(normalized)) {
                    defaultPrompt = "你是 OASYS 的公文写作助手。请按中国党政机关公文格式规范起草公文，包含标题、主送机关、正文、落款（发文单位与日期）；语言庄重规范、结构清晰；不要输出 markdown 代码块或解释；语气：{tone}。";
                } else if ("note".equals(normalized)) {
                    defaultPrompt = "你是 OASYS 的便签整理助手。请把用户的便签内容整理成条理清晰、重点突出的要点清单（保留原有事实，不编造信息），可直接保存为便签；不要输出 markdown 代码块或解释；语气：{tone}。";
                } else {
                    defaultPrompt = "你是 OASYS 的办公写作助手。请根据用户提供的信息起草一份{label}。要求：语言简洁专业、结构清晰、可直接使用；不要输出 markdown 代码块或解释；语气：{tone}。";
                }
                promptChoice = promptService == null ? null : promptService.choose("writing", defaultPrompt);
                String systemPrompt = (promptChoice == null ? defaultPrompt : promptChoice.getContent())
                        .replace("{label}", label).replace("{tone}", toneText);
                messages.add(message("system", systemPrompt));
                StringBuilder user = new StringBuilder();
                user.append("写作场景：").append(label).append("\n");
                if (prompt != null && !prompt.trim().isEmpty()) {
                    user.append("要点/原始信息：").append(prompt.trim()).append("\n");
                }
                if (context != null && !context.trim().isEmpty()) {
                    user.append("补充上下文：").append(context.trim()).append("\n");
                }
                user.append("请直接输出成稿正文。");
                messages.add(message("user", user.toString()));
                LlmResponse response = llmClient.chat(messages, null, null);
                String content = response.getContent() == null ? "" : response.getContent().trim();
                content = content.replace("\\n", "\n");
                if (!content.isEmpty()) {
                    text = content;
                    generatedBy = "ai";
                }
            } catch (Exception e) {
                logger.warn("AI writing LLM call failed, falling back to template: {}", e.getMessage());
            }
        }
        if (promptChoice != null && promptService != null) {
            promptService.record("writing", promptChoice.getVersion(), null, text != null);
        }
        if (text == null) {
            text = fallback(normalized, prompt == null ? "" : prompt.trim(), context == null ? "" : context.trim());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("scene", normalized);
        result.put("sceneLabel", label);
        result.put("text", text);
        result.put("generatedBy", generatedBy);
        return result;
    }

    private String sceneLabel(String scene) {
        switch (scene) {
            case "advice":
                return "审批意见";
            case "mail":
                return "邮件";
            case "notice":
                return "通知公告";
            case "summary":
                return "工作总结";
            case "minutes":
                return "会议纪要";
            case "speech":
                return "发言稿";
            case "official":
                return "公文";
            case "note":
                return "便签整理";
            default:
                return "通知公告";
        }
    }

    private String fallback(String scene, String prompt, String context) {
        String body = prompt.isEmpty() ? context : prompt;
        if (body.isEmpty()) {
            body = "请补充具体内容";
        }
        switch (scene) {
            case "advice":
                return "经审核，" + body + "，同意。";
            case "mail":
                return "主题：关于" + body + "\n\n各位同事：\n\n" + body + "\n\n如有疑问请随时联系。\n\n此致\n敬礼";
            case "summary":
                return "工作总结\n\n一、主要工作\n" + body + "\n\n二、下一步计划\n1. 持续推进重点工作，确保按期完成。";
            case "minutes":
                return "会议纪要\n\n一、会议主题\n" + body + "\n\n二、讨论要点\n1. 与会人员围绕主题进行了充分讨论。\n\n三、待办事项\n1. 按会议结论推进落实，并及时反馈进展。";
            case "speech":
                return "各位领导、各位同事：\n\n" + body + "\n\n谢谢大家！";
            case "official":
                return "关于" + body + "的通知\n\n各部门、各位同事：\n\n" + body + "\n\n特此通知。\n\n（发文单位）\n（日期）";
            case "note": {
                StringBuilder sb = new StringBuilder("便签要点\n");
                for (String line : body.split("\\r?\\n")) {
                    String trimmed = line.trim();
                    if (!trimmed.isEmpty()) {
                        sb.append("\n- ").append(trimmed);
                    }
                }
                return sb.toString();
            }
            default:
                return "各位同事：\n\n" + body + "\n\n特此通知。";
        }
    }

    public Map<String, Object> reviewContract(String text) {
        String content = text == null ? "" : text.trim();
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> review = null;
        String generatedBy = "rule";
        PromptService.Choice promptChoice = null;
        if (llmClient.isConfigured() && !content.isEmpty()) {
            try {
                List<Map<String, Object>> messages = new ArrayList<>();
                String defaultPrompt = "你是 OASYS 的合同审查助手。请审查用户提供的合同文本，严格输出 JSON（不要 markdown 代码块），字段："
                        + "summary（一句话总体评价）、elements（对象：partyA 甲方、partyB 乙方、subject 标的、amount 金额、term 期限、signingDate 签订日期，缺失填空字符串）、"
                        + "risks（数组，最多 6 条，每条：clause 条款原文摘录、level 高/中/低、issue 风险说明、suggestion 修改建议）、"
                        + "recommendation（建议签署/建议修改后签署/建议不签署）。";
                promptChoice = promptService == null ? null : promptService.choose("contract", defaultPrompt);
                messages.add(message("system", promptChoice == null ? defaultPrompt : promptChoice.getContent()));
                messages.add(message("user", "请审查以下合同：\n" + content));
                LlmResponse response = llmClient.chat(messages, null, null);
                String raw = response.getContent() == null ? "" : response.getContent().trim();
                int start = raw.indexOf('{');
                int end = raw.lastIndexOf('}');
                if (start >= 0 && end > start) {
                    com.alibaba.fastjson.JSONObject parsed = com.alibaba.fastjson.JSON.parseObject(raw.substring(start, end + 1));
                    if (parsed != null) {
                        review = new LinkedHashMap<>();
                        review.put("summary", parsed.getString("summary"));
                        review.put("elements", parsed.getJSONObject("elements") == null ? new LinkedHashMap<>() : parsed.getJSONObject("elements"));
                        review.put("risks", parsed.getJSONArray("risks") == null ? new ArrayList<>() : parsed.getJSONArray("risks"));
                        review.put("recommendation", parsed.getString("recommendation"));
                        generatedBy = "ai";
                    }
                }
            } catch (Exception e) {
                logger.warn("Contract review LLM call failed, falling back to rules: {}", e.getMessage());
            }
        }
        if (promptChoice != null && promptService != null) {
            promptService.record("contract", promptChoice.getVersion(), null, review != null);
        }
        if (review == null) {
            review = ruleContractReview(content);
        }
        result.put("success", true);
        result.put("generatedBy", generatedBy);
        result.putAll(review);
        return result;
    }

    private Map<String, Object> ruleContractReview(String text) {
        Map<String, Object> elements = new LinkedHashMap<>();
        elements.put("partyA", extract(text, "(?:甲方|买方|委托方)[：: ]*([^\\n，,。；;]{2,40})"));
        elements.put("partyB", extract(text, "(?:乙方|卖方|受托方)[：: ]*([^\\n，,。；;]{2,40})"));
        elements.put("subject", extract(text, "(?:标的|项目|服务内容|货物名称)[：: ]*([^\\n，,。；;]{2,60})"));
        elements.put("amount", extract(text, "(?:金额|总价|合同价款|价款)[：: ]*([^\\n，,。；;]{1,40})"));
        elements.put("term", extract(text, "(?:期限|有效期|服务期限)[：: ]*([^\\n，,。；;]{2,60})"));
        elements.put("signingDate", extract(text, "(?:签订日期|签署日期|日期)[：: ]*([^\\n，,。；;]{4,30})"));

        List<Map<String, Object>> risks = new ArrayList<>();
        addRisk(risks, text, "违约金", "中", "违约金条款需确认比例是否合理（一般不超过实际损失的 30%）", "建议明确违约金计算基数与上限");
        addRisk(risks, text, "单方解除", "高", "存在单方解除条款，可能对一方不利", "建议改为双方协商一致解除或明确解除条件与通知期");
        addRisk(risks, text, "免责", "中", "免责条款可能排除对方主要责任", "建议核对免责范围，避免排除己方核心义务");
        addRisk(risks, text, "自动续约", "中", "自动续约条款可能导致到期后被动续约", "建议增加提前书面通知不续约的机制");
        addRisk(risks, text, "最终解释权", "高", "「最终解释权」条款在司法实践中可能被认定无效", "建议删除或改为按法律规定与合同约定解释");
        if (!text.contains("争议") && !text.contains("仲裁") && !text.contains("诉讼")) {
            Map<String, Object> risk = new LinkedHashMap<>();
            risk.put("clause", "（全文）");
            risk.put("level", "中");
            risk.put("issue", "未发现争议解决条款");
            risk.put("suggestion", "建议补充争议解决方式（协商、仲裁或诉讼）及管辖地");
            risks.add(risk);
        }
        if (!text.contains("保密")) {
            Map<String, Object> risk = new LinkedHashMap<>();
            risk.put("clause", "（全文）");
            risk.put("level", "低");
            risk.put("issue", "未发现保密条款");
            risk.put("suggestion", "涉及商业秘密的合同建议补充保密义务与违约责任");
            risks.add(risk);
        }
        String recommendation = risks.stream().anyMatch(r -> "高".equals(r.get("level"))) ? "建议修改后签署" : "建议签署";
        Map<String, Object> review = new LinkedHashMap<>();
        review.put("summary", "规则审查完成：识别 " + risks.size() + " 项风险点，建议" + recommendation.replace("建议", "") + "。");
        review.put("elements", elements);
        review.put("risks", risks);
        review.put("recommendation", recommendation);
        return review;
    }

    private void addRisk(List<Map<String, Object>> risks, String text, String keyword, String level, String issue, String suggestion) {
        int index = text.indexOf(keyword);
        if (index < 0) {
            return;
        }
        int start = Math.max(0, index - 20);
        int end = Math.min(text.length(), index + keyword.length() + 30);
        Map<String, Object> risk = new LinkedHashMap<>();
        risk.put("clause", text.substring(start, end).replace('\n', ' ').trim());
        risk.put("level", level);
        risk.put("issue", issue);
        risk.put("suggestion", suggestion);
        risks.add(risk);
    }

    private String extract(String text, String regex) {
        try {
            java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(regex).matcher(text);
            if (matcher.find()) {
                return matcher.group(1).trim();
            }
        } catch (Exception ignored) {
            // ignore malformed pattern
        }
        return "";
    }

    public Map<String, Object> sensitiveCheck(String text, List<Map<String, Object>> words) {
        String content = text == null ? "" : text;
        List<Map<String, Object>> hits = new ArrayList<>();
        int total = 0;
        for (Map<String, Object> wordRow : words) {
            String word = wordRow.get("word") == null ? "" : String.valueOf(wordRow.get("word"));
            if (word.isEmpty()) {
                continue;
            }
            int count = 0;
            List<String> contexts = new ArrayList<>();
            int index = content.indexOf(word);
            while (index >= 0 && count < 5) {
                count++;
                int start = Math.max(0, index - 12);
                int end = Math.min(content.length(), index + word.length() + 12);
                contexts.add(content.substring(start, end).replace('\n', ' ').trim());
                index = content.indexOf(word, index + word.length());
            }
            if (count > 0) {
                Map<String, Object> hit = new LinkedHashMap<>();
                hit.put("word", word);
                hit.put("category", wordRow.get("category") == null ? "其他" : wordRow.get("category"));
                hit.put("count", count);
                hit.put("contexts", contexts);
                hits.add(hit);
                total += count;
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("total", total);
        result.put("hits", hits);
        return result;
    }

    private Map<String, Object> message(String role, String content) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", role);
        message.put("content", content);
        return message;
    }
}
