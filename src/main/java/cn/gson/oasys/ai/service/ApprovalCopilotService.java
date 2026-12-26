package cn.gson.oasys.ai.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;
import cn.gson.oasys.ai.tool.OaToolSupport;
import cn.gson.oasys.model.dao.processdao.BursementDao;
import cn.gson.oasys.model.dao.processdao.HolidayDao;
import cn.gson.oasys.model.dao.processdao.ProcessListDao;
import cn.gson.oasys.model.dao.processdao.ReviewedDao;
import cn.gson.oasys.model.entity.process.Bursement;
import cn.gson.oasys.model.entity.process.Holiday;
import cn.gson.oasys.model.entity.process.ProcessList;
import cn.gson.oasys.model.entity.process.Reviewed;
import cn.gson.oasys.model.entity.user.User;

/**
 * Approval copilot: gathers application context, applicant history and policy
 * references, then asks the model for a risk assessment and advice draft.
 */
@Service
public class ApprovalCopilotService {

    private static final Logger logger = LoggerFactory.getLogger(ApprovalCopilotService.class);

    @Autowired
    private ProcessListDao processListDao;

    @Autowired
    private ReviewedDao reviewedDao;

    @Autowired
    private BursementDao bursementDao;

    @Autowired
    private HolidayDao holidayDao;

    @Autowired
    private KnowledgeService knowledgeService;

    @Autowired
    private ExpenseControlService expenseControlService;

    @Autowired
    private PromptService promptService;

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private OaToolSupport support;

    public Map<String, Object> analyze(Long userId, Long processId) {
        ProcessList process = processListDao.findById(processId).orElse(null);
        if (process == null) {
            return OaToolSupport.map("success", false, "message", "流程申请不存在");
        }
        User me = support.user(userId);
        Reviewed reviewed = reviewedDao.findByProIdAndUserId(processId, me);
        boolean isApplicant = process.getUserId() != null && process.getUserId().getUserId().equals(userId);
        if (reviewed == null && !isApplicant) {
            return OaToolSupport.map("success", false, "message", "无权查看该申请");
        }

        User applicant = process.getUserId();
        String type = process.getTypeNmae() == null ? "" : process.getTypeNmae().trim();
        String title = process.getProcessName() == null ? "" : process.getProcessName();
        String reason = process.getProcessDescribe() == null ? "" : process.getProcessDescribe();

        Double amount = null;
        Integer invoices = null;
        String expenseType = null;
        if ("费用报销".equals(type)) {
            Bursement bu = bursementDao.findByProId(process);
            if (bu != null) {
                amount = bu.getAllMoney();
                invoices = bu.getAllinvoices();
                expenseType = support.typeName(bu.getTypeId());
            }
        }
        String leaveType = null;
        Double leaveDays = null;
        if ("请假申请".equals(type)) {
            Holiday holiday = holidayDao.findByProId(process);
            if (holiday != null) {
                leaveType = support.typeName(holiday.getTypeId());
                leaveDays = holiday.getLeaveDays();
            }
        }

        int total = 0;
        int approved = 0;
        int rejected = 0;
        double historyExpense = 0;
        if (applicant != null) {
            List<ProcessList> history = processListDao.findByuserId(applicant.getUserId(), PageRequest.of(0, 100)).getContent();
            total = history.size();
            for (ProcessList item : history) {
                if (item.getStatusId() != null && item.getStatusId() == 25L) {
                    approved++;
                } else if (item.getStatusId() != null && item.getStatusId() == 26L) {
                    rejected++;
                }
                String itemType = item.getTypeNmae() == null ? "" : item.getTypeNmae().trim();
                if ("费用报销".equals(itemType)) {
                    Bursement bu = bursementDao.findByProId(item);
                    if (bu != null && bu.getAllMoney() != null) {
                        historyExpense += bu.getAllMoney();
                    }
                }
            }
        }

        List<String> signals = new ArrayList<>();
        String riskLevel = "低";
        if (amount != null) {
            signals.add("报销金额 ¥" + amount);
            if (amount > 5000) {
                riskLevel = "高";
            } else if (amount > 1000 && !"高".equals(riskLevel)) {
                riskLevel = "中";
            }
        }
        if ("费用报销".equals(type) && amount != null) {
            Map<String, Object> control = expenseControlService.checkProcessExpense(
                    applicant == null ? null : applicant.getUserId(), processId, amount);
            Object rawViolations = control.get("violations");
            if (rawViolations instanceof List) {
                for (Object o : (List<?>) rawViolations) {
                    if (o instanceof Map) {
                        Map<?, ?> v = (Map<?, ?>) o;
                        signals.add("费控：" + v.get("message"));
                        String lv = String.valueOf(v.get("level"));
                        if ("高".equals(lv)) {
                            riskLevel = "高";
                        } else if ("中".equals(lv) && !"高".equals(riskLevel)) {
                            riskLevel = "中";
                        }
                    }
                }
            }
        }
        if (leaveDays != null) {
            signals.add("请假天数 " + leaveDays + " 天");
            if (leaveDays > 5) {
                riskLevel = "高";
            } else if (leaveDays > 3 && !"高".equals(riskLevel)) {
                riskLevel = "中";
            }
        }
        if (rejected > 0) {
            signals.add("历史被驳回 " + rejected + " 次");
            riskLevel = "高";
        }
        if (total == 0) {
            signals.add("首次发起该类申请");
            if ("低".equals(riskLevel)) {
                riskLevel = "中";
            }
        }
        signals.add("历史申请 " + total + " 条（批准 " + approved + "，驳回 " + rejected + "）");
        if (historyExpense > 0) {
            signals.add("历史报销总额 ¥" + historyExpense);
        }

        List<Map<String, Object>> policies = knowledgeService.search(userId, type + " " + title + " " + reason, 3);

        Map<String, Object> context = new LinkedHashMap<>();
        context.put("process", OaToolSupport.map(
                "processId", process.getProcessId(),
                "type", type,
                "title", title,
                "reason", reason,
                "days", process.getProcseeDays(),
                "startTime", OaToolSupport.formatDateTime(process.getStartTime()),
                "endTime", OaToolSupport.formatDateTime(process.getEndTime()),
                "applyTime", OaToolSupport.formatDateTime(process.getApplyTime()),
                "amount", amount,
                "invoices", invoices,
                "expenseType", expenseType,
                "leaveType", leaveType,
                "leaveDays", leaveDays));
        context.put("applicant", applicant == null ? OaToolSupport.map() : OaToolSupport.map(
                "name", applicant.getRealName(),
                "dept", applicant.getDept() == null ? "" : applicant.getDept().getDeptName(),
                "position", applicant.getPosition() == null ? "" : applicant.getPosition().getName(),
                "hireDate", OaToolSupport.formatDate(applicant.getHireTime())));
        context.put("signals", signals);
        context.put("policies", policies);

        Map<String, Object> analysis = null;
        String generatedBy = "rule";
        PromptService.Choice promptChoice = null;
        if (llmClient.isConfigured()) {
            try {
                List<Map<String, Object>> messages = new ArrayList<>();
                String defaultPrompt = "你是 OASYS 的审批助手。请基于申请信息、申请人历史、风险信号和制度依据，给出专业、审慎的审批建议。"
                        + "严格输出 JSON（不要 markdown 代码块），字段：summary（一句话摘要）、riskLevel（低/中/高）、"
                        + "risks（字符串数组，最多 4 条）、policyBasis（字符串数组，只能引用 policies 中出现的标题和要点，禁止编造条款编号）、"
                        + "recommendation（建议批准/建议补充材料/建议驳回）、adviceDraft（可直接填入审批意见的草稿，30 字以内）。";
                promptChoice = promptService == null ? null : promptService.choose("copilot", defaultPrompt);
                messages.add(message("system", promptChoice == null ? defaultPrompt : promptChoice.getContent()));
                messages.add(message("user", "请分析以下申请：\n" + JSON.toJSONString(context)));
                LlmResponse response = llmClient.chat(messages, null, null);
                JSONObject parsed = parseJson(response.getContent());
                if (parsed != null) {
                    analysis = new LinkedHashMap<>();
                    analysis.put("summary", parsed.getString("summary"));
                    String llmRisk = parsed.getString("riskLevel");
                    analysis.put("riskLevel", "高".equals(riskLevel) ? "高" : (llmRisk == null ? riskLevel : llmRisk));
                    analysis.put("risks", toStringList(parsed.getJSONArray("risks")));
                    analysis.put("policyBasis", toStringList(parsed.getJSONArray("policyBasis")));
                    analysis.put("recommendation", parsed.getString("recommendation"));
                    analysis.put("adviceDraft", parsed.getString("adviceDraft"));
                    generatedBy = "ai";
                }
            } catch (Exception e) {
                logger.warn("Approval copilot LLM call failed, falling back to rules: {}", e.getMessage());
            }
        }
        if (promptChoice != null && promptService != null) {
            promptService.record("copilot", promptChoice.getVersion(), userId, analysis != null);
        }
        if (analysis == null) {
            analysis = ruleBasedAnalysis(process, applicant, type, title, reason, amount, leaveDays, rejected, total, policies, riskLevel);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("processId", processId);
        result.put("analysis", analysis);
        result.put("signals", signals);
        result.put("policies", policies);
        result.put("generatedBy", generatedBy);
        return result;
    }

    private Map<String, Object> ruleBasedAnalysis(ProcessList process, User applicant, String type, String title,
            String reason, Double amount, Double leaveDays, int rejected, int total,
            List<Map<String, Object>> policies, String riskLevel) {
        String applicantName = applicant == null ? "申请人" : applicant.getRealName();
        String dept = applicant == null || applicant.getDept() == null ? "" : applicant.getDept().getDeptName();
        StringBuilder summary = new StringBuilder();
        summary.append(applicantName).append(dept.isEmpty() ? "" : "（" + dept + "）")
                .append("提交了「").append(type).append("」申请「").append(title).append("」");
        if (amount != null) {
            summary.append("，金额 ¥").append(amount);
        }
        if (leaveDays != null) {
            summary.append("，请假 ").append(leaveDays).append(" 天");
        }
        if (!reason.isEmpty()) {
            summary.append("，事由：").append(reason);
        }
        summary.append("。");

        List<String> risks = new ArrayList<>();
        if (amount != null && amount > 5000) {
            risks.add("金额超过 5000 元，需总经理审批");
        } else if (amount != null && amount > 1000) {
            risks.add("金额超过 1000 元，需财务经理复核");
        }
        if (leaveDays != null && leaveDays > 3) {
            risks.add("请假超过 3 天，需人事经理复核");
        }
        if (rejected > 0) {
            risks.add("申请人历史有 " + rejected + " 次被驳回记录");
        }
        if (total == 0) {
            risks.add("申请人首次发起该类申请，建议核对材料完整性");
        }
        if (risks.isEmpty()) {
            risks.add("未发现明显风险点");
        }

        List<String> policyBasis = new ArrayList<>();
        for (Map<String, Object> policy : policies) {
            policyBasis.add(String.valueOf(policy.get("title")));
        }
        if (policyBasis.isEmpty()) {
            policyBasis.add("按公司审批流程执行");
        }

        String recommendation;
        String adviceDraft;
        if ("高".equals(riskLevel)) {
            recommendation = "建议补充材料";
            adviceDraft = "请补充相关说明和材料后再提交。";
        } else if ("中".equals(riskLevel)) {
            recommendation = "建议批准（关注风险点）";
            adviceDraft = "同意，请按制度执行。";
        } else {
            recommendation = "建议批准";
            adviceDraft = "同意。";
        }

        Map<String, Object> analysis = new LinkedHashMap<>();
        analysis.put("summary", summary.toString());
        analysis.put("riskLevel", riskLevel);
        analysis.put("risks", risks);
        analysis.put("policyBasis", policyBasis);
        analysis.put("recommendation", recommendation);
        analysis.put("adviceDraft", adviceDraft);
        return analysis;
    }

    private JSONObject parseJson(String content) {
        if (content == null || content.trim().isEmpty()) {
            return null;
        }
        String text = content.trim();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            int lastFence = text.lastIndexOf("```");
            if (firstNewline >= 0 && lastFence > firstNewline) {
                text = text.substring(firstNewline + 1, lastFence).trim();
            }
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            return JSON.parseObject(text.substring(start, end + 1));
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> toStringList(JSONArray array) {
        List<String> list = new ArrayList<>();
        if (array != null) {
            for (int i = 0; i < array.size(); i++) {
                String value = array.getString(i);
                if (value != null && !value.trim().isEmpty()) {
                    list.add(value.trim());
                }
            }
        }
        return list;
    }

    private Map<String, Object> message(String role, String content) {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("role", role);
        msg.put("content", content);
        return msg;
    }
}
