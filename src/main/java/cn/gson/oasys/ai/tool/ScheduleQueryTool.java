package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.model.dao.daymanagedao.DaymanageDao;
import cn.gson.oasys.model.entity.schedule.ScheduleList;
import cn.gson.oasys.model.entity.user.User;

@Component
public class ScheduleQueryTool implements AiTool {

    @Autowired
    private DaymanageDao daymanageDao;

    @Autowired
    private OaToolSupport support;

    @Override
    public String name() {
        return "get_my_schedule";
    }

    @Override
    public String label() {
        return "查询我的日程";
    }

    @Override
    public String description() {
        return "查询当前用户在指定日期范围内的日程安排（包含共享给当前用户的日程）。不传日期时默认查询今天起 7 天内。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("start_date", "string", "end_date", "string", "limit", "integer");
        OaToolSupport.prop(schema, "start_date", "string", "开始日期，格式 yyyy-MM-dd，默认今天");
        OaToolSupport.prop(schema, "end_date", "string", "结束日期，格式 yyyy-MM-dd，默认 7 天后");
        OaToolSupport.prop(schema, "limit", "integer", "最多返回条数，默认 20");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        User user = support.user(context.getUserId());
        Date from = OaToolSupport.parseDateTime(OaToolSupport.optString(arguments, "start_date", null), false);
        Date to = OaToolSupport.parseDateTime(OaToolSupport.optString(arguments, "end_date", null), true);
        if (from == null) {
            from = OaToolSupport.startOfToday();
        }
        if (to == null) {
            to = OaToolSupport.plusDays(from, 7);
            to = new Date(to.getTime() + 24L * 3600 * 1000 - 1000);
        }
        int limit = Math.max(1, Math.min(100, OaToolSupport.optInt(arguments, "limit", 20)));

        Map<Long, ScheduleList> merged = new LinkedHashMap<>();
        for (ScheduleList s : daymanageDao.findByUser(user)) {
            merged.put(s.getRcId(), s);
        }
        for (ScheduleList s : daymanageDao.findByUsers(Collections.singletonList(user))) {
            merged.putIfAbsent(s.getRcId(), s);
        }

        List<ScheduleList> matched = new ArrayList<>();
        for (ScheduleList s : merged.values()) {
            Date start = s.getStartTime();
            Date end = s.getEndTime() == null ? start : s.getEndTime();
            if (start == null) {
                continue;
            }
            if (!end.before(from) && !start.after(to)) {
                matched.add(s);
            }
        }
        matched.sort(Comparator.comparing(ScheduleList::getStartTime));
        if (matched.size() > limit) {
            matched = matched.subList(0, limit);
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (ScheduleList s : matched) {
            rows.add(OaToolSupport.map(
                    "scheduleId", s.getRcId(),
                    "title", s.getTitle(),
                    "startTime", OaToolSupport.formatDateTime(s.getStartTime()),
                    "endTime", OaToolSupport.formatDateTime(s.getEndTime()),
                    "description", s.getDescribe(),
                    "type", support.typeName(s.getTypeId()),
                    "status", support.statusName(s.getStatusId()),
                    "remind", Boolean.TRUE.equals(s.getIsRemind()),
                    "owner", s.getUser() == null ? "" : s.getUser().getRealName()));
        }
        Map<String, Object> data = OaToolSupport.map(
                "range", OaToolSupport.formatDate(from) + " ~ " + OaToolSupport.formatDate(to),
                "count", rows.size(),
                "schedules", rows);
        return ToolResult.success("在 " + data.get("range") + " 内找到 " + rows.size() + " 条日程", data);
    }
}
