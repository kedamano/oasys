package cn.gson.oasys.ai.tool;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.model.dao.attendcedao.AttendceDao;
import cn.gson.oasys.model.entity.attendce.Attends;

@Component
public class AttendanceQueryTool implements AiTool {

    @Autowired
    private AttendceDao attendceDao;

    @Autowired
    private OaToolSupport support;

    @Override
    public String name() {
        return "get_my_attendance";
    }

    @Override
    public String label() {
        return "查询我的考勤";
    }

    @Override
    public String description() {
        return "查询当前用户在指定日期范围内的考勤记录与统计（正常、迟到、早退、旷工、请假、出差等）。不传日期时默认查询本月。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("start_date", "string", "end_date", "string", "limit", "integer");
        OaToolSupport.prop(schema, "start_date", "string", "开始日期，格式 yyyy-MM-dd，默认本月 1 日");
        OaToolSupport.prop(schema, "end_date", "string", "结束日期，格式 yyyy-MM-dd，默认今天");
        OaToolSupport.prop(schema, "limit", "integer", "最多返回条数，默认 50");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Date from = OaToolSupport.parseDateTime(OaToolSupport.optString(arguments, "start_date", null), false);
        Date to = OaToolSupport.parseDateTime(OaToolSupport.optString(arguments, "end_date", null), true);
        if (from == null) {
            LocalDate first = LocalDate.now(OaToolSupport.ZONE).withDayOfMonth(1);
            from = Date.from(first.atStartOfDay(OaToolSupport.ZONE).toInstant());
        }
        if (to == null) {
            to = OaToolSupport.endOfToday();
        }
        int limit = Math.max(1, Math.min(200, OaToolSupport.optInt(arguments, "limit", 50)));

        List<Attends> all = attendceDao.findByUserOrderByAttendsTimeDesc(context.getUserId(), PageRequest.of(0, 300)).getContent();
        Map<String, Integer> summary = new LinkedHashMap<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Attends a : all) {
            Date time = a.getAttendsTime();
            if (time == null || time.before(from) || time.after(to)) {
                continue;
            }
            String status = attendanceStatus(a.getStatusId());
            summary.merge(status, 1, Integer::sum);
            if (rows.size() < limit) {
                rows.add(OaToolSupport.map(
                        "date", OaToolSupport.formatDate(time),
                        "time", a.getAttendHmtime(),
                        "type", support.typeName(a.getTypeId()),
                        "status", status,
                        "remark", a.getAttendsRemark()));
            }
        }
        Map<String, Object> data = OaToolSupport.map(
                "range", OaToolSupport.formatDate(from) + " ~ " + OaToolSupport.formatDate(to),
                "summary", summary,
                "records", rows);
        return ToolResult.success("在 " + data.get("range") + " 内共 " + summary.values().stream().mapToInt(Integer::intValue).sum() + " 条考勤记录", data);
    }

    private String attendanceStatus(Long statusId) {
        if (statusId == null) {
            return "未知";
        }
        if (statusId == 46L) {
            return "请假";
        }
        if (statusId == 47L) {
            return "出差";
        }
        String name = support.statusName(statusId);
        return name == null || name.isEmpty() ? "未知" : name;
    }
}
