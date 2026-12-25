package cn.gson.oasys.ai.tool;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.BriefingService;

@Component
public class BriefingTool implements AiTool {

    @Autowired
    private BriefingService briefingService;

    @Override
    public String name() {
        return "get_today_briefing";
    }

    @Override
    public String label() {
        return "汇总今日工作简报";
    }

    @Override
    public String description() {
        return "汇总当前用户的今日工作上下文：未来三天日程、未完成任务与逾期任务、待我审批、未读通知、今日考勤、我发起的待处理申请。";
    }

    @Override
    public JSONObject parameters() {
        return OaToolSupport.schema();
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Map<String, Object> data = briefingService.collect(context.getUserId());
        return ToolResult.success("已汇总今日工作简报", data);
    }
}
