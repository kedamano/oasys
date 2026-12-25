package cn.gson.oasys.ai.tool;

import java.util.Date;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.model.dao.daymanagedao.DaymanageDao;
import cn.gson.oasys.model.dao.system.StatusDao;
import cn.gson.oasys.model.dao.system.TypeDao;
import cn.gson.oasys.model.entity.schedule.ScheduleList;
import cn.gson.oasys.model.entity.system.SystemStatusList;
import cn.gson.oasys.model.entity.system.SystemTypeList;
import cn.gson.oasys.model.entity.user.User;

@Component
public class CreateScheduleTool implements AiTool {

    @Autowired
    private OaToolSupport support;

    @Autowired
    private TypeDao typeDao;

    @Autowired
    private StatusDao statusDao;

    @Autowired
    private DaymanageDao daymanageDao;

    @Override
    public String name() {
        return "create_schedule";
    }

    @Override
    public String label() {
        return "创建日程";
    }

    @Override
    public String description() {
        return "为当前用户创建日程。需要标题、开始时间、结束时间；可选描述、是否提醒和优先级（一般/重要/紧急）。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema(
                "title", "!string", "start_time", "!string", "end_time", "!string",
                "description", "string", "remind", "boolean", "priority", "string");
        OaToolSupport.prop(schema, "title", "string", "日程标题");
        OaToolSupport.prop(schema, "start_time", "string", "开始时间，格式 yyyy-MM-dd HH:mm");
        OaToolSupport.prop(schema, "end_time", "string", "结束时间，格式 yyyy-MM-dd HH:mm");
        OaToolSupport.prop(schema, "description", "string", "日程描述");
        OaToolSupport.prop(schema, "remind", "boolean", "是否提醒，默认 false");
        OaToolSupport.enumProp(schema, "priority", "string", "优先级，默认一般", "一般", "重要", "紧急");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        User user = support.user(context.getUserId());
        String title = OaToolSupport.requireString(arguments, "title");
        Date start = OaToolSupport.parseDateTime(OaToolSupport.requireString(arguments, "start_time"), false);
        Date end = OaToolSupport.parseDateTime(OaToolSupport.requireString(arguments, "end_time"), false);
        if (start == null || end == null) {
            return ToolResult.error("开始时间和结束时间不能为空");
        }
        if (!end.after(start)) {
            return ToolResult.error("结束时间必须晚于开始时间");
        }
        String priority = OaToolSupport.optString(arguments, "priority", "一般");
        SystemTypeList type = typeDao.findByTypeModelAndTypeName("aoa_schedule_list", "日程提醒");
        SystemStatusList status = statusDao.findByStatusModelAndStatusName("aoa_schedule_list", priority);
        if (type == null || status == null) {
            return ToolResult.error("日程类型或优先级配置不存在: " + priority);
        }

        ScheduleList schedule = new ScheduleList();
        schedule.setTypeId(type.getTypeId());
        schedule.setStatusId(status.getStatusId());
        schedule.setStartTime(start);
        schedule.setEndTime(end);
        schedule.setCreateTime(new Date());
        schedule.setTitle(title);
        schedule.setDescribe(OaToolSupport.optString(arguments, "description", ""));
        schedule.setIsRemind(Boolean.TRUE.equals(arguments.getBoolean("remind")));
        schedule.setUser(user);
        schedule = daymanageDao.save(schedule);

        String summary = "已创建日程 #" + schedule.getRcId() + "：「" + title + "」（"
                + OaToolSupport.formatDateTime(start) + " ~ " + OaToolSupport.formatDateTime(end) + "）";
        Map<String, Object> data = OaToolSupport.map(
                "scheduleId", schedule.getRcId(),
                "title", title,
                "startTime", OaToolSupport.formatDateTime(start),
                "endTime", OaToolSupport.formatDateTime(end),
                "priority", priority,
                "remind", schedule.getIsRemind());
        return ToolResult.success(summary, data);
    }
}
