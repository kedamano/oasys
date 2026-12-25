package cn.gson.oasys.ai.tool;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.InsightsService;

@Component
public class InsightsTool implements AiTool {

    @Autowired
    private InsightsService insightsService;

    @Override
    public String name() {
        return "query_insights";
    }

    @Override
    public String label() {
        return "数据洞察分析";
    }

    @Override
    public String description() {
        return "对公司 OA 数据做统计分析，例如「各部门报销金额排行」「流程状态分布」「任务完成情况」「考勤统计」「各部门人数」。回答数据统计、排行、趋势类问题时调用本工具，并基于返回的数据作答。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("question", "!string");
        OaToolSupport.prop(schema, "question", "string", "要分析的问题，例如「本月各部门报销金额排行」");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        String question = OaToolSupport.requireString(arguments, "question");
        Map<String, Object> result = insightsService.ask(context.getUserId(), question);
        return ToolResult.success("已完成数据分析：" + result.get("title"), result);
    }
}
