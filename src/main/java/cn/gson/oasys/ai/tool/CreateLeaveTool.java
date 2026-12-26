package cn.gson.oasys.ai.tool;

import java.util.Date;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.ApprovalRuleService;
import cn.gson.oasys.model.dao.processdao.HolidayDao;
import cn.gson.oasys.model.dao.processdao.ProcessListDao;
import cn.gson.oasys.model.dao.processdao.ReviewedDao;
import cn.gson.oasys.model.dao.system.TypeDao;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.process.Holiday;
import cn.gson.oasys.model.entity.process.ProcessList;
import cn.gson.oasys.model.entity.process.Reviewed;
import cn.gson.oasys.model.entity.system.SystemTypeList;
import cn.gson.oasys.model.entity.user.User;

@Component
public class CreateLeaveTool implements AiTool {

    @Autowired
    private OaToolSupport support;

    @Autowired
    private UserDao userDao;

    @Autowired
    private TypeDao typeDao;

    @Autowired
    private ProcessListDao processListDao;

    @Autowired
    private HolidayDao holidayDao;

    @Autowired
    private ReviewedDao reviewedDao;

    @Autowired
    private ApprovalRuleService approvalRuleService;

    @Override
    public String name() {
        return "create_leave_request";
    }

    @Override
    public String label() {
        return "发起请假申请";
    }

    @Override
    public String description() {
        return "为当前用户发起请假申请（年假、事假、病假、婚假、产假及哺乳假、陪产假、丧假）。需要请假类型、开始时间、结束时间、天数和事由；审批人默认为直属上级。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema(
                "leave_type", "!string", "start_time", "!string", "end_time", "!string",
                "days", "number", "reason", "!string", "approver", "string");
        OaToolSupport.enumProp(schema, "leave_type", "string", "请假类型", "年假", "事假", "病假", "婚假", "产假及哺乳假", "陪产假", "丧假");
        OaToolSupport.prop(schema, "start_time", "string", "开始时间，格式 yyyy-MM-dd HH:mm");
        OaToolSupport.prop(schema, "end_time", "string", "结束时间，格式 yyyy-MM-dd HH:mm");
        OaToolSupport.prop(schema, "days", "number", "请假天数，不传则按开始结束时间自动计算");
        OaToolSupport.prop(schema, "reason", "string", "请假事由");
        OaToolSupport.prop(schema, "approver", "string", "审批人账号或姓名，默认直属上级");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        User user = support.user(context.getUserId());
        String leaveType = OaToolSupport.requireString(arguments, "leave_type");
        Date start = OaToolSupport.parseDateTime(OaToolSupport.requireString(arguments, "start_time"), false);
        Date end = OaToolSupport.parseDateTime(OaToolSupport.requireString(arguments, "end_time"), false);
        if (start == null || end == null) {
            return ToolResult.error("开始时间和结束时间不能为空");
        }
        if (!end.after(start)) {
            return ToolResult.error("结束时间必须晚于开始时间");
        }
        String reason = OaToolSupport.requireString(arguments, "reason");

        SystemTypeList type = typeDao.findByTypeModelAndTypeName("aoa_holiday", leaveType);
        if (type == null) {
            return ToolResult.error("不支持的请假类型: " + leaveType);
        }

        Double days = OaToolSupport.optDouble(arguments, "days");
        if (days == null || days <= 0) {
            days = Math.round(((end.getTime() - start.getTime()) / 86400000.0 + 1) * 2) / 2.0;
        }
        if (type.getTypeSortValue() != null && type.getTypeSortValue() > 0
                && (type.getTypeId() == 40L || type.getTypeId() == 38L || type.getTypeId() == 42L)
                && days > type.getTypeSortValue()) {
            return ToolResult.error(leaveType + "单次最多 " + type.getTypeSortValue() + " 天，当前申请 " + days + " 天");
        }

        User approver = resolveApprover(user, OaToolSupport.optString(arguments, "approver", null));
        if (approver == null) {
            return ToolResult.error("未找到审批人，请先设置直属上级或指定审批人");
        }

        ProcessList process = new ProcessList();
        process.setTypeNmae("请假申请");
        process.setStatusId(23L);
        process.setDeeply(22L);
        process.setProcessName(leaveType + "申请（" + OaToolSupport.formatDate(start) + "）");
        process.setProcessDescribe(reason);
        process.setUserId(user);
        process.setApplyTime(new Date());
        process.setStartTime(start);
        process.setEndTime(end);
        process.setProcseeDays(days);
        process.setShenuser(approver.getUserName());
        process.setRejected(false);
        process = processListDao.save(process);

        Holiday holiday = new Holiday();
        holiday.setTypeId(type.getTypeId());
        holiday.setLeaveDays(days);
        holiday.setProId(process);
        holidayDao.save(holiday);

        Reviewed reviewed = new Reviewed();
        reviewed.setUserId(approver);
        reviewed.setStatusId(23L);
        reviewed.setProId(process);
        reviewed.setDel(false);
        reviewedDao.save(reviewed);

        Map<String, Object> autoResult = approvalRuleService.evaluate(process.getProcessId());
        boolean autoApproved = Boolean.TRUE.equals(autoResult.get("matched")) && Boolean.TRUE.equals(autoResult.get("success"));

        String summary = "已提交请假申请 #" + process.getProcessId() + "：" + leaveType + " " + days + " 天（"
                + OaToolSupport.formatDateTime(start) + " ~ " + OaToolSupport.formatDateTime(end) + "），审批人："
                + approver.getRealName()
                + (autoApproved ? "；命中自动审批规则「" + autoResult.get("rule") + "」已自动批准" : "");
        Map<String, Object> data = OaToolSupport.map(
                "processId", process.getProcessId(),
                "type", "请假申请",
                "leaveType", leaveType,
                "days", days,
                "startTime", OaToolSupport.formatDateTime(start),
                "endTime", OaToolSupport.formatDateTime(end),
                "approver", approver.getRealName(),
                "status", autoApproved ? "已批准" : "未处理",
                "autoApproved", autoApproved,
                "autoRule", autoResult.get("rule"));
        return ToolResult.success(summary, data);
    }

    private User resolveApprover(User user, String name) {
        if (name != null && !name.isEmpty()) {
            User byName = userDao.findByUserName(name);
            if (byName != null) {
                return byName;
            }
            return userDao.findbyUserNameLike(name, org.springframework.data.domain.PageRequest.of(0, 1))
                    .getContent().stream().findFirst().orElse(null);
        }
        if (user.getFatherId() == null) {
            return null;
        }
        return userDao.findById(user.getFatherId()).orElse(null);
    }
}
