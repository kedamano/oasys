package cn.gson.oasys.ai.tool;

import java.util.Date;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.EvidenceService;
import cn.gson.oasys.ai.service.WorkflowService;
import cn.gson.oasys.model.dao.attendcedao.AttendceDao;
import cn.gson.oasys.model.dao.processdao.BursementDao;
import cn.gson.oasys.model.dao.processdao.EvectionDao;
import cn.gson.oasys.model.dao.processdao.HolidayDao;
import cn.gson.oasys.model.dao.processdao.ProcessListDao;
import cn.gson.oasys.model.dao.processdao.ReviewedDao;
import cn.gson.oasys.model.entity.attendce.Attends;
import cn.gson.oasys.model.entity.process.Bursement;
import cn.gson.oasys.model.entity.process.Evection;
import cn.gson.oasys.model.entity.process.Holiday;
import cn.gson.oasys.model.entity.process.ProcessList;
import cn.gson.oasys.model.entity.process.Reviewed;
import cn.gson.oasys.model.entity.user.User;

@Component
public class ApproveProcessTool implements AiTool {

    @Autowired
    private OaToolSupport support;

    @Autowired
    private ProcessListDao processListDao;

    @Autowired
    private ReviewedDao reviewedDao;

    @Autowired
    private HolidayDao holidayDao;

    @Autowired
    private BursementDao bursementDao;

    @Autowired
    private EvectionDao evectionDao;

    @Autowired
    private AttendceDao attendceDao;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EvidenceService evidenceService;

    @Autowired
    private WorkflowService workflowService;

    @Override
    public String name() {
        return "approve_process";
    }

    @Override
    public String label() {
        return "审批流程申请";
    }

    @Override
    public String description() {
        return "对当前用户待审批的流程申请执行批准或驳回，并填写审批意见。只能处理分配给当前用户且尚未处理的申请。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("process_id", "!integer", "decision", "!string", "advice", "string");
        OaToolSupport.prop(schema, "process_id", "integer", "流程申请 ID");
        OaToolSupport.enumProp(schema, "decision", "string", "审批决定", "批准", "驳回");
        OaToolSupport.prop(schema, "advice", "string", "审批意见，默认与决定一致");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Long processId = arguments.getLong("process_id");
        if (processId == null) {
            return ToolResult.error("缺少必填参数: process_id");
        }
        String decision = OaToolSupport.requireString(arguments, "decision");
        if (!"批准".equals(decision) && !"驳回".equals(decision)) {
            return ToolResult.error("decision 只能是 批准 或 驳回");
        }
        String advice = OaToolSupport.optString(arguments, "advice", decision);
        User me = support.user(context.getUserId());
        ProcessList process = processListDao.findById(processId).orElse(null);
        if (process == null) {
            return ToolResult.error("流程申请不存在: " + processId);
        }
        if (process.getStatusId() != null && process.getStatusId() != 23L && process.getStatusId() != 24L) {
            return ToolResult.error("该申请已处理或已撤回，无法再次审批");
        }
        Reviewed reviewed = reviewedDao.findByProIdAndUserId(processId, me);
        String delegatedFrom = null;
        if (reviewed == null || reviewed.getStatusId() == null || reviewed.getStatusId() != 23L) {
            List<Map<String, Object>> delegated = jdbc.queryForList(
                    "SELECT r.reviewed_id, u.real_name FROM aoa_reviewed r JOIN aoa_user u ON u.user_id = r.user_id "
                            + "JOIN ai_approval_delegation d ON d.user_id = r.user_id AND d.delegate_user_id = ? "
                            + "AND d.enabled = 1 AND d.start_time <= NOW() AND d.end_time >= NOW() "
                            + "WHERE r.pro_id = ? AND r.status_id = 23 "
                            + "AND (d.type_name IS NULL OR d.type_name = '' OR d.type_name = ?) "
                            + "ORDER BY r.reviewed_id DESC LIMIT 1",
                    context.getUserId(), processId, process.getTypeNmae() == null ? "" : process.getTypeNmae().trim());
            if (!delegated.isEmpty()) {
                Long reviewedId = toLong(delegated.get(0).get("reviewed_id"));
                reviewed = reviewedId == null ? null : reviewedDao.findById(reviewedId).orElse(null);
                delegatedFrom = delegated.get(0).get("real_name") == null ? "委托人" : String.valueOf(delegated.get(0).get("real_name"));
            }
        }
        if (reviewed == null || reviewed.getStatusId() == null || reviewed.getStatusId() != 23L) {
            return ToolResult.error("该申请不在你的待审批列表中，或你已经处理过");
        }
        if (delegatedFrom != null) {
            advice = "代 " + delegatedFrom + " 审批：" + advice;
        }

        Map<String, Object> wfResult = workflowService.handleDecision(process, me, reviewed, decision, advice, context.getUserId());
        if (wfResult != null) {
            Map<String, Object> data = OaToolSupport.map(
                    "processId", processId,
                    "type", process.getTypeNmae() == null ? "" : process.getTypeNmae().trim(),
                    "title", process.getProcessName(),
                    "applicant", process.getUserId() == null ? "" : process.getUserId().getRealName(),
                    "decision", decision,
                    "advice", advice,
                    "status", decision,
                    "workflow", true,
                    "finished", Boolean.TRUE.equals(wfResult.get("finished")),
                    "nextNode", wfResult.get("nextNode") == null ? "" : wfResult.get("nextNode"));
            if (delegatedFrom != null) {
                data.put("delegatedFrom", delegatedFrom);
            }
            return ToolResult.success(String.valueOf(wfResult.get("summary")), data);
        }

        long statusId = "批准".equals(decision) ? 25L : 26L;
        Date now = new Date();
        reviewed.setAdvice(advice);
        reviewed.setStatusId(statusId);
        reviewed.setReviewedTime(now);
        reviewedDao.save(reviewed);

        process.setStatusId(statusId);
        processListDao.save(process);

        jdbc.update("UPDATE aoa_reviewed SET status_id = 32, advice = ?, reviewed_time = NOW() "
                + "WHERE pro_id = ? AND status_id = 23 AND reviewed_id <> ?",
                "流程已由 " + me.getRealName() + " 处理", processId, reviewed.getReviewedId());

        User applicant = process.getUserId();
        String type = process.getTypeNmae() == null ? "" : process.getTypeNmae().trim();

        try {
            String payload = "process|" + processId + "|" + type + "|" + process.getProcessName() + "|"
                    + (applicant == null ? "" : applicant.getRealName()) + "|" + decision + "|" + advice + "|"
                    + me.getRealName() + "|" + now.getTime();
            evidenceService.record("process", processId, process.getProcessName(), payload, context.getUserId());
        } catch (Exception ignored) {
            // evidence chain must never block approval
        }

        if (statusId == 25L && ("请假申请".equals(type) || "出差申请".equals(type))) {
            Attends attend = new Attends();
            attend.setHolidayDays(process.getProcseeDays());
            attend.setHolidayStart(process.getStartTime());
            attend.setUser(applicant);
            attend.setStatusId("请假申请".equals(type) ? 46L : 47L);
            attendceDao.save(attend);
        }

        boolean isLeader = applicant != null && applicant.getFatherId() != null
                && applicant.getFatherId().equals(me.getUserId());
        Long positionId = me.getPosition() == null ? null : me.getPosition().getId();

        if ("请假申请".equals(type)) {
            Holiday holiday = holidayDao.findByProId(process);
            if (holiday != null) {
                if (isLeader) {
                    holiday.setManagerAdvice(advice);
                }
                if (positionId != null && positionId == 7L) {
                    holiday.setPersonnelAdvice(advice);
                }
                holidayDao.save(holiday);
            }
        } else if ("费用报销".equals(type)) {
            Bursement bu = bursementDao.findByProId(process);
            if (bu != null) {
                if (isLeader) {
                    bu.setManagerAdvice(advice);
                }
                if (positionId != null && positionId == 5L) {
                    bu.setFinancialAdvice(advice);
                    bu.setBurseTime(now);
                    bu.setOperation(me);
                }
                bursementDao.save(bu);
            }
        } else if ("出差申请".equals(type)) {
            Evection ev = evectionDao.findByProId(process);
            if (ev != null) {
                if (isLeader) {
                    ev.setManagerAdvice(advice);
                }
                if (positionId != null && positionId == 7L) {
                    ev.setPersonnelAdvice(advice);
                }
                evectionDao.save(ev);
            }
        }

        String summary = "已" + decision + "流程 #" + processId + "（" + type + "「" + process.getProcessName()
                + "」，申请人：" + (applicant == null ? "" : applicant.getRealName()) + "），意见：" + advice;
        Map<String, Object> data = OaToolSupport.map(
                "processId", processId,
                "type", type,
                "title", process.getProcessName(),
                "applicant", applicant == null ? "" : applicant.getRealName(),
                "decision", decision,
                "advice", advice,
                "status", decision);
        if (delegatedFrom != null) {
            data.put("delegatedFrom", delegatedFrom);
        }
        return ToolResult.success(summary, data);
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
