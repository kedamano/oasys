package cn.gson.oasys.ai.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;

/**
 * Turns a one-sentence approval requirement into a ready-to-edit workflow
 * draft (form fields, approvers and a validated node graph). When an LLM is
 * configured it is asked for structured JSON first; the result is always
 * validated by {@link WorkflowService#normalize(Object)} and falls back to a
 * deterministic Chinese rule parser so the feature keeps working offline.
 */
@Service
public class WorkflowGenerationService {

    private static final Logger logger = LoggerFactory.getLogger(WorkflowGenerationService.class);

    private static final Map<String, String> ROLE_TOKENS = new LinkedHashMap<>();

    static {
        ROLE_TOKENS.put("直属上级", "leader");
        ROLE_TOKENS.put("直接上级", "leader");
        ROLE_TOKENS.put("直接领导", "leader");
        ROLE_TOKENS.put("上级领导", "leader");
        ROLE_TOKENS.put("主管领导", "leader");
        ROLE_TOKENS.put("部门负责人", "leader");
        ROLE_TOKENS.put("本部门经理", "leader");
        ROLE_TOKENS.put("部门经理", "leader");
        ROLE_TOKENS.put("部门主管", "leader");
        ROLE_TOKENS.put("部门领导", "leader");
        ROLE_TOKENS.put("上级的上级", "leader:2");
        ROLE_TOKENS.put("二级上级", "leader:2");
        ROLE_TOKENS.put("分管领导", "leader:2");
        ROLE_TOKENS.put("分管副总", "leader:2");
        ROLE_TOKENS.put("副总裁", "leader:2");
        ROLE_TOKENS.put("副总", "leader:2");
        ROLE_TOKENS.put("董事长", "role:CEO");
        ROLE_TOKENS.put("总裁", "role:CEO");
        ROLE_TOKENS.put("CEO", "role:CEO");
        ROLE_TOKENS.put("ceo", "role:CEO");
        ROLE_TOKENS.put("总经理", "role:总经理");
        ROLE_TOKENS.put("财务总监", "deptleader:财务部");
        ROLE_TOKENS.put("财务经理", "deptleader:财务部");
        ROLE_TOKENS.put("财务部", "deptleader:财务部");
        ROLE_TOKENS.put("财务审核", "deptleader:财务部");
        ROLE_TOKENS.put("财务", "deptleader:财务部");
        ROLE_TOKENS.put("人事经理", "deptleader:人事部");
        ROLE_TOKENS.put("人事部", "deptleader:人事部");
        ROLE_TOKENS.put("人力资源", "deptleader:人事部");
        ROLE_TOKENS.put("人事", "deptleader:人事部");
        ROLE_TOKENS.put("HR", "deptleader:人事部");
        ROLE_TOKENS.put("hr", "deptleader:人事部");
        ROLE_TOKENS.put("市场经理", "deptleader:市场部");
        ROLE_TOKENS.put("市场部", "deptleader:市场部");
        ROLE_TOKENS.put("研发经理", "deptleader:研发部");
        ROLE_TOKENS.put("技术经理", "deptleader:研发部");
        ROLE_TOKENS.put("研发部", "deptleader:研发部");
        ROLE_TOKENS.put("技术部", "deptleader:研发部");
        ROLE_TOKENS.put("行政经理", "deptleader:总经办");
        ROLE_TOKENS.put("行政部", "deptleader:总经办");
        ROLE_TOKENS.put("行政", "deptleader:总经办");
        ROLE_TOKENS.put("法务", "role:法务");
        ROLE_TOKENS.put("合规", "role:法务");
        ROLE_TOKENS.put("风控", "role:法务");
        ROLE_TOKENS.put("主管", "leader");
        ROLE_TOKENS.put("上级", "leader");
    }

    private static final Map<String, String> DEPT_LABELS = new LinkedHashMap<>();

    static {
        DEPT_LABELS.put("财务部", "财务经理");
        DEPT_LABELS.put("人事部", "人事经理");
        DEPT_LABELS.put("市场部", "市场经理");
        DEPT_LABELS.put("研发部", "研发经理");
        DEPT_LABELS.put("总经办", "行政经理");
    }

    private static final Pattern RANGE_PATTERN = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*(万元|万|元|块|天|日|小时)?\\s*(?:到|至|~|～|—|-)\\s*(\\d+(?:\\.\\d+)?)\\s*(万元|万|元|块|天|日|小时)?");
    private static final Pattern THRESHOLD_PREFIX_PATTERN = Pattern.compile(
            "(超过|大于|高于|多于|超出|不低于|不少于|至少|以上|以内|以下|不超过|不高于|小于等于|最多|低于|小于|少于|不足|满|达到|等于)\\s*(\\d+(?:\\.\\d+)?)\\s*(万元|万|元|块|天|日|小时)?");
    private static final Pattern THRESHOLD_SUFFIX_PATTERN = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*(万元|万|元|块|天|日|小时)\\s*(以上|以内|以下|及以上|及以下|起|封顶)");
    private static final Pattern APPROVER_FALLBACK_PATTERN = Pattern.compile(
            "(?:由|经|交|给|需要|需|报|请(?!假|示|教|求|战|客|销|病|事|年|调|婚|产|丧|陪))\\s*([\\u4e00-\\u9fa5A-Za-z0-9_]{2,20}?)\\s*(?:审批|审核|批准|签字|会签|复核|确认|处理)");

    @Autowired(required = false)
    private LlmClient llmClient;

    @Autowired(required = false)
    private PromptService promptService;

    @Autowired
    private WorkflowService workflowService;

    @Autowired(required = false)
    private JdbcTemplate jdbc;

    public Map<String, Object> suggest(String text) {
        String input = text == null ? "" : text.trim();
        Map<String, Object> result = new LinkedHashMap<>();
        if (input.isEmpty()) {
            result.put("success", false);
            result.put("message", "请用一句话描述审批需求，例如：员工请假 3 天以上需要部门经理审批，超过 5 天加总经理审批");
            return result;
        }
        Map<String, Object> draft = null;
        String generatedBy = "rule";
        PromptService.Choice promptChoice = null;
        if (llmClient != null && llmClient.isConfigured()) {
            try {
                String defaultPrompt = llmPrompt();
                promptChoice = promptService == null ? null : promptService.choose("workflow_gen", defaultPrompt);
                List<Map<String, Object>> messages = new ArrayList<>();
                messages.add(message("system", promptChoice == null ? defaultPrompt : promptChoice.getContent()));
                messages.add(message("user", input));
                LlmResponse response = llmClient.chat(messages, null, null);
                JSONObject parsed = parseJsonObject(response == null ? null : response.getContent());
                if (parsed != null) {
                    draft = normalizeDraft(parsed, input);
                    if (draft != null) {
                        generatedBy = "ai";
                    } else {
                        logger.warn("LLM workflow draft rejected, falling back to rules");
                    }
                } else {
                    logger.warn("LLM workflow response was not valid JSON, falling back to rules");
                }
            } catch (Exception e) {
                logger.warn("Workflow generation LLM call failed, falling back to rules: {}", e.getMessage());
            }
        }
        if (promptChoice != null && promptService != null) {
            promptService.record("workflow_gen", promptChoice.getVersion(), null, draft != null);
        }
        if (draft == null) {
            draft = ruleBased(input);
        }
        if (draft == null) {
            result.put("success", false);
            result.put("message", "无法生成流程草稿，请补充审批人，例如：报销超过 5000 元由财务经理审批");
            return result;
        }
        result.put("success", true);
        result.put("generatedBy", generatedBy);
        result.putAll(draft);
        JSONObject wf = (JSONObject) draft.get("workflow");
        int nodeCount = wf == null || wf.getJSONArray("nodes") == null ? 0 : wf.getJSONArray("nodes").size();
        int edgeCount = wf == null || wf.getJSONArray("edges") == null ? 0 : wf.getJSONArray("edges").size();
        result.put("summary", "已生成 " + nodeCount + " 个节点、" + edgeCount + " 条连线");
        result.put("message", "ai".equals(generatedBy)
                ? "AI 已生成流程草稿，可打开流程设计器继续调整"
                : "已按描述生成流程草稿，可打开流程设计器继续调整");
        return result;
    }

    private String llmPrompt() {
        return "你是 OASYS 的流程设计助手。请把用户的一句话审批需求转换为可视化流程草稿，严格输出 JSON（不要 markdown 代码块或解释），结构："
                + "{\"name\":\"流程名称（20字以内）\",\"category\":\"分类，如 人事流程/财务流程/行政流程/法务流程/自定义流程\","
                + "\"description\":\"流程说明（40字以内）\","
                + "\"formFields\":[{\"key\":\"字段英文键\",\"label\":\"字段名称\",\"type\":\"text|textarea|number|date|select\",\"required\":true,\"options\":\"仅select时填写，逗号分隔\"}],"
                + "\"workflow\":{\"nodes\":[{\"id\":\"start_1\",\"type\":\"start\",\"name\":\"开始\",\"x\":80,\"y\":260}],\"edges\":[{\"id\":\"e1\",\"source\":\"start_1\",\"target\":\"approve_1\"}]}}。"
                + "只允许使用以下节点类型：start（唯一开始）、approve（单人审批，approvers 数组，mode 为 single 或 any）、joint（会签/依次审批，approvers 数组，mode 为 all/seq/any）、"
                + "condition（条件分支，conditions:[{field,operator,value,target}]，可选 defaultTarget，或 expression + expressionTarget）、"
                + "auto（自动审批，autoAction 为 approve 或 reject，可选 expression）、cc（抄送，recipients 数组，content 文案）、message（消息通知，recipients 数组，content 文案）、"
                + "timer（等待延迟，delayHours）、end（结束）。不要使用 input、form、output、task 等未列出的类型。"
                + "审批人写法：leader 表示直属上级，leader:2 表示上级的上级，role:总经理 表示总经理角色，deptleader:财务部 表示财务部负责人，也可以直接写用户账号或姓名。"
                + "条件字段：amount（金额）、days（天数）、hours（时长）、title（标题），或表单字段 key；运算符：<=、<、>=、>、=、!=、contains；"
                + "表达式支持 &&、||、括号，例如 amount >= 1000 && amount <= 5000。"
                + "重要：条件分支的跳转必须写在 conditions[].target / defaultTarget / expressionTarget 中，不要把条件分支的连线写进 edges；edges 只写普通节点之间的连线（如 start→approve、approve→condition、approve→end）。"
                + "流程必须从 start 出发、至少一个 end、所有节点连通且无环；approve/joint 节点必须配置 approvers；节点坐标 x 从 80 开始每列加 240，y 主线 260、条件分支 60。"
                + "示例（请假 3 天以上部门经理审批，超过 5 天加总经理审批）："
                + "{\"name\":\"请假审批\",\"category\":\"人事流程\",\"description\":\"员工请假审批流程\","
                + "\"formFields\":[{\"key\":\"days\",\"label\":\"请假天数\",\"type\":\"number\",\"required\":true},{\"key\":\"reason\",\"label\":\"请假事由\",\"type\":\"textarea\",\"required\":true}],"
                + "\"workflow\":{\"nodes\":["
                + "{\"id\":\"start_1\",\"type\":\"start\",\"name\":\"开始\",\"x\":80,\"y\":260},"
                + "{\"id\":\"cond_1\",\"type\":\"condition\",\"name\":\"天数判断\",\"x\":330,\"y\":260,\"conditions\":[{\"field\":\"days\",\"operator\":\">=\",\"value\":\"3\",\"target\":\"approve_1\"}],\"defaultTarget\":\"end_1\"},"
                + "{\"id\":\"approve_1\",\"type\":\"approve\",\"name\":\"部门经理审批\",\"x\":460,\"y\":60,\"approvers\":[\"leader\"],\"mode\":\"single\"},"
                + "{\"id\":\"cond_2\",\"type\":\"condition\",\"name\":\"天数判断\",\"x\":580,\"y\":260,\"conditions\":[{\"field\":\"days\",\"operator\":\">\",\"value\":\"5\",\"target\":\"approve_2\"}],\"defaultTarget\":\"end_1\"},"
                + "{\"id\":\"approve_2\",\"type\":\"approve\",\"name\":\"总经理审批\",\"x\":710,\"y\":60,\"approvers\":[\"role:总经理\"],\"mode\":\"single\"},"
                + "{\"id\":\"end_1\",\"type\":\"end\",\"name\":\"结束\",\"x\":830,\"y\":260}],"
                + "\"edges\":[{\"id\":\"e1\",\"source\":\"start_1\",\"target\":\"cond_1\"},{\"id\":\"e2\",\"source\":\"approve_1\",\"target\":\"cond_2\"},{\"id\":\"e3\",\"source\":\"approve_2\",\"target\":\"end_1\"}]}}";
    }

    private Map<String, Object> normalizeDraft(JSONObject parsed, String input) {
        String typeKey = detectType(input);
        String name = trim(parsed.getString("name"));
        if (name.isEmpty()) {
            name = typeName(typeKey, input);
        }
        if (name.length() > 40) {
            name = name.substring(0, 40);
        }
        String category = trim(parsed.getString("category"));
        if (category.isEmpty()) {
            category = typeCategory(typeKey);
        }
        String description = trim(parsed.getString("description"));
        if (description.isEmpty()) {
            description = "由 AI 根据描述生成";
        }
        List<Map<String, Object>> fields = normalizeFields(parsed.get("formFields"));
        if (fields.isEmpty()) {
            fields = defaultFields(typeKey);
        }
        Object rawWorkflow = parsed.get("workflow");
        if (rawWorkflow == null) {
            return null;
        }
        Object sanitized = sanitizeWorkflow(rawWorkflow);
        if (sanitized == null) {
            return null;
        }
        Map<String, Object> norm = workflowService.normalize(sanitized);
        if (!Boolean.TRUE.equals(norm.get("success"))) {
            logger.warn("LLM workflow draft failed validation: {} | draft={}", norm.get("message"), abbreviate(String.valueOf(sanitized), 800));
            return null;
        }
        JSONObject workflow = parseJsonObject(String.valueOf(norm.get("workflowJson")));
        if (workflow == null) {
            return null;
        }
        JSONArray approvers = norm.get("approvers") instanceof JSONArray ? (JSONArray) norm.get("approvers") : new JSONArray();
        if (approvers.isEmpty()) {
            return null;
        }
        if (!hasMeaningfulFlow(workflow)) {
            logger.warn("LLM workflow draft has no actionable condition or approval nodes, falling back to rules");
            return null;
        }
        Map<String, Object> draft = new LinkedHashMap<>();
        draft.put("name", name);
        draft.put("category", category);
        draft.put("description", description);
        draft.put("formFields", fields);
        draft.put("approvers", new ArrayList<>(approvers));
        draft.put("workflow", workflow);
        return draft;
    }

    private Object sanitizeWorkflow(Object raw) {
        JSONObject wf;
        if (raw instanceof String) {
            wf = parseJsonObject(String.valueOf(raw));
        } else if (raw instanceof Map) {
            wf = JSON.parseObject(JSON.toJSONString(raw));
        } else {
            return null;
        }
        if (wf == null) {
            return null;
        }
        JSONArray nodes = wf.getJSONArray("nodes");
        if (nodes == null || nodes.isEmpty()) {
            return null;
        }
        Map<String, String> nameToId = new LinkedHashMap<>();
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (node == null) {
                continue;
            }
            String id = trim(node.getString("id"));
            if (id.isEmpty()) {
                id = "n_" + (i + 1);
                node.put("id", id);
            }
            node.put("type", normalizeNodeType(trim(node.getString("type"))));
            String name = trim(node.getString("name"));
            if (!name.isEmpty()) {
                nameToId.put(name, id);
            }
            Object approversRaw = firstNonNull(node.get("approvers"), node.get("approver"), node.get("assignees"),
                    node.get("assignee"), node.get("reviewers"), node.get("users"));
            JSONArray approverTokens = normalizeTokenArray(approversRaw);
            JSONArray normalizedApprovers = new JSONArray();
            for (int j = 0; j < approverTokens.size(); j++) {
                String token = normalizeApproverToken(approverTokens.getString(j));
                if (!token.isEmpty() && !normalizedApprovers.contains(token)) {
                    normalizedApprovers.add(token);
                }
            }
            String nodeType = node.getString("type");
            if (normalizedApprovers.isEmpty() && ("approve".equals(nodeType) || "joint".equals(nodeType))) {
                normalizedApprovers.add("leader");
            }
            node.put("approvers", normalizedApprovers);
            Object recipientsRaw = firstNonNull(node.get("recipients"), node.get("recipient"), node.get("cc"),
                    node.get("notify"), node.get("to"));
            JSONArray recipientTokens = normalizeTokenArray(recipientsRaw);
            JSONArray normalizedRecipients = new JSONArray();
            for (int j = 0; j < recipientTokens.size(); j++) {
                String token = normalizeApproverToken(recipientTokens.getString(j));
                String resolved = resolveRecipientToken(token);
                if (resolved != null && !resolved.isEmpty() && !normalizedRecipients.contains(resolved)) {
                    normalizedRecipients.add(resolved);
                }
            }
            node.put("recipients", normalizedRecipients);
            if (node.get("x") == null) {
                node.put("x", 80 + i * 240);
            }
            if (node.get("y") == null) {
                node.put("y", 260);
            }
        }
        String startNodeId = null;
        String endNodeId = null;
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (node == null) {
                continue;
            }
            if ("start".equals(node.getString("type"))) {
                startNodeId = node.getString("id");
            } else if ("end".equals(node.getString("type"))) {
                endNodeId = node.getString("id");
            }
        }
        String resolvedStartId = startNodeId == null ? "start_1" : startNodeId;
        String resolvedEndId = endNodeId == null ? "end_1" : endNodeId;
        nameToId.putIfAbsent("开始", resolvedStartId);
        nameToId.putIfAbsent("start", resolvedStartId);
        nameToId.putIfAbsent("结束", resolvedEndId);
        nameToId.putIfAbsent("完成", resolvedEndId);
        nameToId.putIfAbsent("end", resolvedEndId);
        nameToId.putIfAbsent("finish", resolvedEndId);
        JSONArray edges = wf.getJSONArray("edges");
        if (edges == null) {
            edges = new JSONArray();
            wf.put("edges", edges);
        }
        Map<String, String> bypass = dropUnsupportedNodes(nodes, edges, resolvedEndId);
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (node == null) {
                continue;
            }
            JSONArray conditions = node.getJSONArray("conditions");
            if (conditions != null) {
                for (int j = 0; j < conditions.size(); j++) {
                    JSONObject cond = conditions.getJSONObject(j);
                    if (cond != null) {
                        String target = resolveTargetId(cond.getString("target"), nameToId);
                        target = bypass.getOrDefault(target, target);
                        cond.put("target", target.isEmpty() ? resolvedEndId : target);
                    }
                }
            }
            if ("condition".equals(node.getString("type"))) {
                boolean hasCond = conditions != null && !conditions.isEmpty();
                boolean hasDefault = !trim(node.getString("defaultTarget")).isEmpty();
                boolean hasExpr = !trim(node.getString("expression")).isEmpty();
                if (!hasCond && !hasDefault && !hasExpr) {
                    node.put("defaultTarget", resolvedEndId);
                }
            }
            if (node.containsKey("defaultTarget")) {
                String target = resolveTargetId(node.getString("defaultTarget"), nameToId);
                target = bypass.getOrDefault(target, target);
                node.put("defaultTarget", target);
            }
            if (node.containsKey("expressionTarget")) {
                String target = resolveTargetId(node.getString("expressionTarget"), nameToId);
                target = bypass.getOrDefault(target, target);
                node.put("expressionTarget", target);
            }
            if (node.containsKey("boundaryTarget")) {
                String target = resolveTargetId(node.getString("boundaryTarget"), nameToId);
                target = bypass.getOrDefault(target, target);
                node.put("boundaryTarget", target);
            }
        }
        Set<String> conditionIds = new HashSet<>();
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (node != null && "condition".equals(node.getString("type"))) {
                conditionIds.add(node.getString("id"));
            }
        }
        JSONArray normalEdges = new JSONArray();
        Set<String> nodeIds = new HashSet<>();
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (node != null) {
                nodeIds.add(node.getString("id"));
            }
        }
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (node == null) {
                continue;
            }
            JSONArray conditions = node.getJSONArray("conditions");
            if (conditions != null) {
                for (int j = 0; j < conditions.size(); j++) {
                    JSONObject cond = conditions.getJSONObject(j);
                    if (cond != null) {
                        String target = trim(cond.getString("target"));
                        if (!nodeIds.contains(target)) {
                            cond.put("target", resolvedEndId);
                        }
                    }
                }
            }
            for (String key : new String[] { "defaultTarget", "expressionTarget", "boundaryTarget" }) {
                if (node.containsKey(key)) {
                    String target = trim(node.getString(key));
                    if (!target.isEmpty() && !nodeIds.contains(target)) {
                        node.put(key, resolvedEndId);
                    }
                }
            }
        }
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            if (edge == null) {
                continue;
            }
            String source = resolveTargetId(edge.getString("source"), nameToId);
            String target = resolveTargetId(edge.getString("target"), nameToId);
            if (conditionIds.contains(source)) {
                continue;
            }
            edge.put("source", source);
            edge.put("target", target);
            normalEdges.add(edge);
        }
        edges.clear();
        edges.addAll(normalEdges);
        repairStartAndEnd(nodes, edges);
        return wf;
    }

    private Map<String, String> dropUnsupportedNodes(JSONArray nodes, JSONArray edges, String fallbackEndId) {
        Set<String> valid = new HashSet<>(Arrays.asList(
                "start", "approve", "joint", "condition", "message", "cc", "parallel", "join", "subprocess", "signal", "auto", "timer", "end"));
        Map<String, String> bypass = new LinkedHashMap<>();
        for (int i = nodes.size() - 1; i >= 0; i--) {
            JSONObject node = nodes.getJSONObject(i);
            if (node == null) {
                nodes.remove(i);
                continue;
            }
            String type = node.getString("type");
            if (valid.contains(type)) {
                continue;
            }
            String id = node.getString("id");
            String next = null;
            for (int j = 0; j < edges.size(); j++) {
                JSONObject edge = edges.getJSONObject(j);
                if (edge != null && id.equals(edge.getString("source"))) {
                    next = edge.getString("target");
                    break;
                }
            }
            bypass.put(id, next);
            nodes.remove(i);
        }
        if (bypass.isEmpty()) {
            return bypass;
        }
        for (String key : new ArrayList<>(bypass.keySet())) {
            String target = bypass.get(key);
            int guard = 0;
            while (target != null && bypass.containsKey(target) && guard++ < 10) {
                target = bypass.get(target);
            }
            bypass.put(key, target == null ? fallbackEndId : target);
        }
        JSONArray kept = new JSONArray();
        for (int j = 0; j < edges.size(); j++) {
            JSONObject edge = edges.getJSONObject(j);
            if (edge == null) {
                continue;
            }
            String source = edge.getString("source");
            String target = edge.getString("target");
            if (bypass.containsKey(source)) {
                continue;
            }
            if (bypass.containsKey(target)) {
                target = bypass.get(target);
                if (target == null || target.equals(source)) {
                    continue;
                }
                edge.put("target", target);
            }
            kept.add(edge);
        }
        edges.clear();
        edges.addAll(kept);
        return bypass;
    }

    private void repairStartAndEnd(JSONArray nodes, JSONArray edges) {
        boolean hasStart = false;
        boolean hasEnd = false;
        String startId = null;
        String endId = null;
        double maxX = 80;
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (node == null) {
                continue;
            }
            String type = node.getString("type");
            if ("start".equals(type)) {
                hasStart = true;
                startId = node.getString("id");
            }
            if ("end".equals(type)) {
                hasEnd = true;
                endId = node.getString("id");
            }
            maxX = Math.max(maxX, node.getDoubleValue("x"));
        }
        String resolvedStart = startId == null ? "start_1" : startId;
        String resolvedEnd = endId == null ? "end_1" : endId;
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            if (edge == null) {
                continue;
            }
            String source = trim(edge.getString("source"));
            String target = trim(edge.getString("target"));
            if ("start".equals(source) || "开始".equals(source) || "start_1".equals(source)) {
                edge.put("source", resolvedStart);
            }
            if ("end".equals(target) || "结束".equals(target) || "完成".equals(target) || "finish".equals(target) || "end_1".equals(target)) {
                edge.put("target", resolvedEnd);
            }
        }
        if (!hasStart) {
            nodes.add(0, node("start_1", "start", "开始", 80, 260));
        }
        if (!hasEnd) {
            nodes.add(node("end_1", "end", "结束", maxX + 250, 260));
        }
        if (!hasOutgoing(edges, resolvedStart)) {
            String firstTarget = null;
            for (int i = 0; i < nodes.size(); i++) {
                JSONObject node = nodes.getJSONObject(i);
                if (node == null || "start".equals(node.getString("type"))) {
                    continue;
                }
                String id = node.getString("id");
                if (!hasIncoming(edges, id)) {
                    firstTarget = id;
                    break;
                }
            }
            if (firstTarget == null) {
                for (int i = 0; i < nodes.size(); i++) {
                    JSONObject node = nodes.getJSONObject(i);
                    if (node != null && !"start".equals(node.getString("type"))) {
                        firstTarget = node.getString("id");
                        break;
                    }
                }
            }
            if (firstTarget != null && !firstTarget.equals(resolvedStart)) {
                edges.add(edge("e_start", resolvedStart, firstTarget));
            }
        }
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (node == null) {
                continue;
            }
            String id = node.getString("id");
            String type = node.getString("type");
            if ("end".equals(type) || "condition".equals(type) || "start".equals(type)) {
                continue;
            }
            if (!hasOutgoing(edges, id)) {
                edges.add(edge("e_end_" + i, id, resolvedEnd));
            }
        }
    }

    private boolean hasOutgoing(JSONArray edges, String nodeId) {
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            if (edge != null && nodeId.equals(edge.getString("source"))) {
                return true;
            }
        }
        return false;
    }

    private boolean hasIncoming(JSONArray edges, String nodeId) {
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            if (edge != null && nodeId.equals(edge.getString("target"))) {
                return true;
            }
        }
        return false;
    }

    private String normalizeApproverToken(String token) {
        String t = trim(token);
        if (t.isEmpty()) {
            return t;
        }
        if (t.startsWith("deptleader:")) {
            String dept = t.substring(11).trim();
            if (dept.isEmpty() || dept.contains("部门") || "本部门".equals(dept) || "所在部门".equals(dept) || "申请人部门".equals(dept)) {
                return "leader";
            }
            return t;
        }
        if (t.startsWith("role:")) {
            String role = t.substring(5).trim();
            switch (role) {
                case "部门经理":
                case "部门负责人":
                case "直属上级":
                case "上级":
                case "主管":
                    return "leader";
                case "财务经理":
                case "财务总监":
                case "财务":
                case "财务部":
                    return "deptleader:财务部";
                case "人事经理":
                case "人事":
                case "HR":
                case "hr":
                case "人力资源":
                    return "deptleader:人事部";
                case "市场经理":
                case "市场部":
                    return "deptleader:市场部";
                case "研发经理":
                case "技术经理":
                case "研发部":
                case "技术部":
                    return "deptleader:研发部";
                case "行政经理":
                case "行政部":
                case "行政":
                    return "deptleader:总经办";
                default:
                    return t;
            }
        }
        if ("部门经理".equals(t) || "部门负责人".equals(t) || "直属上级".equals(t) || "上级".equals(t)) {
            return "leader";
        }
        if ("财务经理".equals(t) || "财务总监".equals(t)) {
            return "deptleader:财务部";
        }
        if ("人事经理".equals(t) || "HR".equals(t) || "hr".equals(t)) {
            return "deptleader:人事部";
        }
        if ("总经理".equals(t)) {
            return "role:总经理";
        }
        if ("CEO".equals(t) || "ceo".equals(t) || "董事长".equals(t) || "总裁".equals(t)) {
            return "role:CEO";
        }
        return t;
    }

    private JSONArray normalizeTokenArray(Object raw) {
        JSONArray list = new JSONArray();
        if (raw instanceof JSONArray) {
            JSONArray array = (JSONArray) raw;
            for (int i = 0; i < array.size(); i++) {
                Object item = array.get(i);
                String token;
                if (item instanceof Map) {
                    Map<?, ?> map = (Map<?, ?>) item;
                    Object value = map.get("name") != null ? map.get("name") : (map.get("id") != null ? map.get("id") : map.get("username"));
                    token = trim(value == null ? null : String.valueOf(value));
                } else {
                    token = trim(item == null ? null : String.valueOf(item));
                }
                if (!token.isEmpty() && !list.contains(token)) {
                    list.add(token);
                }
            }
        } else if (raw instanceof String) {
            for (String part : String.valueOf(raw).split("[,;，；、\\s]+")) {
                String token = part.trim();
                if (!token.isEmpty() && !list.contains(token)) {
                    list.add(token);
                }
            }
        }
        return list;
    }

    private String resolveTargetId(String value, Map<String, String> nameToId) {
        String target = trim(value);
        if (target.isEmpty()) {
            return target;
        }
        return nameToId.getOrDefault(target, target);
    }

    private String normalizeNodeType(String type) {
        switch (type == null ? "" : type.toLowerCase()) {
            case "start":
            case "begin":
            case "entry":
                return "start";
            case "end":
            case "finish":
            case "stop":
                return "end";
            case "approve":
            case "approval":
            case "review":
            case "task":
            case "user_task":
                return "approve";
            case "joint":
            case "countersign":
            case "multi":
                return "joint";
            case "condition":
            case "decision":
            case "branch":
            case "gateway":
            case "exclusive":
                return "condition";
            case "message":
            case "notify":
            case "notification":
                return "message";
            case "cc":
            case "carbon_copy":
                return "cc";
            case "parallel":
            case "fork":
            case "parallel_gateway":
                return "parallel";
            case "join":
            case "merge":
            case "join_gateway":
                return "join";
            case "subprocess":
            case "sub_process":
            case "call":
                return "subprocess";
            case "signal":
            case "signal_catch":
                return "signal";
            case "auto":
            case "automatic":
                return "auto";
            case "timer":
            case "delay":
            case "wait":
                return "timer";
            default:
                return type;
        }
    }

    private boolean hasMeaningfulFlow(JSONObject workflow) {
        JSONArray nodes = workflow.getJSONArray("nodes");
        if (nodes == null) {
            return false;
        }
        int actionable = 0;
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (node == null) {
                continue;
            }
            String type = node.getString("type");
            if ("condition".equals(type)) {
                JSONArray conditions = node.getJSONArray("conditions");
                boolean hasCond = conditions != null && !conditions.isEmpty();
                boolean hasExpr = !trim(node.getString("expression")).isEmpty();
                if (!hasCond && !hasExpr) {
                    return false;
                }
            }
            if ("approve".equals(type) || "joint".equals(type) || "auto".equals(type)) {
                actionable++;
            }
        }
        return actionable > 0;
    }

    private List<Map<String, Object>> normalizeFields(Object raw) {
        List<Map<String, Object>> fields = new ArrayList<>();
        if (!(raw instanceof List)) {
            return fields;
        }
        for (Object entry : (List<?>) raw) {
            if (!(entry instanceof Map)) {
                continue;
            }
            Map<?, ?> map = (Map<?, ?>) entry;
            String label = trim(map.get("label") == null ? null : String.valueOf(map.get("label")));
            if (label.isEmpty()) {
                continue;
            }
            String key = trim(map.get("key") == null ? null : String.valueOf(map.get("key")));
            if (key.isEmpty()) {
                key = "field_" + (fields.size() + 1);
            }
            String type = trim(map.get("type") == null ? null : String.valueOf(map.get("type")));
            if (!"text".equals(type) && !"textarea".equals(type) && !"number".equals(type) && !"date".equals(type) && !"select".equals(type)) {
                type = "text";
            }
            boolean required = Boolean.TRUE.equals(map.get("required")) || "true".equals(String.valueOf(map.get("required")));
            Map<String, Object> field = new LinkedHashMap<>();
            field.put("key", key);
            field.put("label", label);
            field.put("type", type);
            field.put("required", required);
            if ("select".equals(type)) {
                field.put("options", trim(map.get("options") == null ? null : String.valueOf(map.get("options"))));
            }
            fields.add(field);
        }
        return fields;
    }

    // ------------------------------------------------------------------
    // Rule-based generation
    // ------------------------------------------------------------------

    private Map<String, Object> ruleBased(String input) {
        String typeKey = detectType(input);
        List<Clause> clauses = parseClauses(input);
        String defaultField = defaultConditionField(typeKey);
        for (Clause clause : clauses) {
            parseCondition(clause, defaultField);
            parseApprovers(clause);
            parseCcAndNotify(clause);
        }
        JSONObject workflow = buildWorkflow(clauses);
        Map<String, Object> norm = workflowService.normalize(workflow);
        if (!Boolean.TRUE.equals(norm.get("success"))) {
            logger.warn("Generated workflow failed validation: {}", norm.get("message"));
            workflow = simpleWorkflow();
            norm = workflowService.normalize(workflow);
        }
        if (!Boolean.TRUE.equals(norm.get("success"))) {
            return null;
        }
        JSONObject normalized = parseJsonObject(String.valueOf(norm.get("workflowJson")));
        JSONArray approvers = norm.get("approvers") instanceof JSONArray ? (JSONArray) norm.get("approvers") : new JSONArray();
        Map<String, Object> draft = new LinkedHashMap<>();
        draft.put("name", typeName(typeKey, input));
        draft.put("category", typeCategory(typeKey));
        draft.put("description", input.length() > 80 ? input.substring(0, 80) : input);
        draft.put("formFields", defaultFields(typeKey));
        draft.put("approvers", new ArrayList<>(approvers));
        draft.put("workflow", normalized);
        return draft;
    }

    private static class Clause {
        String text;
        String field;
        String operator;
        String value;
        String upper;
        boolean additive;
        boolean defaultClause;
        boolean autoApprove;
        boolean autoReject;
        List<String> approvers = new ArrayList<>();
        List<String> cc = new ArrayList<>();
        List<String> notify = new ArrayList<>();

        boolean hasCondition() {
            return field != null && operator != null && value != null;
        }

        boolean isRange() {
            return "range".equals(operator) && upper != null;
        }
    }

    private List<Clause> parseClauses(String input) {
        List<Clause> clauses = new ArrayList<>();
        String normalized = input.replace("；", "，").replace(";", "，").replace("。", "，").replace("\n", "，");
        for (String part : normalized.split("[，,]")) {
            String text = part.trim();
            if (text.isEmpty()) {
                continue;
            }
            Clause clause = new Clause();
            clause.text = text;
            clause.defaultClause = text.contains("否则") || text.startsWith("其余") || text.startsWith("其他")
                    || text.startsWith("不然") || text.startsWith("反之") || text.startsWith("未超过") || text.startsWith("未达到")
                    || text.startsWith("不满足") || text.startsWith("不满足条件");
            clause.autoApprove = text.contains("自动通过") || text.contains("自动批准") || text.contains("自动同意")
                    || text.contains("无需审批") || text.contains("免审批") || text.contains("直接通过");
            clause.autoReject = text.contains("自动驳回") || text.contains("自动拒绝");
            String additiveText = text.replace("加班", "");
            clause.additive = additiveText.contains("加") || additiveText.contains("再") || additiveText.contains("还需")
                    || additiveText.contains("并") || additiveText.contains("同时") || additiveText.contains("然后")
                    || additiveText.contains("之后") || additiveText.contains("随后");
            clauses.add(clause);
        }
        return clauses;
    }

    private void parseCondition(Clause clause, String defaultField) {
        String text = clause.text;
        Matcher range = RANGE_PATTERN.matcher(text);
        if (range.find()) {
            String unit = range.group(4) != null ? range.group(4) : range.group(2);
            double lower = parseAmount(range.group(1), unit);
            double upper = parseAmount(range.group(3), unit);
            if (upper > lower) {
                clause.field = fieldForUnit(unit, defaultField);
                clause.operator = "range";
                clause.value = fmtNumber(lower);
                clause.upper = fmtNumber(upper);
                return;
            }
        }
        Matcher prefix = THRESHOLD_PREFIX_PATTERN.matcher(text);
        if (prefix.find()) {
            String unit = prefix.group(3);
            clause.field = fieldForUnit(unit, defaultField);
            clause.operator = operatorFor(prefix.group(1));
            clause.value = fmtNumber(parseAmount(prefix.group(2), unit));
            return;
        }
        Matcher suffix = THRESHOLD_SUFFIX_PATTERN.matcher(text);
        if (suffix.find()) {
            String unit = suffix.group(2);
            clause.field = fieldForUnit(unit, defaultField);
            clause.operator = operatorFor(suffix.group(3));
            clause.value = fmtNumber(parseAmount(suffix.group(1), unit));
        }
    }

    private void parseApprovers(Clause clause) {
        String text = clause.text;
        for (String keyword : new String[] { "抄送", "知会", "通知", "提醒", "告知" }) {
            int index = text.indexOf(keyword);
            if (index >= 0) {
                text = text.substring(0, index);
            }
        }
        List<int[]> used = new ArrayList<>();
        List<ApproverMatch> matches = new ArrayList<>();
        for (Map.Entry<String, String> entry : ROLE_TOKENS.entrySet()) {
            int index = text.indexOf(entry.getKey());
            if (index >= 0) {
                matches.add(new ApproverMatch(index, entry.getKey().length(), entry.getValue()));
            }
        }
        if (jdbc != null) {
            try {
                for (Map<String, Object> row : jdbc.queryForList(
                        "SELECT user_name, real_name FROM aoa_user WHERE is_lock IS NULL OR is_lock = 0")) {
                    for (Object raw : new Object[] { row.get("real_name"), row.get("user_name") }) {
                        String name = raw == null ? "" : String.valueOf(raw).trim();
                        if (name.length() < 2) {
                            continue;
                        }
                        int index = text.indexOf(name);
                        if (index >= 0) {
                            matches.add(new ApproverMatch(index, name.length(), name));
                        }
                    }
                }
            } catch (Exception ignored) {
                // user directory unavailable: role keywords still work
            }
        }
        matches.sort((a, b) -> a.index != b.index ? Integer.compare(a.index, b.index) : Integer.compare(b.length, a.length));
        for (ApproverMatch match : matches) {
            boolean overlap = false;
            for (int[] range : used) {
                if (match.index < range[1] && match.index + match.length > range[0]) {
                    overlap = true;
                    break;
                }
            }
            if (overlap) {
                continue;
            }
            used.add(new int[] { match.index, match.index + match.length });
            if (!clause.approvers.contains(match.token)) {
                clause.approvers.add(match.token);
            }
        }
        if (clause.approvers.isEmpty()) {
            Matcher fallback = APPROVER_FALLBACK_PATTERN.matcher(text);
            if (fallback.find()) {
                String raw = fallback.group(1).replaceAll("^(?:加|再|并|同时|然后|之后|随后|先|后)", "");
                for (String part : raw.split("[和与及跟、\\s]+")) {
                    String token = part.trim();
                    if (token.length() >= 2 && !"系统".equals(token) && !"自动".equals(token) && !clause.approvers.contains(token)) {
                        clause.approvers.add(token);
                    }
                }
            }
        }
    }

    private void parseCcAndNotify(Clause clause) {
        String text = clause.text;
        for (String keyword : new String[] { "抄送", "知会" }) {
            int index = text.indexOf(keyword);
            if (index >= 0) {
                collectRecipients(text.substring(index + keyword.length()), clause.cc);
            }
        }
        for (String keyword : new String[] { "通知", "提醒", "告知" }) {
            int index = text.indexOf(keyword);
            if (index >= 0) {
                collectRecipients(text.substring(index + keyword.length()), clause.notify);
            }
        }
    }

    private void collectRecipients(String tail, List<String> target) {
        String cleaned = tail.replaceAll("^(?:给|至|到|：|:)", "").trim();
        if (cleaned.isEmpty()) {
            return;
        }
        for (String part : cleaned.split("[和与及跟、\\s]+")) {
            String name = part.trim();
            if (name.isEmpty()) {
                continue;
            }
            String token = null;
            if (name.contains("申请人") || name.contains("发起人")) {
                token = "applicant";
            } else if (name.contains("直属上级") || name.contains("部门经理") || name.contains("上级")) {
                token = "leader";
            } else {
                for (Map.Entry<String, String> entry : ROLE_TOKENS.entrySet()) {
                    if (name.contains(entry.getKey())) {
                        token = resolveRecipientToken(entry.getValue());
                        break;
                    }
                }
                if (token == null) {
                    token = resolveRecipientToken(name);
                }
            }
            if (token != null && !token.isEmpty() && !target.contains(token)) {
                target.add(token);
            }
        }
    }

    private String resolveRecipientToken(String token) {
        if (token == null || token.trim().isEmpty()) {
            return null;
        }
        String value = token.trim();
        if ("applicant".equals(value) || "leader".equals(value)) {
            return value;
        }
        if (jdbc != null) {
            try {
                if (value.startsWith("deptleader:") || value.startsWith("dept:")) {
                    String dept = value.startsWith("deptleader:") ? value.substring(11).trim() : value.substring(5).trim();
                    List<String> names = jdbc.queryForList(
                            "SELECT u.user_name FROM aoa_dept d JOIN aoa_user u ON u.user_id = d.deptmanager WHERE d.dept_name = ? LIMIT 1",
                            String.class, dept);
                    if (!names.isEmpty() && names.get(0) != null) {
                        return names.get(0);
                    }
                } else if (value.startsWith("role:")) {
                    String role = value.substring(5).trim();
                    List<String> names = jdbc.queryForList(
                            "SELECT u.user_name FROM aoa_user u JOIN aoa_role_ r ON r.role_id = u.role_id WHERE r.role_name = ? AND (u.is_lock IS NULL OR u.is_lock = 0) ORDER BY u.user_id LIMIT 1",
                            String.class, role);
                    if (!names.isEmpty() && names.get(0) != null) {
                        return names.get(0);
                    }
                } else {
                    List<String> names = jdbc.queryForList(
                            "SELECT user_name FROM aoa_user WHERE (user_name = ? OR real_name = ?) AND (is_lock IS NULL OR is_lock = 0) LIMIT 1",
                            String.class, value, value);
                    if (!names.isEmpty() && names.get(0) != null) {
                        return names.get(0);
                    }
                }
            } catch (Exception ignored) {
                // fall through
            }
        }
        return value.startsWith("role:") || value.startsWith("deptleader:") || value.startsWith("dept:") || value.startsWith("leader:") ? null : value;
    }

    private JSONObject buildWorkflow(List<Clause> clauses) {
        List<JSONObject> nodes = new ArrayList<>();
        List<JSONObject> edges = new ArrayList<>();
        int edgeSeq = 0;
        int approveSeq = 0;
        int jointSeq = 0;
        int autoSeq = 0;
        int condSeq = 0;

        JSONObject start = node("start_1", "start", "开始", 80, 260);
        nodes.add(start);
        int mainX = 80 + 250;
        String prev = "start_1";

        List<Clause> plain = new ArrayList<>();
        List<Clause> conds = new ArrayList<>();
        Clause defaultClause = null;
        List<Clause> ccs = new ArrayList<>();
        List<Clause> notifies = new ArrayList<>();
        for (Clause clause : clauses) {
            if (!clause.cc.isEmpty()) {
                ccs.add(clause);
            }
            if (!clause.notify.isEmpty()) {
                notifies.add(clause);
            }
            if (clause.defaultClause) {
                if (defaultClause == null) {
                    defaultClause = clause;
                }
                continue;
            }
            if (clause.hasCondition()) {
                conds.add(clause);
            } else if (!clause.approvers.isEmpty() || clause.autoApprove || clause.autoReject) {
                plain.add(clause);
            }
        }

        List<Clause> ordered = new ArrayList<>();
        List<Clause> additive = new ArrayList<>();
        for (Clause clause : conds) {
            if (clause.additive) {
                additive.add(clause);
            } else {
                ordered.add(clause);
            }
        }
        additive.sort(Comparator.comparingDouble(clause -> parseDouble(clause.value)));
        ordered.addAll(additive);

        List<String> tailIds = new ArrayList<>();
        List<JSONObject> tailNodes = new ArrayList<>();
        int ccSeq = 0;
        int msgSeq = 0;
        for (Clause clause : ccs) {
            String id = "cc_" + (++ccSeq);
            JSONObject n = node(id, "cc", "抄送", 0, 0);
            n.put("recipients", array(clause.cc));
            n.put("content", "抄送：{applicant} 的「{title}」");
            tailNodes.add(n);
            tailIds.add(id);
        }
        for (Clause clause : notifies) {
            String id = "msg_" + (++msgSeq);
            JSONObject n = node(id, "message", "消息通知", 0, 0);
            n.put("recipients", array(clause.notify));
            n.put("content", "您有一条流程消息：{title}");
            tailNodes.add(n);
            tailIds.add(id);
        }
        String tailId = tailIds.isEmpty() ? "end_1" : tailIds.get(0);

        // default branch (否则 / 其余)
        String defaultTargetId = tailId;
        List<JSONObject> defaultNodes = new ArrayList<>();
        if (defaultClause != null) {
            if (!defaultClause.approvers.isEmpty()) {
                String dprev = null;
                for (String token : defaultClause.approvers) {
                    String id = "approve_" + (++approveSeq);
                    JSONObject n = node(id, "approve", tokenLabel(token) + "审批", 0, 0);
                    n.put("approvers", array(Collections.singletonList(token)));
                    n.put("mode", "single");
                    defaultNodes.add(n);
                    if (dprev == null) {
                        defaultTargetId = id;
                    } else {
                        edges.add(edge("e" + (++edgeSeq), dprev, id));
                    }
                    dprev = id;
                }
                edges.add(edge("e" + (++edgeSeq), dprev, tailId));
            } else if (defaultClause.autoApprove || defaultClause.autoReject) {
                String id = "auto_" + (++autoSeq);
                JSONObject n = node(id, "auto", defaultClause.autoReject ? "自动驳回" : "自动通过", 0, 0);
                n.put("autoAction", defaultClause.autoReject ? "reject" : "approve");
                defaultNodes.add(n);
                defaultTargetId = id;
                edges.add(edge("e" + (++edgeSeq), id, tailId));
            }
        }

        // plain approval chain
        for (Clause clause : plain) {
            if (clause.approvers.isEmpty()) {
                String id = "auto_" + (++autoSeq);
                JSONObject n = node(id, "auto", clause.autoReject ? "自动驳回" : "自动通过", mainX, 260);
                n.put("autoAction", clause.autoReject ? "reject" : "approve");
                nodes.add(n);
                edges.add(edge("e" + (++edgeSeq), prev, id));
                prev = id;
                mainX += 250;
                continue;
            }
            boolean jointAllMode = clause.text.contains("会签") || clause.text.contains("共同") || clause.text.contains("同时");
            boolean jointAnyMode = clause.text.contains("或签") || clause.text.contains("任一") || clause.text.contains("其中一人");
            boolean jointSeqMode = clause.text.contains("依次") || clause.text.contains("顺序") || clause.text.contains("逐级");
            if (clause.approvers.size() > 1 && (jointAllMode || jointAnyMode || jointSeqMode)) {
                String id = "joint_" + (++jointSeq);
                JSONObject n = node(id, "joint", jointAllMode ? "会签" : (jointAnyMode ? "或签" : "依次审批"), mainX, 260);
                n.put("approvers", array(clause.approvers));
                n.put("mode", jointAllMode ? "all" : (jointAnyMode ? "any" : "seq"));
                nodes.add(n);
                edges.add(edge("e" + (++edgeSeq), prev, id));
                prev = id;
                mainX += 250;
            } else {
                for (String token : clause.approvers) {
                    String id = "approve_" + (++approveSeq);
                    JSONObject n = node(id, "approve", tokenLabel(token) + "审批", mainX, 260);
                    n.put("approvers", array(Collections.singletonList(token)));
                    n.put("mode", "single");
                    nodes.add(n);
                    edges.add(edge("e" + (++edgeSeq), prev, id));
                    prev = id;
                    mainX += 250;
                }
            }
        }

        // conditional chain
        int lastCondX = mainX - 250;
        for (int i = 0; i < ordered.size(); i++) {
            Clause clause = ordered.get(i);
            String condId = "cond_" + (++condSeq);
            int condX = mainX;
            lastCondX = condX;
            JSONObject condNode = node(condId, "condition", conditionName(clause), condX, 260);
            String branchTarget;
            if (clause.approvers.isEmpty()) {
                String autoId = "auto_" + (++autoSeq);
                JSONObject an = node(autoId, "auto", clause.autoReject ? "自动驳回" : "自动通过", condX + 130, 60);
                an.put("autoAction", clause.autoReject ? "reject" : "approve");
                nodes.add(an);
                edges.add(edge("e" + (++edgeSeq), autoId, tailId));
                branchTarget = autoId;
            } else {
                String bprev = null;
                String firstId = null;
                int k = 0;
                for (String token : clause.approvers) {
                    String id = "approve_" + (++approveSeq);
                    JSONObject n = node(id, "approve", tokenLabel(token) + "审批", condX + 130 + k * 230, 60);
                    n.put("approvers", array(Collections.singletonList(token)));
                    n.put("mode", "single");
                    nodes.add(n);
                    if (bprev == null) {
                        firstId = id;
                    } else {
                        edges.add(edge("e" + (++edgeSeq), bprev, id));
                    }
                    bprev = id;
                    k++;
                }
                boolean nextIsAdditive = i + 1 < ordered.size() && ordered.get(i + 1).additive;
                String after = nextIsAdditive ? "cond_" + (condSeq + 1) : tailId;
                edges.add(edge("e" + (++edgeSeq), bprev, after));
                branchTarget = firstId;
            }
            if (clause.isRange()) {
                condNode.put("expression", clause.field + " >= " + clause.value + " && " + clause.field + " <= " + clause.upper);
                condNode.put("expressionTarget", branchTarget);
            } else {
                JSONArray conditions = new JSONArray();
                JSONObject cond = new JSONObject(true);
                cond.put("field", clause.field);
                cond.put("operator", clause.operator);
                cond.put("value", clause.value);
                cond.put("target", branchTarget);
                conditions.add(cond);
                condNode.put("conditions", conditions);
            }
            String defaultTarget;
            if (clause.additive) {
                defaultTarget = tailId;
            } else if (i + 1 < ordered.size()) {
                defaultTarget = "cond_" + (condSeq + 1);
            } else if (defaultClause != null) {
                defaultTarget = defaultTargetId;
            } else {
                defaultTarget = tailId;
            }
            condNode.put("defaultTarget", defaultTarget);
            nodes.add(condNode);
            edges.add(edge("e" + (++edgeSeq), prev, condId));
            prev = condId;
            mainX += 250;
        }

        // position default branch nodes below the condition chain
        int defaultX = (ordered.isEmpty() ? mainX - 250 : lastCondX) + 130;
        for (int i = 0; i < defaultNodes.size(); i++) {
            JSONObject n = defaultNodes.get(i);
            n.put("x", (double) (defaultX + i * 230));
            n.put("y", 460.0);
            nodes.add(n);
        }

        // no approver at all: add a default direct-leader approval so the flow is actionable
        if (plain.isEmpty() && ordered.isEmpty() && defaultClause == null && tailIds.isEmpty()) {
            String id = "approve_" + (++approveSeq);
            JSONObject n = node(id, "approve", "直属上级审批", mainX, 260);
            n.put("approvers", array(Collections.singletonList("leader")));
            n.put("mode", "single");
            nodes.add(n);
            edges.add(edge("e" + (++edgeSeq), prev, id));
            prev = id;
            mainX += 250;
        }

        // tail nodes (cc / message) then end
        String tailPrev = prev;
        for (JSONObject n : tailNodes) {
            n.put("x", (double) mainX);
            n.put("y", 260.0);
            nodes.add(n);
            edges.add(edge("e" + (++edgeSeq), tailPrev, n.getString("id")));
            tailPrev = n.getString("id");
            mainX += 250;
        }
        JSONObject end = node("end_1", "end", "结束", mainX, 260);
        nodes.add(end);
        edges.add(edge("e" + (++edgeSeq), tailPrev, "end_1"));

        JSONObject wf = new JSONObject(true);
        wf.put("nodes", nodes);
        wf.put("edges", edges);
        return wf;
    }

    private JSONObject simpleWorkflow() {
        List<JSONObject> nodes = new ArrayList<>();
        List<JSONObject> edges = new ArrayList<>();
        nodes.add(node("start_1", "start", "开始", 80, 260));
        JSONObject approve = node("approve_1", "approve", "直属上级审批", 330, 260);
        approve.put("approvers", array(Collections.singletonList("leader")));
        approve.put("mode", "single");
        nodes.add(approve);
        nodes.add(node("end_1", "end", "结束", 580, 260));
        edges.add(edge("e1", "start_1", "approve_1"));
        edges.add(edge("e2", "approve_1", "end_1"));
        JSONObject wf = new JSONObject(true);
        wf.put("nodes", nodes);
        wf.put("edges", edges);
        return wf;
    }

    private JSONArray array(List<String> values) {
        JSONArray array = new JSONArray();
        if (values != null) {
            array.addAll(values);
        }
        return array;
    }

    private JSONObject node(String id, String type, String name, double x, double y) {
        JSONObject node = new JSONObject(true);
        node.put("id", id);
        node.put("type", type);
        node.put("name", name);
        node.put("x", x);
        node.put("y", y);
        return node;
    }

    private JSONObject edge(String id, String source, String target) {
        JSONObject edge = new JSONObject(true);
        edge.put("id", id);
        edge.put("source", source);
        edge.put("target", target);
        return edge;
    }

    private String tokenLabel(String token) {
        if (token == null) {
            return "审批";
        }
        if ("leader".equals(token)) {
            return "直属上级";
        }
        if (token.startsWith("leader:")) {
            return "上级领导";
        }
        if (token.startsWith("role:")) {
            return token.substring(5);
        }
        if (token.startsWith("deptleader:")) {
            String dept = token.substring(11);
            return DEPT_LABELS.getOrDefault(dept, dept + "负责人");
        }
        if (token.startsWith("dept:")) {
            return token.substring(5) + "负责人";
        }
        if ("applicant".equals(token)) {
            return "申请人";
        }
        return token;
    }

    private String conditionName(Clause clause) {
        if ("amount".equals(clause.field)) {
            return "金额判断";
        }
        if ("days".equals(clause.field)) {
            return "天数判断";
        }
        if ("hours".equals(clause.field)) {
            return "时长判断";
        }
        if ("title".equals(clause.field)) {
            return "标题判断";
        }
        return "条件判断";
    }

    private String operatorFor(String keyword) {
        if (keyword == null) {
            return ">=";
        }
        switch (keyword) {
            case "超过":
            case "大于":
            case "高于":
            case "多于":
            case "超出":
                return ">";
            case "低于":
            case "小于":
            case "少于":
            case "不足":
                return "<";
            case "等于":
                return "=";
            case "以下":
            case "以内":
            case "不超过":
            case "不高于":
            case "小于等于":
            case "最多":
            case "及以下":
            case "封顶":
                return "<=";
            default:
                return ">=";
        }
    }

    private String fieldForUnit(String unit, String defaultField) {
        if (unit == null || unit.isEmpty()) {
            return defaultField;
        }
        if ("元".equals(unit) || "块".equals(unit) || "万".equals(unit) || "万元".equals(unit)) {
            return "amount";
        }
        if ("天".equals(unit) || "日".equals(unit)) {
            return "days";
        }
        if ("小时".equals(unit)) {
            return "hours";
        }
        return defaultField;
    }

    private double parseAmount(String number, String unit) {
        double value = parseDouble(number);
        if ("万".equals(unit) || "万元".equals(unit)) {
            value = value * 10000;
        }
        return value;
    }

    private double parseDouble(String value) {
        try {
            return Double.parseDouble(value == null ? "0" : value.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private String fmtNumber(double value) {
        if (value == Math.floor(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }

    private String defaultConditionField(String typeKey) {
        if ("leave".equals(typeKey) || "travel".equals(typeKey)) {
            return "days";
        }
        if ("overtime".equals(typeKey)) {
            return "hours";
        }
        return "amount";
    }

    private String detectType(String input) {
        if (input.contains("请假") || input.contains("休假") || input.contains("年假") || input.contains("病假")
                || input.contains("事假") || input.contains("调休") || input.contains("婚假") || input.contains("产假")
                || input.contains("丧假") || input.contains("陪产假")) {
            return "leave";
        }
        if (input.contains("报销") || input.contains("费用") || input.contains("发票") || input.contains("差旅费")) {
            return "expense";
        }
        if (input.contains("出差")) {
            return "travel";
        }
        if (input.contains("加班")) {
            return "overtime";
        }
        if (input.contains("采购") || input.contains("申购") || input.contains("请购")) {
            return "purchase";
        }
        if (input.contains("用车") || input.contains("派车") || input.contains("车辆")) {
            return "car";
        }
        if (input.contains("合同")) {
            return "contract";
        }
        if (input.contains("转正")) {
            return "regular";
        }
        if (input.contains("离职") || input.contains("辞职")) {
            return "resign";
        }
        return "generic";
    }

    private String typeName(String typeKey, String input) {
        switch (typeKey) {
            case "leave":
                return "请假申请";
            case "expense":
                return "费用报销";
            case "travel":
                return "出差申请";
            case "overtime":
                return "加班申请";
            case "purchase":
                return "采购申请";
            case "car":
                return "用车申请";
            case "contract":
                return "合同审批";
            case "regular":
                return "转正申请";
            case "resign":
                return "离职申请";
            default:
                String name = input.replaceAll("^(?:帮我|请|新建|创建|新增|设计|配置|一个|一套)+", "").trim();
                int cut = name.length();
                for (String keyword : new String[] { "需要", "由", "审批", "流程", "：", ":" }) {
                    int index = name.indexOf(keyword);
                    if (index > 0 && index < cut) {
                        cut = index;
                    }
                }
                name = name.substring(0, cut).trim();
                if (name.isEmpty()) {
                    name = "自定义审批流程";
                }
                return name.length() > 20 ? name.substring(0, 20) : name;
        }
    }

    private String typeCategory(String typeKey) {
        switch (typeKey) {
            case "leave":
            case "travel":
            case "overtime":
            case "regular":
            case "resign":
                return "人事流程";
            case "expense":
                return "财务流程";
            case "purchase":
            case "car":
                return "行政流程";
            case "contract":
                return "法务流程";
            default:
                return "自定义流程";
        }
    }

    private List<Map<String, Object>> defaultFields(String typeKey) {
        List<Map<String, Object>> fields = new ArrayList<>();
        switch (typeKey) {
            case "leave":
                fields.add(field("leave_type", "请假类型", "select", true, "年假,病假,事假,调休,婚假,产假"));
                fields.add(field("start_date", "开始日期", "date", true, null));
                fields.add(field("end_date", "结束日期", "date", true, null));
                fields.add(field("days", "请假天数", "number", true, null));
                fields.add(field("reason", "请假事由", "textarea", true, null));
                break;
            case "expense":
                fields.add(field("expense_type", "报销类型", "select", true, "差旅费,办公费,招待费,交通费,其他"));
                fields.add(field("amount", "报销金额（元）", "number", true, null));
                fields.add(field("reason", "费用说明", "textarea", true, null));
                fields.add(field("invoice_count", "发票张数", "number", false, null));
                break;
            case "travel":
                fields.add(field("destination", "出差地点", "text", true, null));
                fields.add(field("start_date", "开始日期", "date", true, null));
                fields.add(field("end_date", "结束日期", "date", true, null));
                fields.add(field("days", "出差天数", "number", true, null));
                fields.add(field("reason", "出差事由", "textarea", true, null));
                break;
            case "overtime":
                fields.add(field("date", "加班日期", "date", true, null));
                fields.add(field("hours", "加班时长（小时）", "number", true, null));
                fields.add(field("reason", "加班事由", "textarea", true, null));
                break;
            case "purchase":
                fields.add(field("item", "采购物品", "text", true, null));
                fields.add(field("amount", "采购金额（元）", "number", true, null));
                fields.add(field("quantity", "采购数量", "number", false, null));
                fields.add(field("reason", "采购说明", "textarea", true, null));
                break;
            case "car":
                fields.add(field("reason", "用车事由", "textarea", true, null));
                fields.add(field("use_time", "用车时间", "date", true, null));
                fields.add(field("destination", "目的地", "text", true, null));
                fields.add(field("mileage", "预计里程（公里）", "number", false, null));
                break;
            case "contract":
                fields.add(field("contract_name", "合同名称", "text", true, null));
                fields.add(field("counterparty", "合同对方", "text", true, null));
                fields.add(field("amount", "合同金额（元）", "number", false, null));
                fields.add(field("reason", "合同说明", "textarea", true, null));
                break;
            case "regular":
                fields.add(field("entry_date", "入职日期", "date", true, null));
                fields.add(field("summary", "试用期总结", "textarea", true, null));
                break;
            case "resign":
                fields.add(field("leave_date", "离职日期", "date", true, null));
                fields.add(field("reason", "离职原因", "textarea", true, null));
                break;
            default:
                fields.add(field("reason", "申请事由", "textarea", true, null));
                fields.add(field("amount", "金额（元）", "number", false, null));
                fields.add(field("days", "天数", "number", false, null));
                break;
        }
        return fields;
    }

    private Map<String, Object> field(String key, String label, String type, boolean required, String options) {
        Map<String, Object> field = new LinkedHashMap<>();
        field.put("key", key);
        field.put("label", label);
        field.put("type", type);
        field.put("required", required);
        if (options != null) {
            field.put("options", options);
        }
        return field;
    }

    private Map<String, Object> message(String role, String content) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", role);
        message.put("content", content);
        return message;
    }

    private JSONObject parseJsonObject(String content) {
        if (content == null) {
            return null;
        }
        String raw = content.trim();
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            return JSON.parseObject(raw.substring(start, end + 1));
        } catch (Exception e) {
            return null;
        }
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private Object firstNonNull(Object... values) {
        for (Object value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private String abbreviate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    private static class ApproverMatch {
        final int index;
        final int length;
        final String token;

        ApproverMatch(int index, int length, String token) {
            this.index = index;
            this.length = length;
            this.token = token;
        }
    }
}
