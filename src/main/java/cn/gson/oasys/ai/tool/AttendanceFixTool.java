package cn.gson.oasys.ai.tool;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.AttendanceFixService;

@Component
public class AttendanceFixTool implements AiTool {

    @Autowired
    private AttendanceFixService attendanceFixService;

    @Override
    public String name() {
        return "request_attendance_fix";
    }

    @Override
    public String label() {
        return "提交补卡申请";
    }

    @Override
    public String description() {
        return "为当前用户提交考勤补卡申请（忘记打卡时使用）：需要补卡日期（yyyy-MM-dd，不能晚于今天且限最近 30 天）、补卡时间（HH:mm）、补卡类型（上班/下班）与补卡原因；提交后进入待审批，管理员可在考勤页审批。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("fix_date", "!string", "fix_time", "!string", "reason", "!string", "fix_type", "string");
        OaToolSupport.prop(schema, "fix_date", "string", "补卡日期，格式 yyyy-MM-dd");
        OaToolSupport.prop(schema, "fix_time", "string", "补卡时间，格式 HH:mm");
        OaToolSupport.enumProp(schema, "fix_type", "string", "补卡类型，默认上班", "上班", "下班");
        OaToolSupport.prop(schema, "reason", "string", "补卡原因，例如忘记打卡、设备故障");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fixDate", OaToolSupport.optString(arguments, "fix_date", ""));
        body.put("fixTime", OaToolSupport.optString(arguments, "fix_time", ""));
        body.put("fixType", OaToolSupport.optString(arguments, "fix_type", "上班"));
        body.put("reason", OaToolSupport.optString(arguments, "reason", ""));
        Map<String, Object> result = attendanceFixService.submit(context.getUserId(), body);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> item = (Map<String, Object>) result.get("item");
        String summary = "已提交补卡申请";
        if (item != null) {
            summary = "已提交补卡申请：" + item.get("fixDate") + " " + item.get("fixTime") + "（" + item.get("fixType") + "）";
        }
        return ToolResult.success(summary, result);
    }
}
