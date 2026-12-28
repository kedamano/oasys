package cn.gson.oasys.controller.ai;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.ApprovalRuleService;
import cn.gson.oasys.ai.service.EvidenceService;
import cn.gson.oasys.ai.service.OperationLogService;
import cn.gson.oasys.ai.service.WorkflowGenerationService;
import cn.gson.oasys.ai.service.WorkflowService;
import cn.gson.oasys.model.dao.processdao.ProcessListDao;
import cn.gson.oasys.model.dao.processdao.ReviewedDao;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.process.ProcessList;
import cn.gson.oasys.model.entity.process.Reviewed;
import cn.gson.oasys.model.entity.user.User;

@RestController
@RequestMapping("/api/workspace")
public class ProcessDesignerController {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserDao userDao;

    @Autowired
    private ProcessListDao processListDao;

    @Autowired
    private ReviewedDao reviewedDao;

    @Autowired
    private ApprovalRuleService ruleService;

    @Autowired
    private EvidenceService evidenceService;

    @Autowired
    private WorkflowService workflowService;

    @Autowired
    private WorkflowGenerationService workflowGenerationService;

    @Autowired
    private OperationLogService operationLogService;

    // ------------------------------------------------------------------
    // Process templates (low-code designer)
    // ------------------------------------------------------------------

    @GetMapping("/process-templates")
    public Map<String, Object> templates() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT t.id, t.name, t.category, t.description, t.form_fields, t.approvers, t.workflow_json, t.field_permissions_json, t.enabled, t.updated_at, "
                        + "(SELECT MAX(v.version) FROM ai_process_template_version v WHERE v.template_id = t.id AND v.status = 'published') AS published_version, "
                        + "u.real_name AS creator_name FROM ai_process_template t LEFT JOIN aoa_user u ON u.user_id = t.created_by "
                        + "ORDER BY t.id DESC")) {
            items.add(templateItem(row));
        }
        result.put("success", true);
        result.put("templates", items);
        return result;
    }

    @GetMapping("/process-templates/{id}")
    public Map<String, Object> templateDetail(@PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT t.id, t.name, t.category, t.description, t.form_fields, t.approvers, t.workflow_json, t.field_permissions_json, t.enabled, t.updated_at, "
                        + "(SELECT MAX(v.version) FROM ai_process_template_version v WHERE v.template_id = t.id AND v.status = 'published') AS published_version, "
                        + "u.real_name AS creator_name FROM ai_process_template t LEFT JOIN aoa_user u ON u.user_id = t.created_by "
                        + "WHERE t.id = ?", id);
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "流程模板不存在");
            return result;
        }
        result.put("success", true);
        result.put("template", templateItem(rows.get(0)));
        return result;
    }

    @PostMapping("/process-templates/ai-generate")
    public Map<String, Object> generateTemplate(@RequestBody(required = false) Map<String, Object> body) {
        return workflowGenerationService.suggest(optString(body, "text"));
    }

    @PostMapping("/process-templates")
    public Map<String, Object> createTemplate(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        String name = optString(body, "name");
        if (name.isEmpty()) {
            return fail(result, "请填写流程名称");
        }
        String fieldsJson = normalizeFields(body == null ? null : body.get("formFields"));
        if (fieldsJson == null) {
            return fail(result, "请至少配置一个表单字段，并填写字段名称");
        }
        Map<String, Object> workflow = normalizeWorkflow(body, null);
        if (workflow.get("error") != null) {
            return fail(result, String.valueOf(workflow.get("error")));
        }
        String workflowJson = (String) workflow.get("workflowJson");
        String approversJson = normalizeApprovers(body == null ? null : body.get("approvers"));
        if (approversJson == null && workflow.get("approvers") != null) {
            approversJson = ((JSONArray) workflow.get("approvers")).toJSONString();
        }
        if (approversJson == null) {
            return fail(result, "请至少配置一位审批人");
        }
        String fieldPermsJson = workflowService.normalizeFieldPermissions(body == null ? null : body.get("fieldPermissions"),
                parseArray(fieldsJson), parseObject(workflowJson));
        jdbc.update("INSERT INTO ai_process_template (name, category, description, form_fields, approvers, workflow_json, field_permissions_json, enabled, created_by, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, 1, ?, NOW(), NOW())",
                name, optString(body, "category"), optString(body, "description"), fieldsJson, approversJson, workflowJson, fieldPermsJson, userId);
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        result.put("success", true);
        result.put("id", id);
        result.put("message", "已创建流程模板「" + name + "」");
        operationLogService.record(userId, "流程模板", "创建", name, "分类：" + optString(body, "category"));
        return result;
    }

    @PutMapping("/process-templates/{id}")
    public Map<String, Object> updateTemplate(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM ai_process_template WHERE id = ?", Integer.class, id);
        if (exists == null || exists == 0) {
            return fail(result, "流程模板不存在");
        }
        String name = optString(body, "name");
        if (name.isEmpty()) {
            return fail(result, "请填写流程名称");
        }
        String fieldsJson = normalizeFields(body == null ? null : body.get("formFields"));
        if (fieldsJson == null) {
            return fail(result, "请至少配置一个表单字段，并填写字段名称");
        }
        Map<String, Object> workflow = normalizeWorkflow(body, id);
        if (workflow.get("error") != null) {
            return fail(result, String.valueOf(workflow.get("error")));
        }
        String workflowJson = (String) workflow.get("workflowJson");
        String approversJson = normalizeApprovers(body == null ? null : body.get("approvers"));
        if (approversJson == null && workflow.get("approvers") != null) {
            approversJson = ((JSONArray) workflow.get("approvers")).toJSONString();
        }
        List<Map<String, Object>> existingRows = jdbc.queryForList(
                "SELECT approvers, workflow_json, field_permissions_json FROM ai_process_template WHERE id = ?", id);
        String existingApprovers = existingRows.isEmpty() || existingRows.get(0).get("approvers") == null ? null : String.valueOf(existingRows.get(0).get("approvers"));
        String existingWorkflow = existingRows.isEmpty() || existingRows.get(0).get("workflow_json") == null ? null : String.valueOf(existingRows.get(0).get("workflow_json"));
        String existingPerms = existingRows.isEmpty() || existingRows.get(0).get("field_permissions_json") == null ? null : String.valueOf(existingRows.get(0).get("field_permissions_json"));
        if (approversJson == null) {
            approversJson = existingApprovers;
        }
        if (approversJson == null || "null".equals(approversJson)) {
            return fail(result, "请至少配置一位审批人");
        }
        String effectiveWorkflow = workflowJson != null ? workflowJson : existingWorkflow;
        String fieldPermsJson = body != null && body.containsKey("fieldPermissions")
                ? workflowService.normalizeFieldPermissions(body.get("fieldPermissions"), parseArray(fieldsJson), parseObject(effectiveWorkflow))
                : existingPerms;
        jdbc.update("UPDATE ai_process_template SET name = ?, category = ?, description = ?, form_fields = ?, approvers = ?, workflow_json = ?, field_permissions_json = ?, updated_at = NOW() WHERE id = ?",
                name, optString(body, "category"), optString(body, "description"), fieldsJson, approversJson, effectiveWorkflow, fieldPermsJson, id);
        result.put("success", true);
        result.put("message", "已更新流程模板「" + name + "」");
        operationLogService.record(userId, "流程模板", "更新", name, "模板 #" + id);
        if (workflowJson != null && existingWorkflow != null) {
            Map<String, Object> impact = workflowService.analyzeImpact(existingWorkflow, workflowJson);
            impact.put("runningInstances", workflowService.runningInstanceCount(id));
            result.put("impact", impact);
        }
        return result;
    }

    @DeleteMapping("/process-templates/{id}")
    public Map<String, Object> deleteTemplate(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT name FROM ai_process_template WHERE id = ?", id);
        int deleted = jdbc.update("DELETE FROM ai_process_template WHERE id = ?", id);
        result.put("success", deleted > 0);
        result.put("message", deleted > 0 ? "已删除流程模板" : "流程模板不存在");
        if (deleted > 0) {
            operationLogService.record(userId, "流程模板", "删除", rows.isEmpty() ? "#" + id : String.valueOf(rows.get(0).get("name")), "模板 #" + id);
        }
        return result;
    }

    @PostMapping("/process-templates/{id}/submit")
    public Map<String, Object> submitTemplate(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, name, form_fields, approvers, workflow_json, field_permissions_json FROM ai_process_template WHERE id = ? AND enabled = 1", id);
        if (rows.isEmpty()) {
            return fail(result, "流程模板不存在或已停用");
        }
        Map<String, Object> template = rows.get(0);
        User applicant = user(userId);
        if (applicant == null) {
            return fail(result, "用户不存在");
        }
        JSONArray fields = parseArray(template.get("form_fields"));
        Map<String, Object> values = new LinkedHashMap<>();
        if (body != null && body.get("values") instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) body.get("values")).entrySet()) {
                values.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        JSONObject fieldPerms = parseObject(template.get("field_permissions_json"));
        JSONObject submitPerms = fieldPerms == null ? null : fieldPerms.getJSONObject("submit");
        Map<String, Object> effectiveValues = new LinkedHashMap<>();
        StringBuilder description = new StringBuilder();
        for (int i = 0; i < fields.size(); i++) {
            JSONObject field = fields.getJSONObject(i);
            String key = field.getString("key");
            String label = field.getString("label");
            boolean required = Boolean.TRUE.equals(field.getBoolean("required"));
            String permission = submitPerms == null ? null : submitPerms.getString(key);
            if (permission == null) {
                permission = required ? "required" : "editable";
            }
            if ("hidden".equals(permission)) {
                continue;
            }
            String value = values.get(key) == null ? "" : String.valueOf(values.get(key)).trim();
            if (("required".equals(permission) || required) && value.isEmpty()) {
                return fail(result, "请填写必填项：" + label);
            }
            effectiveValues.put(key, value);
            if (!value.isEmpty()) {
                if (description.length() > 0) {
                    description.append("；");
                }
                description.append(label).append("：").append(value);
            }
        }
        List<User> approvers = resolveApprovers(template.get("approvers"), applicant);
        if (approvers.isEmpty()) {
            return fail(result, "未找到审批人，请先在模板中配置审批人或设置直属上级");
        }
        StringBuilder shenuser = new StringBuilder();
        for (User approver : approvers) {
            if (shenuser.length() > 0) {
                shenuser.append(";");
            }
            shenuser.append(approver.getUserName());
        }
        String title = optString(body, "title");
        if (title.isEmpty()) {
            title = template.get("name") + "（" + applicant.getRealName() + "）";
        }
        ProcessList process = new ProcessList();
        process.setTypeNmae(String.valueOf(template.get("name")));
        process.setStatusId(23L);
        process.setDeeply(22L);
        process.setProcessName(title);
        process.setProcessDescribe(description.toString());
        process.setUserId(applicant);
        process.setApplyTime(new Date());
        process.setShenuser(shenuser.toString());
        process.setRejected(false);
        process = processListDao.save(process);
        Long processId = process.getProcessId();

        jdbc.update("INSERT INTO ai_process_form_data (process_id, template_id, values_json, created_at) VALUES (?, ?, ?, NOW())",
                processId, id, JSON.toJSONString(effectiveValues));

        Map<String, Object> version = workflowService.resolveVersion(id);
        String workflowJson = "";
        Integer templateVersion = null;
        if (version != null) {
            workflowJson = String.valueOf(version.get("workflowJson"));
            templateVersion = version.get("version") == null ? null : ((Number) version.get("version")).intValue();
        } else if (template.get("workflow_json") != null) {
            workflowJson = String.valueOf(template.get("workflow_json")).trim();
        }
        Map<String, Object> wfStart = null;
        if (!workflowJson.isEmpty() && !"null".equals(workflowJson)) {
            wfStart = workflowService.start(process, id, templateVersion, workflowJson, effectiveValues);
        }
        boolean workflowStarted = wfStart != null && Boolean.TRUE.equals(wfStart.get("success"));
        if (!workflowStarted) {
            for (User approver : approvers) {
                Reviewed reviewed = new Reviewed();
                reviewed.setUserId(approver);
                reviewed.setStatusId(23L);
                reviewed.setProId(process);
                reviewed.setDel(false);
                reviewedDao.save(reviewed);
            }
            String noticeTitle = "【待审批】" + applicant.getRealName() + " 提交了「" + template.get("name") + "」";
            String noticeContent = description.length() > 200 ? description.substring(0, 200) + "…" : description.toString();
            for (User approver : approvers) {
                if (!approver.getUserId().equals(userId)) {
                    notify(userId, approver.getUserId(), noticeTitle, noticeContent);
                }
            }
        }

        Map<String, Object> autoResult = ruleService.evaluate(processId);
        boolean autoApproved = Boolean.TRUE.equals(autoResult.get("matched")) && Boolean.TRUE.equals(autoResult.get("success"));
        result.put("success", true);
        result.put("processId", processId);
        result.put("autoApproved", autoApproved);
        result.put("autoRule", autoResult.get("rule"));
        result.put("workflow", workflowStarted);
        result.put("templateVersion", templateVersion);
        if (workflowStarted) {
            result.put("workflowFinished", Boolean.TRUE.equals(wfStart.get("finished")));
            result.put("workflowApproved", Boolean.TRUE.equals(wfStart.get("approved")));
            result.put("nextNode", wfStart.get("nextNode"));
        }
        String message;
        if (autoApproved) {
            message = "已提交「" + template.get("name") + "」，并命中自动审批规则「" + autoResult.get("rule") + "」自动批准";
        } else if (workflowStarted) {
            if (Boolean.TRUE.equals(wfStart.get("finished"))) {
                message = "已提交「" + template.get("name") + "」，流程已按设计图自动完成";
            } else {
                message = "已提交「" + template.get("name") + "」，流程已按设计图流转到「" + wfStart.get("nextNode") + "」";
            }
        } else {
            message = "已提交「" + template.get("name") + "」，等待 " + approvers.size() + " 位审批人处理";
        }
        result.put("message", message);
        return result;
    }

    @GetMapping("/processes/{processId}/workflow")
    public Map<String, Object> processWorkflow(@PathVariable("processId") Long processId) {
        Map<String, Object> detail = workflowService.detail(processId);
        if (detail == null) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", false);
            result.put("message", "该流程未使用可视化工作流");
            return result;
        }
        return detail;
    }

    @GetMapping("/processes/{processId}/form")
    public Map<String, Object> processForm(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId) {
        return workflowService.formData(processId, userId);
    }

    @PostMapping("/processes/{processId}/form")
    public Map<String, Object> saveProcessForm(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> values = new LinkedHashMap<>();
        if (body != null && body.get("values") instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) body.get("values")).entrySet()) {
                values.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        return workflowService.saveFormData(processId, userId, values);
    }

    @GetMapping("/processes/{processId}/replay")
    public Map<String, Object> replayProcess(@PathVariable("processId") Long processId) {
        return workflowService.replay(processId);
    }

    @GetMapping("/process-templates/{id}/versions")
    public Map<String, Object> templateVersions(@PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("versions", workflowService.listVersions(id));
        return result;
    }

    @PostMapping("/process-templates/{id}/versions/publish")
    public Map<String, Object> publishTemplateVersion(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        Integer gray = null;
        if (body != null && body.get("grayPercent") != null) {
            try {
                gray = Integer.parseInt(String.valueOf(body.get("grayPercent")).trim());
            } catch (Exception ignored) {
                gray = 100;
            }
        }
        Map<String, Object> result = workflowService.publishVersion(id, gray, userId);
        if (Boolean.TRUE.equals(result.get("success"))) {
            operationLogService.record(userId, "流程模板", "发布版本", "模板 #" + id,
                    "版本 " + result.get("version") + "，灰度 " + result.get("grayPercent") + "%");
        }
        return result;
    }

    @PostMapping("/process-templates/{id}/versions/{version}/rollback")
    public Map<String, Object> rollbackTemplateVersion(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @PathVariable("version") Integer version) {
        Map<String, Object> result = workflowService.rollbackVersion(id, version);
        if (Boolean.TRUE.equals(result.get("success"))) {
            operationLogService.record(userId, "流程模板", "回滚版本", "模板 #" + id, "回滚到版本 " + version);
        }
        return result;
    }

    @PostMapping("/process-templates/{id}/simulate")
    public Map<String, Object> simulateTemplate(@PathVariable("id") Long id, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT workflow_json FROM ai_process_template WHERE id = ?", id);
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "流程模板不存在");
            return result;
        }
        String workflowJson = rows.get(0).get("workflow_json") == null ? "" : String.valueOf(rows.get(0).get("workflow_json")).trim();
        if (workflowJson.isEmpty() || "null".equals(workflowJson)) {
            Map<String, Object> version = workflowService.resolveVersion(id);
            if (version != null) {
                workflowJson = String.valueOf(version.get("workflowJson"));
            }
        }
        if (workflowJson.isEmpty() || "null".equals(workflowJson)) {
            result.put("success", false);
            result.put("message", "该模板还没有配置流程图");
            return result;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        Map<String, String> decisions = new LinkedHashMap<>();
        if (body != null) {
            if (body.get("values") instanceof Map) {
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) body.get("values")).entrySet()) {
                    values.put(String.valueOf(entry.getKey()), entry.getValue());
                }
            }
            if (body.get("decisions") instanceof Map) {
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) body.get("decisions")).entrySet()) {
                    decisions.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
                }
            }
        }
        return workflowService.simulate(workflowJson, values, decisions);
    }

    @GetMapping("/workflow/monitor")
    public Map<String, Object> workflowMonitor(@RequestParam(required = false) String status,
            @RequestParam(required = false) Long templateId, @RequestParam(required = false) String keyword,
            @RequestParam(required = false, defaultValue = "50") Integer limit) {
        return workflowService.monitor(status, templateId, keyword, limit);
    }

    @PostMapping("/workflow/urge")
    public Map<String, Object> urgeWorkflowOverdue() {
        return workflowService.urgeOverdue();
    }

    @PostMapping("/workflow/timeouts/run")
    public Map<String, Object> runWorkflowTimeouts() {
        return workflowService.processTimeouts();
    }

    @PostMapping("/processes/{processId}/signal")
    public Map<String, Object> signalProcess(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId,
            @RequestBody(required = false) Map<String, Object> body) {
        String name = body == null || body.get("name") == null ? "" : String.valueOf(body.get("name")).trim();
        return workflowService.signal(processId, name, userId);
    }

    @PostMapping("/process-templates/{id}/impact")
    public Map<String, Object> templateImpact(@PathVariable("id") Long id, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT workflow_json FROM ai_process_template WHERE id = ?", id);
        if (rows.isEmpty()) {
            return fail(result, "流程模板不存在");
        }
        String oldWorkflow = rows.get(0).get("workflow_json") == null ? null : String.valueOf(rows.get(0).get("workflow_json"));
        Object raw = body == null ? null : (body.get("workflow") != null ? body.get("workflow") : body.get("workflowJson"));
        String newWorkflow = null;
        if (raw != null) {
            Map<String, Object> norm = workflowService.normalize(raw, id);
            if (!Boolean.TRUE.equals(norm.get("success"))) {
                return fail(result, String.valueOf(norm.get("message")));
            }
            newWorkflow = String.valueOf(norm.get("workflowJson"));
        }
        Map<String, Object> impact = workflowService.analyzeImpact(oldWorkflow, newWorkflow);
        impact.put("runningInstances", workflowService.runningInstanceCount(id));
        result.put("success", true);
        result.put("impact", impact);
        return result;
    }

    @PostMapping("/process-templates/{id}/migrate")
    public Map<String, Object> migrateTemplateInstances(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isAdmin(userId)) {
            return fail(result, "仅管理员可迁移运行中实例");
        }
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT workflow_json FROM ai_process_template WHERE id = ?", id);
        if (rows.isEmpty()) {
            return fail(result, "流程模板不存在");
        }
        String workflowJson = rows.get(0).get("workflow_json") == null ? "" : String.valueOf(rows.get(0).get("workflow_json")).trim();
        if (workflowJson.isEmpty() || "null".equals(workflowJson)) {
            return fail(result, "当前模板还没有保存流程图");
        }
        Map<String, Object> outcome = workflowService.migrateInstances(id, workflowJson, userId);
        if (Boolean.TRUE.equals(outcome.get("success"))) {
            operationLogService.record(userId, "流程模板", "迁移实例", "模板 #" + id, String.valueOf(outcome.get("message")));
        }
        return outcome;
    }

    @GetMapping("/workflow/mining")
    public Map<String, Object> workflowMining(@RequestParam(required = false) Long templateId,
            @RequestParam(required = false, defaultValue = "30") Integer days) {
        return workflowService.mining(templateId, days);
    }

    @PostMapping("/workflow/instances/batch-terminate")
    public Map<String, Object> batchTerminate(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isAdmin(userId)) {
            return fail(result, "仅管理员可批量终止流程");
        }
        List<Long> ids = parseIds(body == null ? null : body.get("processIds"));
        Map<String, Object> outcome = workflowService.batchTerminate(ids, userId);
        if (Boolean.TRUE.equals(outcome.get("success"))) {
            operationLogService.record(userId, "流程实例", "批量终止", "共 " + ids.size() + " 条", String.valueOf(outcome.get("message")));
        }
        return outcome;
    }

    @PostMapping("/workflow/instances/batch-transfer")
    public Map<String, Object> batchTransfer(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isAdmin(userId)) {
            return fail(result, "仅管理员可批量转办流程");
        }
        String target = optString(body, "target");
        if (target.isEmpty()) {
            return fail(result, "请填写转办对象账号或姓名");
        }
        List<Long> ids = parseIds(body == null ? null : body.get("processIds"));
        Map<String, Object> outcome = workflowService.batchTransfer(ids, target, optString(body, "advice"), userId);
        if (Boolean.TRUE.equals(outcome.get("success"))) {
            operationLogService.record(userId, "流程实例", "批量转办", "共 " + ids.size() + " 条", "转办给 " + target);
        }
        return outcome;
    }

    private List<Long> parseIds(Object raw) {
        List<Long> ids = new ArrayList<>();
        if (raw instanceof List) {
            for (Object entry : (List<?>) raw) {
                Long id = toLong(entry);
                if (id != null && !ids.contains(id)) {
                    ids.add(id);
                }
            }
        } else if (raw != null) {
            for (String part : String.valueOf(raw).split("[,;，；\s]+")) {
                Long id = toLong(part);
                if (id != null && !ids.contains(id)) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    private boolean isAdmin(Long userId) {
        if (userId == null) {
            return false;
        }
        try {
            Long roleId = jdbc.queryForObject("SELECT role_id FROM aoa_user WHERE user_id = ?", Long.class, userId);
            return roleId != null && roleId <= 4L;
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // Auto-approval rules
    // ------------------------------------------------------------------

    @GetMapping("/approval-rules")
    public Map<String, Object> rules() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT id, name, type_name, condition_field, operator, condition_value, action, advice, enabled, created_at "
                        + "FROM ai_approval_rule ORDER BY id DESC")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("name", row.get("name"));
            item.put("typeName", row.get("type_name") == null ? "" : row.get("type_name"));
            item.put("conditionField", row.get("condition_field"));
            item.put("operator", row.get("operator"));
            item.put("conditionValue", row.get("condition_value"));
            item.put("action", row.get("action"));
            item.put("advice", row.get("advice") == null ? "" : row.get("advice"));
            item.put("enabled", num(row.get("enabled")) == 1L);
            item.put("createdAt", fmt(row.get("created_at")));
            items.add(item);
        }
        result.put("success", true);
        result.put("rules", items);
        return result;
    }

    @PostMapping("/approval-rules")
    public Map<String, Object> createRule(@RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        String name = optString(body, "name");
        String field = optString(body, "conditionField");
        String operator = optString(body, "operator");
        String value = optString(body, "conditionValue");
        if (name.isEmpty()) {
            return fail(result, "请填写规则名称");
        }
        if (!"amount".equals(field) && !"days".equals(field) && !"title".equals(field) && !"type".equals(field)) {
            return fail(result, "条件字段只能是 amount / days / title / type");
        }
        if (!"<=".equals(operator) && !"<".equals(operator) && !">=".equals(operator) && !">".equals(operator)
                && !"=".equals(operator) && !"contains".equals(operator)) {
            return fail(result, "条件运算符不支持");
        }
        if (value.isEmpty()) {
            return fail(result, "请填写条件值");
        }
        jdbc.update("INSERT INTO ai_approval_rule (name, type_name, condition_field, operator, condition_value, action, advice, enabled, created_at) "
                + "VALUES (?, ?, ?, ?, ?, 'auto_approve', ?, 1, NOW())",
                name, optString(body, "typeName"), field, operator, value, optString(body, "advice"));
        result.put("success", true);
        result.put("message", "已新增自动审批规则「" + name + "」");
        return result;
    }

    @PostMapping("/approval-rules/ai-generate")
    public Map<String, Object> generateRule(@RequestBody Map<String, Object> body) {
        return ruleService.suggestRule(optString(body, "text"));
    }

    @DeleteMapping("/approval-rules/{id}")
    public Map<String, Object> deleteRule(@PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        int deleted = jdbc.update("DELETE FROM ai_approval_rule WHERE id = ?", id);
        result.put("success", deleted > 0);
        result.put("message", deleted > 0 ? "已删除规则" : "规则不存在");
        return result;
    }

    @PostMapping("/approval-rules/run")
    public Map<String, Object> runRules() {
        return ruleService.runAll();
    }

    // ------------------------------------------------------------------
    // Evidence chain
    // ------------------------------------------------------------------

    @GetMapping("/evidence")
    public Map<String, Object> evidence(@RequestParam(required = false, defaultValue = "20") Integer limit) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("records", evidenceService.list(limit));
        result.put("chain", evidenceService.verify());
        return result;
    }

    @PostMapping("/evidence/verify")
    public Map<String, Object> verifyEvidence() {
        return evidenceService.verify();
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private Map<String, Object> templateItem(Map<String, Object> row) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", toLong(row.get("id")));
        item.put("name", row.get("name"));
        item.put("category", row.get("category") == null ? "" : row.get("category"));
        item.put("description", row.get("description") == null ? "" : row.get("description"));
        item.put("formFields", parseArray(row.get("form_fields")));
        item.put("approvers", parseArray(row.get("approvers")));
        item.put("workflow", parseObject(row.get("workflow_json")));
        item.put("fieldPermissions", parseObject(row.get("field_permissions_json")));
        item.put("publishedVersion", row.get("published_version") == null ? null : toLong(row.get("published_version")));
        item.put("enabled", num(row.get("enabled")) == 1L);
        item.put("creator", row.get("creator_name") == null ? "" : row.get("creator_name"));
        item.put("updatedAt", fmt(row.get("updated_at")));
        return item;
    }

    private Map<String, Object> normalizeWorkflow(Map<String, Object> body, Long selfTemplateId) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (body == null) {
            return out;
        }
        Object raw = body.get("workflow") != null ? body.get("workflow") : body.get("workflowJson");
        if (raw == null) {
            return out;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty() || "null".equals(text)) {
            return out;
        }
        Map<String, Object> norm = workflowService.normalize(raw, selfTemplateId);
        if (!Boolean.TRUE.equals(norm.get("success"))) {
            out.put("error", norm.get("message"));
            return out;
        }
        out.put("workflowJson", norm.get("workflowJson"));
        out.put("approvers", norm.get("approvers"));
        return out;
    }

    private JSONObject parseObject(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty() || "null".equals(text)) {
            return null;
        }
        try {
            return JSON.parseObject(text);
        } catch (Exception e) {
            return null;
        }
    }

    private JSONArray parseArray(Object raw) {
        if (raw == null) {
            return new JSONArray();
        }
        try {
            JSONArray array = JSON.parseArray(String.valueOf(raw));
            return array == null ? new JSONArray() : array;
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private String normalizeFields(Object raw) {
        if (raw == null) {
            return null;
        }
        JSONArray fields = new JSONArray();
        if (raw instanceof List) {
            for (Object entry : (List<?>) raw) {
                if (!(entry instanceof Map)) {
                    continue;
                }
                Map<?, ?> map = (Map<?, ?>) entry;
                String label = map.get("label") == null ? "" : String.valueOf(map.get("label")).trim();
                if (label.isEmpty()) {
                    continue;
                }
                String key = map.get("key") == null ? "" : String.valueOf(map.get("key")).trim();
                if (key.isEmpty()) {
                    key = "field_" + (fields.size() + 1);
                }
                String type = map.get("type") == null ? "text" : String.valueOf(map.get("type")).trim();
                if (!"text".equals(type) && !"textarea".equals(type) && !"number".equals(type)
                        && !"date".equals(type) && !"select".equals(type)) {
                    type = "text";
                }
                JSONObject field = new JSONObject();
                field.put("key", key);
                field.put("label", label);
                field.put("type", type);
                field.put("required", Boolean.TRUE.equals(map.get("required")) || "true".equals(String.valueOf(map.get("required"))));
                if ("select".equals(type)) {
                    field.put("options", map.get("options") == null ? "" : String.valueOf(map.get("options")).trim());
                }
                fields.add(field);
            }
        }
        return fields.isEmpty() ? null : fields.toJSONString();
    }

    private String normalizeApprovers(Object raw) {
        if (raw == null) {
            return null;
        }
        JSONArray approvers = new JSONArray();
        if (raw instanceof List) {
            for (Object entry : (List<?>) raw) {
                String name = entry == null ? "" : String.valueOf(entry).trim();
                if (!name.isEmpty() && !approvers.contains(name)) {
                    approvers.add(name);
                }
            }
        } else {
            for (String part : String.valueOf(raw).split("[,;，；、\\s]+")) {
                String name = part.trim();
                if (!name.isEmpty() && !approvers.contains(name)) {
                    approvers.add(name);
                }
            }
        }
        return approvers.isEmpty() ? null : approvers.toJSONString();
    }

    private List<User> resolveApprovers(Object raw, User applicant) {
        List<User> users = new ArrayList<>();
        JSONArray names = parseArray(raw);
        for (int i = 0; i < names.size(); i++) {
            String key = names.getString(i);
            if (key == null || key.trim().isEmpty()) {
                continue;
            }
            User user = userDao.findByUserName(key.trim());
            if (user == null) {
                List<User> matches = userDao.findbyUserNameLike(key.trim(), org.springframework.data.domain.PageRequest.of(0, 1)).getContent();
                user = matches.isEmpty() ? null : matches.get(0);
            }
            if (user != null && !users.contains(user)) {
                users.add(user);
            }
        }
        if (users.isEmpty() && applicant.getFatherId() != null) {
            userDao.findById(applicant.getFatherId()).ifPresent(users::add);
        }
        return users;
    }

    private void notify(Long fromUserId, Long toUserId, String title, String content) {
        jdbc.update("INSERT INTO aoa_notice_list (title, content, notice_time, modify_time, user_id, status_id, type_id, is_top) "
                + "VALUES (?, ?, NOW(), NOW(), ?, 1, 15, 0)", title, content, fromUserId);
        Long noticeId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO aoa_notice_user_relation (relatin_notice_id, relatin_user_id, is_read) VALUES (?, ?, 0)",
                noticeId, toUserId);
    }

    private String fmt(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime().format(DT);
        }
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).format(DT);
        }
        if (value instanceof java.util.Date) {
            return new Timestamp(((java.util.Date) value).getTime()).toLocalDateTime().format(DT);
        }
        return String.valueOf(value);
    }

    private String optString(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return "";
        }
        return String.valueOf(body.get(key)).trim();
    }

    private User user(Long userId) {
        if (userId == null) {
            return null;
        }
        return userDao.findById(userId).orElse(null);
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

    private long num(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Boolean) {
            return ((Boolean) value) ? 1L : 0L;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private Map<String, Object> fail(Map<String, Object> result, String message) {
        result.put("success", false);
        result.put("message", message);
        return result;
    }
}
