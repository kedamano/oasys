package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.ApprovalRuleService;
import cn.gson.oasys.ai.service.ExpenseControlService;
import cn.gson.oasys.model.dao.processdao.BursementDao;
import cn.gson.oasys.model.dao.processdao.ProcessListDao;
import cn.gson.oasys.model.dao.processdao.ReviewedDao;
import cn.gson.oasys.model.dao.system.TypeDao;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.process.Bursement;
import cn.gson.oasys.model.entity.process.DetailsBurse;
import cn.gson.oasys.model.entity.process.ProcessList;
import cn.gson.oasys.model.entity.process.Reviewed;
import cn.gson.oasys.model.entity.system.SystemTypeList;
import cn.gson.oasys.model.entity.user.User;

@Component
public class CreateExpenseTool implements AiTool {

    @Autowired
    private OaToolSupport support;

    @Autowired
    private UserDao userDao;

    @Autowired
    private TypeDao typeDao;

    @Autowired
    private ProcessListDao processListDao;

    @Autowired
    private BursementDao bursementDao;

    @Autowired
    private ReviewedDao reviewedDao;

    @Autowired
    private ApprovalRuleService approvalRuleService;

    @Autowired
    private ExpenseControlService expenseControlService;

    @Override
    public String name() {
        return "create_expense_request";
    }

    @Override
    public String label() {
        return "发起费用报销";
    }

    @Override
    public String description() {
        return "为当前用户发起费用报销申请。需要标题、金额、事由；可选费用类别、报销方式（银行卡/现金/其他）、票据张数、发票号码和审批人（默认直属上级）。提交时会自动进行费控校验（限额、重复/连号/大额整数发票）。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema(
                "title", "!string", "amount", "!number", "reason", "!string",
                "category", "string", "expense_type", "string", "invoices", "integer", "invoice_nos", "string", "approver", "string");
        OaToolSupport.prop(schema, "title", "string", "报销标题，例如「12月差旅报销」");
        OaToolSupport.prop(schema, "amount", "number", "报销总金额（元）");
        OaToolSupport.prop(schema, "reason", "string", "报销事由说明");
        OaToolSupport.prop(schema, "category", "string", "费用类别，例如 差旅住宿/业务招待/办公采购/交通费/其他");
        OaToolSupport.enumProp(schema, "expense_type", "string", "报销方式，默认现金", "银行卡", "现金", "其他");
        OaToolSupport.prop(schema, "invoices", "integer", "票据张数，默认 1");
        OaToolSupport.prop(schema, "invoice_nos", "string", "发票号码，多个用逗号分隔，用于费控查重与登记台账");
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
        String title = OaToolSupport.requireString(arguments, "title");
        Double amount = OaToolSupport.optDouble(arguments, "amount");
        if (amount == null || amount <= 0) {
            return ToolResult.error("报销金额必须大于 0");
        }
        String reason = OaToolSupport.requireString(arguments, "reason");
        String expenseType = OaToolSupport.optString(arguments, "expense_type", "现金");
        String category = OaToolSupport.optString(arguments, "category", "其他");
        int invoices = Math.max(1, OaToolSupport.optInt(arguments, "invoices", 1));
        List<String> invoiceNos = new ArrayList<>();
        String rawNos = OaToolSupport.optString(arguments, "invoice_nos", "");
        for (String part : rawNos.split("[,，\\s]+")) {
            if (!part.trim().isEmpty()) {
                invoiceNos.add(part.trim());
            }
        }

        SystemTypeList type = typeDao.findByTypeModelAndTypeName("aoa_bursement", expenseType);
        if (type == null) {
            return ToolResult.error("不支持的报销方式: " + expenseType);
        }
        User approver = resolveApprover(user, OaToolSupport.optString(arguments, "approver", null));
        if (approver == null) {
            return ToolResult.error("未找到审批人，请先设置直属上级或指定审批人");
        }

        ProcessList process = new ProcessList();
        process.setTypeNmae("费用报销");
        process.setStatusId(23L);
        process.setDeeply(22L);
        process.setProcessName(title);
        process.setProcessDescribe(reason);
        process.setUserId(user);
        process.setApplyTime(new Date());
        process.setShenuser(approver.getUserName());
        process.setRejected(false);
        process = processListDao.save(process);

        Bursement bu = new Bursement();
        bu.setUsermoney(user);
        bu.setName(title);
        bu.setTypeId(type.getTypeId());
        bu.setAllinvoices(invoices);
        bu.setAllMoney(amount);
        bu.setProId(process);
        List<DetailsBurse> details = new ArrayList<>();
        DetailsBurse detail = new DetailsBurse();
        detail.setProduceTime(new Date());
        detail.setSubject("其他");
        detail.setDescript(reason);
        detail.setInvoices(invoices);
        detail.setDetailmoney(amount);
        detail.setBurs(bu);
        details.add(detail);
        bu.setDetails(details);
        bursementDao.save(bu);

        Reviewed reviewed = new Reviewed();
        reviewed.setUserId(approver);
        reviewed.setStatusId(23L);
        reviewed.setProId(process);
        reviewed.setDel(false);
        reviewedDao.save(reviewed);

        Map<String, Object> control = expenseControlService.checkExpense(user.getUserId(), amount, category, invoiceNos, process.getProcessId());
        boolean highRisk = "高风险".equals(control.get("level"));
        if (!invoiceNos.isEmpty()) {
            List<Map<String, Object>> invRows = new ArrayList<>();
            for (String no : invoiceNos) {
                Map<String, Object> inv = new java.util.LinkedHashMap<>();
                inv.put("invoiceNo", no);
                inv.put("amount", amount / invoiceNos.size());
                inv.put("category", category);
                inv.put("source", "ai");
                invRows.add(inv);
            }
            expenseControlService.recordInvoices(user.getUserId(), process.getProcessId(), invRows, "ai");
        }
        Map<String, Object> autoResult = highRisk ? new java.util.LinkedHashMap<>() : approvalRuleService.evaluate(process.getProcessId());
        boolean autoApproved = Boolean.TRUE.equals(autoResult.get("matched")) && Boolean.TRUE.equals(autoResult.get("success"));
        List<String> violationMessages = new ArrayList<>();
        Object rawViolations = control.get("violations");
        if (rawViolations instanceof List) {
            for (Object o : (List<?>) rawViolations) {
                if (o instanceof Map) {
                    violationMessages.add(String.valueOf(((Map<?, ?>) o).get("message")));
                }
            }
        }
        String controlNote = violationMessages.isEmpty() ? "；费控校验通过"
                : "；费控提示（" + control.get("level") + "）：" + String.join("；", violationMessages);

        String summary = "已提交费用报销 #" + process.getProcessId() + "：" + title + "，金额 ¥" + amount
                + "（" + expenseType + "），审批人：" + approver.getRealName()
                + (autoApproved ? "；命中自动审批规则「" + autoResult.get("rule") + "」已自动批准" : "")
                + controlNote;
        Map<String, Object> data = OaToolSupport.map(
                "processId", process.getProcessId(),
                "type", "费用报销",
                "title", title,
                "amount", amount,
                "category", category,
                "expenseType", expenseType,
                "invoices", invoices,
                "invoiceNos", invoiceNos,
                "approver", approver.getRealName(),
                "status", autoApproved ? "已批准" : "未处理",
                "autoApproved", autoApproved,
                "autoRule", autoResult.get("rule"),
                "expenseLevel", control.get("level"),
                "expenseViolations", control.get("violations"));
        return ToolResult.success(summary, data);
    }

    private User resolveApprover(User user, String name) {
        if (name != null && !name.isEmpty()) {
            User byName = userDao.findByUserName(name);
            if (byName != null) {
                return byName;
            }
            return userDao.findbyUserNameLike(name, PageRequest.of(0, 1)).getContent().stream().findFirst().orElse(null);
        }
        if (user.getFatherId() == null) {
            return null;
        }
        return userDao.findById(user.getFatherId()).orElse(null);
    }
}
