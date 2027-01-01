package cn.gson.oasys.ai.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.MailService;

@Component
public class SendMailTool implements AiTool {

    @Autowired
    private MailService mailService;

    @Override
    public String name() {
        return "send_mail";
    }

    @Override
    public String label() {
        return "发送邮件";
    }

    @Override
    public String description() {
        return "以当前用户身份发送站内邮件（或保存草稿）：需要收件人（账号或姓名，多个用分号或逗号分隔）、邮件主题与正文；收件人不存在会明确报错。传 draft=true 时只保存草稿不发送。用户说「帮我给小明发邮件：主题……，内容……」时使用。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("receiver", "!string", "title", "!string", "content", "!string", "draft", "boolean");
        OaToolSupport.prop(schema, "receiver", "string", "收件人账号或姓名，多个用分号或逗号分隔");
        OaToolSupport.prop(schema, "title", "string", "邮件主题");
        OaToolSupport.prop(schema, "content", "string", "邮件正文");
        OaToolSupport.prop(schema, "draft", "boolean", "是否仅保存草稿，默认 false（直接发送）");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("receiver", OaToolSupport.optString(arguments, "receiver", ""));
        body.put("title", OaToolSupport.optString(arguments, "title", ""));
        body.put("content", OaToolSupport.optString(arguments, "content", ""));
        body.put("draft", Boolean.TRUE.equals(arguments.getBoolean("draft")));
        Map<String, Object> result = mailService.send(context.getUserId(), body);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        String title = String.valueOf(result.get("title"));
        boolean draft = Boolean.TRUE.equals(body.get("draft"));
        String summary;
        if (draft) {
            summary = "已保存邮件草稿「" + title + "」";
        } else {
            @SuppressWarnings("unchecked")
            List<String> recipients = result.get("recipients") instanceof List ? (List<String>) result.get("recipients") : null;
            String names = recipients == null || recipients.isEmpty() ? "" : "：" + String.join("、", recipients);
            summary = "已向 " + (recipients == null ? 0 : recipients.size()) + " 位收件人发送邮件「" + title + "」" + names;
        }
        return ToolResult.success(summary, result);
    }
}
