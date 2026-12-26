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

    public Map<String, Object> write(String scene, String prompt, String tone, String context) {
        String normalized = scene == null || scene.trim().isEmpty() ? "notice" : scene.trim().toLowerCase();
        String label = sceneLabel(normalized);
        String toneText = tone == null || tone.trim().isEmpty() ? "正式" : tone.trim();
        String text = null;
        String generatedBy = "rule";
        if (llmClient.isConfigured()) {
            try {
                List<Map<String, Object>> messages = new ArrayList<>();
                messages.add(message("system", "你是 OASYS 的办公写作助手。请根据用户提供的信息起草一份" + label
                        + "。要求：语言简洁专业、结构清晰、可直接使用；不要输出 markdown 代码块或解释；语气：" + toneText + "。"));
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
            default:
                return "各位同事：\n\n" + body + "\n\n特此通知。";
        }
    }

    private Map<String, Object> message(String role, String content) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", role);
        message.put("content", content);
        return message;
    }
}
