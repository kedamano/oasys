package cn.gson.oasys.ai.tool;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.KnowledgeService;

@Component
public class SearchKnowledgeTool implements AiTool {

    @Autowired
    private KnowledgeService knowledgeService;

    @Override
    public String name() {
        return "search_knowledge";
    }

    @Override
    public String label() {
        return "检索制度知识库";
    }

    @Override
    public String description() {
        return "检索公司制度、流程说明和通知公告。回答请假、报销、出差、考勤、加班等制度/政策/流程类问题时必须先调用本工具，并在回答中注明来源标题。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("query", "!string", "limit", "integer");
        OaToolSupport.prop(schema, "query", "string", "检索关键词或问题，例如「报销超过5000元需要谁审批」");
        OaToolSupport.prop(schema, "limit", "integer", "最多返回条数，默认 3");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        String query = OaToolSupport.requireString(arguments, "query");
        int limit = Math.max(1, Math.min(10, OaToolSupport.optInt(arguments, "limit", 3)));
        List<Map<String, Object>> matches = knowledgeService.search(context.getUserId(), query, limit);
        Map<String, Object> data = OaToolSupport.map("query", query, "matches", matches);
        return ToolResult.success("找到 " + matches.size() + " 条与「" + query + "」相关的制度/通知", data);
    }
}
