package cn.gson.oasys.ai.tool;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.WeeklyReportService;

@Component
public class WeeklyReportTool implements AiTool {

    @Autowired
    private WeeklyReportService weeklyReportService;

    @Override
    public String name() {
        return "generate_weekly_report";
    }

    @Override
    public String label() {
        return "生成工作周报";
    }

    @Override
    public String description() {
        return "根据当前用户的真实工作数据（本周完成的任务、待办与逾期任务、处理的审批、发起的申请、会议与日程）生成一份 Markdown 工作周报并保存；可传 weekStart（yyyy-MM-dd，任意属于目标周的日期）指定某一周，默认本周。用户说「生成周报 / 写周报 / 上周复盘」时使用。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("weekStart", "string");
        OaToolSupport.prop(schema, "weekStart", "string", "目标周内任意一天，格式 yyyy-MM-dd；不传表示本周");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        String weekStart = OaToolSupport.optString(arguments, "weekStart", "");
        Map<String, Object> data = weeklyReportService.generate(context.getUserId(), weekStart);
        if (!Boolean.TRUE.equals(data.get("success"))) {
            return ToolResult.error(String.valueOf(data.get("message")));
        }
        return ToolResult.success("已生成工作周报（" + data.get("weekLabel") + "）", data);
    }
}
