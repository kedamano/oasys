package cn.gson.oasys.ai.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.model.dao.processdao.ProcessListDao;
import cn.gson.oasys.model.dao.processdao.ReviewedDao;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.process.ProcessList;
import cn.gson.oasys.model.entity.process.Reviewed;
import cn.gson.oasys.model.entity.user.User;

/**
 * Visual workflow engine: validates workflow graphs designed on the canvas and
 * executes them at runtime (approval, joint review, condition branch, message,
 * cc, parallel fork/join, subprocess, timeout escalation, start and end nodes),
 * integrating with the existing approval todo table.
 */
@Service
public class WorkflowService {

    private static final Logger logger = LoggerFactory.getLogger(WorkflowService.class);
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final Set<String> NODE_TYPES = new HashSet<>(Arrays.asList(
            "start", "approve", "joint", "condition", "message", "cc", "parallel", "join", "subprocess", "signal", "auto", "timer", "end"));
    private static final Set<String> OPERATORS = new HashSet<>(Arrays.asList("<=", "<", ">=", ">", "=", "!=", "contains"));
    private static final Set<String> TIMEOUT_ACTIONS = new HashSet<>(Arrays.asList("notify", "escalate", "approve", "reject"));
    private static final Set<String> FIELD_PERMISSIONS = new HashSet<>(Arrays.asList("editable", "readonly", "hidden", "required"));
    private static final int MAX_SUBPROCESS_DEPTH = 5;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserDao userDao;

    @Autowired
    private ProcessListDao processListDao;

    @Autowired
    private ReviewedDao reviewedDao;

    @Autowired
    private EvidenceService evidenceService;

    // ------------------------------------------------------------------
    // Definition validation / normalization
    // ------------------------------------------------------------------

    public Map<String, Object> normalize(Object raw) {
        return normalize(raw, null);
    }

    public Map<String, Object> normalize(Object raw, Long selfTemplateId) {
        Map<String, Object> result = new LinkedHashMap<>();
        JSONObject wf;
        try {
            if (raw == null) {
                result.put("success", false);
                result.put("message", "请先设计流程图");
                return result;
            }
            if (raw instanceof String) {
                String text = String.valueOf(raw).trim();
                if (text.isEmpty()) {
                    result.put("success", false);
                    result.put("message", "请先设计流程图");
                    return result;
                }
                wf = JSON.parseObject(text);
            } else {
                wf = JSON.parseObject(JSON.toJSONString(raw));
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "流程图 JSON 格式错误");
            return result;
        }
        if (wf == null) {
            result.put("success", false);
            result.put("message", "请先设计流程图");
            return result;
        }

        JSONArray rawNodes = wf.getJSONArray("nodes");
        JSONArray rawEdges = wf.getJSONArray("edges");
        if (rawNodes == null || rawNodes.isEmpty()) {
            result.put("success", false);
            result.put("message", "流程图至少需要一个开始节点和一个结束节点");
            return result;
        }

        JSONArray nodes = new JSONArray();
        Map<String, JSONObject> nodeMap = new LinkedHashMap<>();
        for (int i = 0; i < rawNodes.size(); i++) {
            JSONObject rawNode = rawNodes.getJSONObject(i);
            if (rawNode == null) {
                continue;
            }
            String id = trim(rawNode.getString("id"));
            String type = trim(rawNode.getString("type"));
            if (id.isEmpty()) {
                result.put("success", false);
                result.put("message", "存在缺少 ID 的节点");
                return result;
            }
            if (!NODE_TYPES.contains(type)) {
                result.put("success", false);
                result.put("message", "不支持的节点类型：" + type);
                return result;
            }
            if (nodeMap.containsKey(id)) {
                result.put("success", false);
                result.put("message", "节点 ID 重复：" + id);
                return result;
            }
            JSONObject node = new JSONObject(true);
            node.put("id", id);
            node.put("type", type);
            String name = trim(rawNode.getString("name"));
            node.put("name", name.isEmpty() ? defaultNodeName(type) : name);
            node.put("x", rawNode.getDoubleValue("x"));
            node.put("y", rawNode.getDoubleValue("y"));
            if ("approve".equals(type) || "joint".equals(type)) {
                JSONArray approvers = normalizeStringArray(rawNode.get("approvers"));
                node.put("approvers", approvers);
                String mode = trim(rawNode.getString("mode"));
                if ("approve".equals(type)) {
                    node.put("mode", "any".equals(mode) ? "any" : "single");
                } else {
                    node.put("mode", "any".equals(mode) ? "any" : ("seq".equals(mode) ? "seq" : "all"));
                }
                JSONArray slaLevels = new JSONArray();
                JSONArray rawLevels = rawNode.getJSONArray("slaLevels");
                if (rawLevels != null) {
                    for (int j = 0; j < rawLevels.size(); j++) {
                        JSONObject rl = rawLevels.getJSONObject(j);
                        if (rl == null) {
                            continue;
                        }
                        double afterHours = rl.getDoubleValue("afterHours");
                        if (afterHours <= 0) {
                            continue;
                        }
                        String action = trim(rl.getString("action"));
                        if (!TIMEOUT_ACTIONS.contains(action)) {
                            action = "notify";
                        }
                        JSONObject level = new JSONObject(true);
                        level.put("afterHours", afterHours);
                        level.put("action", action);
                        level.put("user", trim(rl.getString("user")));
                        slaLevels.add(level);
                    }
                }
                if (slaLevels.isEmpty()) {
                    double timeoutHours = rawNode.getDoubleValue("timeoutHours");
                    if (timeoutHours > 0) {
                        JSONObject level = new JSONObject(true);
                        level.put("afterHours", timeoutHours);
                        String action = trim(rawNode.getString("timeoutAction"));
                        level.put("action", TIMEOUT_ACTIONS.contains(action) ? action : "notify");
                        level.put("user", trim(rawNode.getString("timeoutUser")));
                        slaLevels.add(level);
                    }
                }
                if (!slaLevels.isEmpty()) {
                    node.put("slaLevels", slaLevels);
                    JSONObject first = slaLevels.getJSONObject(0);
                    node.put("timeoutHours", first.getDoubleValue("afterHours"));
                    node.put("timeoutAction", first.getString("action"));
                    node.put("timeoutUser", first.getString("user"));
                }
                String boundarySignal = trim(rawNode.getString("boundarySignal"));
                if (!boundarySignal.isEmpty()) {
                    node.put("boundarySignal", boundarySignal);
                    node.put("boundaryTarget", trim(rawNode.getString("boundaryTarget")));
                }
            } else if ("condition".equals(type)) {
                JSONArray conditions = new JSONArray();
                JSONArray rawConditions = rawNode.getJSONArray("conditions");
                if (rawConditions != null) {
                    for (int j = 0; j < rawConditions.size(); j++) {
                        JSONObject rc = rawConditions.getJSONObject(j);
                        if (rc == null) {
                            continue;
                        }
                        String field = trim(rc.getString("field"));
                        String operator = trim(rc.getString("operator"));
                        String value = trim(rc.getString("value"));
                        String target = trim(rc.getString("target"));
                        if (field.isEmpty() || value.isEmpty() || target.isEmpty()) {
                            continue;
                        }
                        if (!OPERATORS.contains(operator)) {
                            result.put("success", false);
                            result.put("message", "条件分支运算符不支持：" + operator);
                            return result;
                        }
                        JSONObject cond = new JSONObject(true);
                        cond.put("field", field);
                        cond.put("operator", operator);
                        cond.put("value", value);
                        cond.put("target", target);
                        conditions.add(cond);
                    }
                }
                node.put("conditions", conditions);
                node.put("defaultTarget", trim(rawNode.getString("defaultTarget")));
                String expression = trim(rawNode.getString("expression"));
                if (!expression.isEmpty()) {
                    try {
                        evaluateExpression(expression, new HashMap<>());
                    } catch (Exception e) {
                        result.put("success", false);
                        result.put("message", "条件分支「" + node.getString("name") + "」表达式语法错误：" + e.getMessage());
                        return result;
                    }
                    node.put("expression", expression);
                    node.put("expressionTarget", trim(rawNode.getString("expressionTarget")));
                }
            } else if ("message".equals(type) || "cc".equals(type)) {
                node.put("recipients", normalizeStringArray(rawNode.get("recipients")));
                node.put("content", trim(rawNode.getString("content")));
            } else if ("subprocess".equals(type)) {
                Long templateId = rawNode.getLong("templateId");
                if (templateId == null) {
                    result.put("success", false);
                    result.put("message", "子流程节点「" + node.getString("name") + "」需要选择子流程模板");
                    return result;
                }
                if (selfTemplateId != null && selfTemplateId.equals(templateId)) {
                    result.put("success", false);
                    result.put("message", "子流程节点「" + node.getString("name") + "」不能引用当前模板自身");
                    return result;
                }
                List<Map<String, Object>> tplRows = jdbc.queryForList(
                        "SELECT id, name, workflow_json FROM ai_process_template WHERE id = ?", templateId);
                if (tplRows.isEmpty()) {
                    result.put("success", false);
                    result.put("message", "子流程节点「" + node.getString("name") + "」引用的模板不存在");
                    return result;
                }
                Map<String, Object> tplRow = tplRows.get(0);
                boolean hasWorkflow = tplRow.get("workflow_json") != null && !String.valueOf(tplRow.get("workflow_json")).trim().isEmpty();
                if (!hasWorkflow) {
                    Integer published = jdbc.queryForObject(
                            "SELECT COUNT(*) FROM ai_process_template_version WHERE template_id = ? AND status = 'published'",
                            Integer.class, templateId);
                    hasWorkflow = published != null && published > 0;
                }
                if (!hasWorkflow) {
                    result.put("success", false);
                    result.put("message", "子流程模板「" + tplRow.get("name") + "」还没有配置流程图");
                    return result;
                }
                node.put("templateId", templateId);
                node.put("templateName", tplRow.get("name") == null ? "" : String.valueOf(tplRow.get("name")));
            } else if ("signal".equals(type)) {
                String signalName = trim(rawNode.getString("signalName"));
                if (signalName.isEmpty()) {
                    result.put("success", false);
                    result.put("message", "信号捕获节点「" + node.getString("name") + "」需要填写信号名称");
                    return result;
                }
                node.put("signalName", signalName);
            } else if ("auto".equals(type)) {
                String autoAction = trim(rawNode.getString("autoAction"));
                node.put("autoAction", "reject".equals(autoAction) ? "reject" : "approve");
                String expression = trim(rawNode.getString("expression"));
                if (!expression.isEmpty()) {
                    try {
                        evaluateExpression(expression, new HashMap<>());
                    } catch (Exception e) {
                        result.put("success", false);
                        result.put("message", "自动审批节点「" + node.getString("name") + "」表达式语法错误：" + e.getMessage());
                        return result;
                    }
                    node.put("expression", expression);
                }
            } else if ("timer".equals(type)) {
                double delayHours = rawNode.getDoubleValue("delayHours");
                if (delayHours <= 0) {
                    delayHours = 1;
                }
                node.put("delayHours", delayHours);
            }
            nodes.add(node);
            nodeMap.put(id, node);
        }

        JSONArray edges = new JSONArray();
        Set<String> edgeKeys = new HashSet<>();
        if (rawEdges != null) {
            for (int i = 0; i < rawEdges.size(); i++) {
                JSONObject rawEdge = rawEdges.getJSONObject(i);
                if (rawEdge == null) {
                    continue;
                }
                String source = trim(rawEdge.getString("source"));
                String target = trim(rawEdge.getString("target"));
                if (source.isEmpty() || target.isEmpty() || source.equals(target)) {
                    continue;
                }
                if (!nodeMap.containsKey(source) || !nodeMap.containsKey(target)) {
                    continue;
                }
                String key = source + "->" + target;
                if (!edgeKeys.add(key)) {
                    continue;
                }
                JSONObject edge = new JSONObject(true);
                edge.put("id", trim(rawEdge.getString("id")).isEmpty() ? "e_" + (edges.size() + 1) : trim(rawEdge.getString("id")));
                edge.put("source", source);
                edge.put("target", target);
                edges.add(edge);
            }
        }

        int startCount = 0;
        int endCount = 0;
        String startId = null;
        for (JSONObject node : nodeMap.values()) {
            String type = node.getString("type");
            if ("start".equals(type)) {
                startCount++;
                startId = node.getString("id");
            } else if ("end".equals(type)) {
                endCount++;
            }
        }
        if (startCount != 1) {
            result.put("success", false);
            result.put("message", "流程图必须且只能有一个开始节点（当前 " + startCount + " 个）");
            return result;
        }
        if (endCount < 1) {
            result.put("success", false);
            result.put("message", "流程图至少需要一个结束节点");
            return result;
        }

        Map<String, List<String>> adjacency = new LinkedHashMap<>();
        Map<String, Integer> incomingEdges = new LinkedHashMap<>();
        for (JSONObject node : nodeMap.values()) {
            adjacency.put(node.getString("id"), new ArrayList<>());
            incomingEdges.put(node.getString("id"), 0);
        }
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            adjacency.get(edge.getString("source")).add(edge.getString("target"));
            incomingEdges.put(edge.getString("target"), incomingEdges.get(edge.getString("target")) + 1);
        }
        for (JSONObject node : nodeMap.values()) {
            String id = node.getString("id");
            String type = node.getString("type");
            if ("approve".equals(type) || "joint".equals(type)) {
                JSONArray approvers = node.getJSONArray("approvers");
                if (approvers == null || approvers.isEmpty()) {
                    result.put("success", false);
                    result.put("message", "节点「" + node.getString("name") + "」至少需要配置一位审批人");
                    return result;
                }
                String boundarySignal = node.getString("boundarySignal");
                if (boundarySignal != null && !boundarySignal.isEmpty()) {
                    String boundaryTarget = node.getString("boundaryTarget");
                    if (boundaryTarget == null || boundaryTarget.isEmpty() || !nodeMap.containsKey(boundaryTarget)) {
                        result.put("success", false);
                        result.put("message", "节点「" + node.getString("name") + "」的边界信号目标节点不存在");
                        return result;
                    }
                    adjacency.get(id).add(boundaryTarget);
                }
            }
            if ("condition".equals(type)) {
                JSONArray conditions = node.getJSONArray("conditions");
                String defaultTarget = node.getString("defaultTarget");
                String expression = node.getString("expression");
                boolean hasExpression = expression != null && !expression.isEmpty();
                if ((conditions == null || conditions.isEmpty()) && (defaultTarget == null || defaultTarget.isEmpty()) && !hasExpression) {
                    result.put("success", false);
                    result.put("message", "条件分支「" + node.getString("name") + "」至少需要配置一个条件、表达式或默认分支");
                    return result;
                }
                if (hasExpression) {
                    String expressionTarget = node.getString("expressionTarget");
                    if (expressionTarget == null || expressionTarget.isEmpty() || !nodeMap.containsKey(expressionTarget)) {
                        result.put("success", false);
                        result.put("message", "条件分支「" + node.getString("name") + "」的表达式目标节点不存在");
                        return result;
                    }
                    adjacency.get(id).add(expressionTarget);
                }
                if (conditions != null) {
                    for (int j = 0; j < conditions.size(); j++) {
                        String target = conditions.getJSONObject(j).getString("target");
                        if (!nodeMap.containsKey(target)) {
                            result.put("success", false);
                            result.put("message", "条件分支「" + node.getString("name") + "」的目标节点不存在");
                            return result;
                        }
                        adjacency.get(id).add(target);
                    }
                }
                if (defaultTarget != null && !defaultTarget.isEmpty()) {
                    if (!nodeMap.containsKey(defaultTarget)) {
                        result.put("success", false);
                        result.put("message", "条件分支「" + node.getString("name") + "」的默认目标节点不存在");
                        return result;
                    }
                    adjacency.get(id).add(defaultTarget);
                }
            } else if ("parallel".equals(type)) {
                if (adjacency.get(id).size() < 2) {
                    result.put("success", false);
                    result.put("message", "并行网关「" + node.getString("name") + "」至少需要连接两条分支");
                    return result;
                }
            } else if ("join".equals(type)) {
                int incoming = incomingEdges.get(id) == null ? 0 : incomingEdges.get(id);
                for (JSONObject other : nodeMap.values()) {
                    if ("condition".equals(other.getString("type"))) {
                        JSONArray conds = other.getJSONArray("conditions");
                        if (conds != null) {
                            for (int j = 0; j < conds.size(); j++) {
                                if (id.equals(conds.getJSONObject(j).getString("target"))) {
                                    incoming++;
                                    break;
                                }
                            }
                        }
                        if (id.equals(other.getString("defaultTarget"))) {
                            incoming++;
                        }
                        if (id.equals(other.getString("expressionTarget"))) {
                            incoming++;
                        }
                    }
                }
                if (incoming < 2) {
                    result.put("success", false);
                    result.put("message", "汇聚网关「" + node.getString("name") + "」至少需要两条分支汇入");
                    return result;
                }
                if (adjacency.get(id).isEmpty()) {
                    result.put("success", false);
                    result.put("message", "节点「" + node.getString("name") + "」还没有连线到下一个节点");
                    return result;
                }
            } else if (!"end".equals(type)) {
                if (adjacency.get(id).isEmpty()) {
                    result.put("success", false);
                    result.put("message", "节点「" + node.getString("name") + "」还没有连线到下一个节点");
                    return result;
                }
            }
        }

        // reachability from start
        Set<String> reachable = new LinkedHashSet<>();
        List<String> queue = new ArrayList<>();
        queue.add(startId);
        reachable.add(startId);
        for (int i = 0; i < queue.size(); i++) {
            String current = queue.get(i);
            for (String next : adjacency.getOrDefault(current, new ArrayList<>())) {
                if (reachable.add(next)) {
                    queue.add(next);
                }
            }
        }
        for (JSONObject node : nodeMap.values()) {
            if (!reachable.contains(node.getString("id"))) {
                result.put("success", false);
                result.put("message", "节点「" + node.getString("name") + "」未与开始节点连通");
                return result;
            }
        }

        // cycle detection
        if (hasCycle(startId, adjacency, new HashSet<>(), new HashSet<>())) {
            result.put("success", false);
            result.put("message", "流程图中存在循环连线，请检查分支与连线");
            return result;
        }

        JSONArray approvers = new JSONArray();
        for (JSONObject node : nodeMap.values()) {
            if ("approve".equals(node.getString("type")) || "joint".equals(node.getString("type"))) {
                JSONArray list = node.getJSONArray("approvers");
                if (list != null) {
                    for (int i = 0; i < list.size(); i++) {
                        String name = list.getString(i);
                        if (!approvers.contains(name)) {
                            approvers.add(name);
                        }
                    }
                }
            }
        }

        JSONObject normalized = new JSONObject(true);
        normalized.put("nodes", nodes);
        normalized.put("edges", edges);
        result.put("success", true);
        result.put("workflowJson", normalized.toJSONString());
        result.put("approvers", approvers);
        result.put("nodeCount", nodes.size());
        result.put("edgeCount", edges.size());
        return result;
    }

    private boolean hasCycle(String node, Map<String, List<String>> adjacency, Set<String> visiting, Set<String> visited) {
        if (visiting.contains(node)) {
            return true;
        }
        if (visited.contains(node)) {
            return false;
        }
        visiting.add(node);
        for (String next : adjacency.getOrDefault(node, new ArrayList<>())) {
            if (hasCycle(next, adjacency, visiting, visited)) {
                return true;
            }
        }
        visiting.remove(node);
        visited.add(node);
        return false;
    }

    // ------------------------------------------------------------------
    // Runtime
    // ------------------------------------------------------------------

    public Map<String, Object> start(ProcessList process, Long templateId, String workflowJson, Map<String, Object> values) {
        return start(process, templateId, null, workflowJson, values);
    }

    public Map<String, Object> start(ProcessList process, Long templateId, Integer templateVersion, String workflowJson, Map<String, Object> values) {
        if (workflowJson == null || workflowJson.trim().isEmpty()) {
            return null;
        }
        JSONObject wf;
        try {
            wf = JSON.parseObject(workflowJson);
        } catch (Exception e) {
            logger.warn("Invalid workflow json for template {}: {}", templateId, e.getMessage());
            return null;
        }
        if (wf == null || wf.getJSONArray("nodes") == null) {
            return null;
        }
        Long processId = process.getProcessId();
        Long applicantId = process.getUserId() == null ? null : process.getUserId().getUserId();
        jdbc.update("INSERT INTO ai_workflow_instance (process_id, template_id, template_version, workflow_json, status, current_node_ids, created_at) "
                + "VALUES (?, ?, ?, ?, 'running', NULL, NOW())", processId, templateId, templateVersion, workflowJson);
        Long instanceId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        log(instanceId, processId, null, null, "start", "流程开始：" + process.getProcessName(), applicantId);
        Map<String, Object> ctx = buildContext(process, values);
        JSONObject startNode = findNodeByType(wf, "start");
        AdvanceResult ar;
        if (startNode == null) {
            ar = completeInstance(instanceId, process, true, applicantId, "流程缺少开始节点，自动结束");
        } else {
            ar = runFrom(instanceId, process, wf, startNode.getString("id"), null, ctx, applicantId);
        }
        if (ar.finished) {
            process.setStatusId(ar.approved ? 25L : 26L);
            processListDao.save(process);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("instanceId", instanceId);
        result.put("finished", ar.finished);
        result.put("approved", ar.approved);
        result.put("nextNode", ar.nextNodeName);
        return result;
    }

    public Map<String, Object> handleDecision(ProcessList process, User me, Reviewed reviewed, String decision, String advice, Long operatorId) {
        Long processId = process.getProcessId();
        Long assigneeId = reviewed.getUserId() == null ? null : reviewed.getUserId().getUserId();
        List<Map<String, Object>> tasks = jdbc.queryForList(
                "SELECT t.id, t.instance_id, t.node_id, t.node_name, t.node_type, i.workflow_json FROM ai_workflow_task t "
                        + "JOIN ai_workflow_instance i ON i.id = t.instance_id "
                        + "WHERE t.process_id = ? AND t.assignee_id = ? AND t.status = 'pending' AND i.status = 'running' ORDER BY t.id LIMIT 1",
                processId, assigneeId);
        if (tasks.isEmpty()) {
            return null;
        }
        Map<String, Object> task = tasks.get(0);
        Long instanceId = toLong(task.get("instance_id"));
        JSONObject wf = JSON.parseObject(String.valueOf(task.get("workflow_json")));
        String nodeId = String.valueOf(task.get("node_id"));
        JSONObject node = findNode(wf, nodeId);
        if (node == null) {
            return null;
        }
        String nodeType = node.getString("type");
        String nodeName = node.getString("name");
        boolean approve = "批准".equals(decision);
        Date now = new Date();
        jdbc.update("UPDATE ai_workflow_task SET status = ?, advice = ?, acted_at = NOW() WHERE id = ?",
                approve ? "approved" : "rejected", advice, task.get("id"));
        reviewed.setStatusId(approve ? 25L : 26L);
        reviewed.setAdvice(advice);
        reviewed.setReviewedTime(now);
        reviewedDao.save(reviewed);
        log(instanceId, processId, nodeId, nodeName, approve ? "approve" : "reject", me.getRealName() + "：" + advice, operatorId);
        try {
            User applicant = process.getUserId();
            String payload = "process|" + processId + "|" + process.getTypeNmae() + "|" + process.getProcessName() + "|"
                    + (applicant == null ? "" : applicant.getRealName()) + "|" + decision + "|" + advice + "|"
                    + me.getRealName() + "|" + now.getTime();
            evidenceService.record("process", processId, process.getProcessName(), payload, operatorId);
        } catch (Exception ignored) {
            // evidence chain must never block approval
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("processId", processId);
        result.put("type", process.getTypeNmae());
        result.put("title", process.getProcessName());
        result.put("applicant", process.getUserId() == null ? "" : process.getUserId().getRealName());
        result.put("decision", decision);
        result.put("advice", advice);
        result.put("workflow", true);
        if (!approve) {
            jdbc.update("UPDATE ai_workflow_task SET status = 'skipped' WHERE instance_id = ? AND status = 'pending'", instanceId);
            skipDescendantTasks(instanceId);
            jdbc.update("UPDATE aoa_reviewed SET status_id = 32, advice = ?, reviewed_time = NOW() WHERE pro_id = ? AND status_id = 23",
                    "流程已由 " + me.getRealName() + " 驳回", processId);
            process.setStatusId(26L);
            processListDao.save(process);
            jdbc.update("UPDATE ai_workflow_instance SET status = 'rejected', current_node_ids = NULL, finished_at = NOW() WHERE id = ?", instanceId);
            log(instanceId, processId, nodeId, nodeName, "end", "流程被驳回", operatorId);
            Map<String, Object> inst = instanceRow(instanceId);
            if (inst != null && inst.get("parent_instance_id") != null) {
                rejectParentChain(toLong(inst.get("parent_instance_id")), process, operatorId, "子流程被驳回");
            }
            notify(operatorId, process.getUserId() == null ? null : process.getUserId().getUserId(),
                    "【审批驳回】" + process.getProcessName(),
                    me.getRealName() + " 在「" + nodeName + "」驳回了您的申请：" + advice);
            result.put("finished", true);
            result.put("approved", false);
            result.put("summary", "已驳回流程 #" + processId + "（" + process.getTypeNmae() + "「" + process.getProcessName()
                    + "」，节点：" + nodeName + "），意见：" + advice);
            return result;
        }

        String mode = node.getString("mode");
        if ("joint".equals(nodeType) && "seq".equals(mode)) {
            Map<String, Object> seqValues = loadFormValues(processId);
            Map<String, Object> seqCtx = buildContext(process, seqValues);
            List<User> allApprovers = resolveNodeApprovers(node, process, seqCtx);
            Set<Long> acted = new HashSet<>();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT assignee_id FROM ai_workflow_task WHERE instance_id = ? AND node_id = ? AND status IN ('approved','rejected')",
                    instanceId, nodeId)) {
                Long uid = toLong(row.get("assignee_id"));
                if (uid != null) {
                    acted.add(uid);
                }
            }
            User nextApprover = null;
            for (User candidate : allApprovers) {
                if (!acted.contains(candidate.getUserId())) {
                    nextApprover = candidate;
                    break;
                }
            }
            if (nextApprover != null) {
                createTaskForApprover(instanceId, process, node, nextApprover, operatorId);
                process.setStatusId(24L);
                processListDao.save(process);
                result.put("finished", false);
                result.put("approved", false);
                result.put("nextNode", nodeName);
                result.put("summary", "已提交依次审批意见（节点「" + nodeName + "」），等待下一位审批人「" + nextApprover.getRealName() + "」处理");
                return result;
            }
        }
        if ("joint".equals(nodeType) && "all".equals(mode)) {
            Integer pending = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ai_workflow_task WHERE instance_id = ? AND node_id = ? AND status = 'pending'",
                    Integer.class, instanceId, nodeId);
            if (pending != null && pending > 0) {
                process.setStatusId(24L);
                processListDao.save(process);
                result.put("finished", false);
                result.put("approved", false);
                result.put("summary", "已提交会审意见（节点「" + nodeName + "」），等待其余 " + pending + " 位会审人处理");
                return result;
            }
        } else {
            List<Long> otherReviewed = jdbc.queryForList(
                    "SELECT reviewed_id FROM ai_workflow_task WHERE instance_id = ? AND node_id = ? AND status = 'pending' AND reviewed_id IS NOT NULL",
                    Long.class, instanceId, nodeId);
            jdbc.update("UPDATE ai_workflow_task SET status = 'skipped' WHERE instance_id = ? AND node_id = ? AND status = 'pending'",
                    instanceId, nodeId);
            for (Long rid : otherReviewed) {
                jdbc.update("UPDATE aoa_reviewed SET status_id = 32, advice = ?, reviewed_time = NOW() WHERE reviewed_id = ? AND status_id = 23",
                        "流程已由 " + me.getRealName() + " 处理", rid);
            }
        }

        Map<String, Object> values = loadFormValues(processId);
        Map<String, Object> ctx = buildContext(process, values);
        AdvanceResult ar = resumeAfterNode(instanceId, process, wf, nodeId, ctx, operatorId);
        Integer runningCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_workflow_instance WHERE process_id = ? AND status = 'running'", Integer.class, processId);
        boolean rootFinished = runningCount == null || runningCount == 0;
        if (rootFinished) {
            process.setStatusId(ar.approved ? 25L : 26L);
        } else {
            process.setStatusId(24L);
        }
        processListDao.save(process);
        String nextNode = ar.nextNodeName;
        if (!rootFinished && (nextNode == null || nextNode.isEmpty())) {
            List<Map<String, Object>> runningRows = jdbc.queryForList(
                    "SELECT workflow_json, current_node_ids FROM ai_workflow_instance WHERE process_id = ? AND status = 'running' ORDER BY id LIMIT 1", processId);
            if (!runningRows.isEmpty()) {
                nextNode = currentNodesLabel(runningRows.get(0).get("workflow_json"), runningRows.get(0).get("current_node_ids"));
            }
        }
        result.put("finished", rootFinished);
        result.put("approved", rootFinished && ar.approved);
        result.put("nextNode", nextNode == null ? "" : nextNode);
        String summary = "已批准流程 #" + processId + "（" + process.getTypeNmae() + "「" + process.getProcessName()
                + "」，节点：" + nodeName + "），意见：" + advice;
        if (rootFinished) {
            summary += ar.approved ? "；流程已完成" : "；流程已结束";
        } else if (nextNode != null && !nextNode.isEmpty()) {
            summary += "；已流转到「" + nextNode + "」";
        }
        result.put("summary", summary);
        return result;
    }

    public void cancel(Long processId, Long userId) {
        List<Map<String, Object>> instances = jdbc.queryForList(
                "SELECT id, parent_instance_id FROM ai_workflow_instance WHERE process_id = ? AND status = 'running' ORDER BY id", processId);
        if (instances.isEmpty()) {
            return;
        }
        for (Map<String, Object> row : instances) {
            Long instanceId = toLong(row.get("id"));
            jdbc.update("UPDATE ai_workflow_instance SET status = 'cancelled', current_node_ids = NULL, finished_at = NOW() WHERE id = ?", instanceId);
            jdbc.update("UPDATE ai_workflow_task SET status = 'skipped' WHERE instance_id = ? AND status = 'pending'", instanceId);
            jdbc.update("DELETE FROM ai_workflow_join WHERE instance_id = ?", instanceId);
            if (row.get("parent_instance_id") == null) {
                log(instanceId, processId, null, null, "cancel", "申请人撤回申请", userId);
            }
        }
    }

    public Map<String, Object> detail(Long processId) {
        List<Map<String, Object>> instances = jdbc.queryForList(
                "SELECT id, template_id, template_version, workflow_json, status, current_node_ids, parent_instance_id, parent_node_id, created_at, finished_at "
                        + "FROM ai_workflow_instance WHERE process_id = ? AND parent_instance_id IS NULL ORDER BY id DESC LIMIT 1", processId);
        if (instances.isEmpty()) {
            instances = jdbc.queryForList(
                    "SELECT id, template_id, template_version, workflow_json, status, current_node_ids, parent_instance_id, parent_node_id, created_at, finished_at "
                            + "FROM ai_workflow_instance WHERE process_id = ? ORDER BY id DESC LIMIT 1", processId);
        }
        if (instances.isEmpty()) {
            return null;
        }
        Map<String, Object> instance = instances.get(0);
        Long instanceId = toLong(instance.get("id"));
        JSONObject wf = JSON.parseObject(String.valueOf(instance.get("workflow_json")));
        List<Map<String, Object>> tasks = jdbc.queryForList(
                "SELECT id, instance_id, node_id, node_name, node_type, assignee_id, status, advice, due_at, created_at, acted_at "
                        + "FROM ai_workflow_task WHERE process_id = ? ORDER BY id", processId);
        List<Map<String, Object>> logs = jdbc.queryForList(
                "SELECT id, instance_id, node_id, node_name, action, detail, operator_id, created_at FROM ai_workflow_log WHERE process_id = ? ORDER BY id", processId);
        List<Map<String, Object>> children = jdbc.queryForList(
                "SELECT id, template_id, status, parent_node_id, created_at, finished_at FROM ai_workflow_instance WHERE process_id = ? AND parent_instance_id IS NOT NULL ORDER BY id", processId);
        Map<String, List<Map<String, Object>>> tasksByNode = new LinkedHashMap<>();
        for (Map<String, Object> task : tasks) {
            String nodeId = String.valueOf(task.get("node_id"));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(task.get("id")));
            item.put("nodeId", nodeId);
            item.put("nodeName", task.get("node_name"));
            item.put("nodeType", task.get("node_type"));
            item.put("assigneeId", toLong(task.get("assignee_id")));
            item.put("assignee", toLong(task.get("assignee_id")) == null
                    ? ("timer".equals(String.valueOf(task.get("node_type"))) ? "系统" : "")
                    : userName(toLong(task.get("assignee_id"))));
            item.put("status", task.get("status"));
            item.put("advice", task.get("advice") == null ? "" : task.get("advice"));
            item.put("dueAt", fmt(task.get("due_at")));
            item.put("createdAt", fmt(task.get("created_at")));
            item.put("actedAt", fmt(task.get("acted_at")));
            tasksByNode.computeIfAbsent(nodeId, k -> new ArrayList<>()).add(item);
        }
        Set<String> activeNodes = parseActive(instance.get("current_node_ids"));
        Set<String> visitedNodes = new HashSet<>();
        for (Map<String, Object> log : logs) {
            if (log.get("node_id") != null) {
                visitedNodes.add(String.valueOf(log.get("node_id")));
            }
        }
        Map<String, String> childStatusByNode = new LinkedHashMap<>();
        for (Map<String, Object> child : children) {
            if (child.get("parent_node_id") != null) {
                childStatusByNode.put(String.valueOf(child.get("parent_node_id")), String.valueOf(child.get("status")));
            }
        }
        List<Map<String, Object>> nodes = new ArrayList<>();
        JSONArray wfNodes = wf.getJSONArray("nodes");
        for (int i = 0; i < wfNodes.size(); i++) {
            JSONObject node = wfNodes.getJSONObject(i);
            String nodeId = node.getString("id");
            String nodeType = node.getString("type");
            List<Map<String, Object>> nodeTasks = tasksByNode.getOrDefault(nodeId, new ArrayList<>());
            String status = "pending";
            boolean anyRejected = false;
            boolean anyPending = false;
            boolean anyApproved = false;
            for (Map<String, Object> t : nodeTasks) {
                String s = String.valueOf(t.get("status"));
                if ("rejected".equals(s)) {
                    anyRejected = true;
                } else if ("pending".equals(s)) {
                    anyPending = true;
                } else if ("approved".equals(s)) {
                    anyApproved = true;
                }
            }
            if (anyRejected) {
                status = "rejected";
            } else if (anyPending || activeNodes.contains(nodeId)) {
                status = "active";
            } else if (anyApproved) {
                status = "done";
            } else if (visitedNodes.contains(nodeId)) {
                status = "done";
            }
            if ("start".equals(nodeType)) {
                status = "done";
            } else if ("end".equals(nodeType)) {
                String instanceStatus = String.valueOf(instance.get("status"));
                status = "approved".equals(instanceStatus) ? "done" : ("rejected".equals(instanceStatus) ? "rejected" : "pending");
            } else if ("subprocess".equals(nodeType) && childStatusByNode.containsKey(nodeId)) {
                String childStatus = childStatusByNode.get(nodeId);
                status = "running".equals(childStatus) ? "active" : ("approved".equals(childStatus) ? "done" : "rejected");
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", nodeId);
            item.put("type", nodeType);
            item.put("name", node.getString("name"));
            item.put("x", node.getDoubleValue("x"));
            item.put("y", node.getDoubleValue("y"));
            item.put("status", status);
            item.put("tasks", nodeTasks);
            nodes.add(item);
        }
        List<Map<String, Object>> logItems = new ArrayList<>();
        for (Map<String, Object> log : logs) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(log.get("id")));
            item.put("instanceId", toLong(log.get("instance_id")));
            item.put("nodeId", log.get("node_id"));
            item.put("nodeName", log.get("node_name"));
            item.put("action", log.get("action"));
            item.put("detail", log.get("detail") == null ? "" : log.get("detail"));
            item.put("operator", userName(toLong(log.get("operator_id"))));
            item.put("createdAt", fmt(log.get("created_at")));
            logItems.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        Map<String, Object> inst = new LinkedHashMap<>();
        inst.put("id", instanceId);
        inst.put("templateId", toLong(instance.get("template_id")));
        inst.put("templateVersion", toLong(instance.get("template_version")));
        inst.put("status", instance.get("status"));
        inst.put("currentNodeIds", instance.get("current_node_ids") == null ? "" : instance.get("current_node_ids"));
        inst.put("createdAt", fmt(instance.get("created_at")));
        inst.put("finishedAt", fmt(instance.get("finished_at")));
        result.put("instance", inst);
        result.put("nodes", nodes);
        result.put("edges", wf.getJSONArray("edges"));
        result.put("logs", logItems);
        result.put("children", children.size());
        return result;
    }

    // ------------------------------------------------------------------
    // Token based execution engine
    // ------------------------------------------------------------------

    private static class AdvanceResult {
        boolean finished;
        boolean approved;
        String nextNodeName;
    }

    private static class ExecContext {
        Long instanceId;
        ProcessList process;
        JSONObject wf;
        Map<String, Object> ctx;
        Long operatorId;
        Set<String> active = new LinkedHashSet<>();
        int steps;
        boolean completed;
    }

    private AdvanceResult runFrom(Long instanceId, ProcessList process, JSONObject wf, String nodeId, String incomingEdgeId,
            Map<String, Object> ctx, Long operatorId) {
        Map<String, Object> inst = instanceRow(instanceId);
        ExecContext ec = new ExecContext();
        ec.instanceId = instanceId;
        ec.process = process;
        ec.wf = wf;
        ec.ctx = ctx;
        ec.operatorId = operatorId;
        ec.active = parseActive(inst == null ? null : inst.get("current_node_ids"));
        advanceFrom(ec, nodeId, incomingEdgeId, 0);
        if (ec.completed) {
            AdvanceResult ar = new AdvanceResult();
            ar.finished = true;
            ar.approved = false;
            return ar;
        }
        if (ec.active.isEmpty()) {
            return completeInstance(instanceId, process, true, operatorId, "流程结束");
        }
        saveActive(instanceId, ec.active);
        AdvanceResult ar = new AdvanceResult();
        ar.finished = false;
        ar.nextNodeName = activeNames(wf, ec.active);
        return ar;
    }

    private AdvanceResult resumeAfterNode(Long instanceId, ProcessList process, JSONObject wf, String nodeId,
            Map<String, Object> ctx, Long operatorId) {
        Map<String, Object> inst = instanceRow(instanceId);
        ExecContext ec = new ExecContext();
        ec.instanceId = instanceId;
        ec.process = process;
        ec.wf = wf;
        ec.ctx = ctx;
        ec.operatorId = operatorId;
        ec.active = parseActive(inst == null ? null : inst.get("current_node_ids"));
        ec.active.remove(nodeId);
        followOutgoing(ec, nodeId, 0);
        if (ec.completed) {
            AdvanceResult ar = new AdvanceResult();
            ar.finished = true;
            ar.approved = false;
            return ar;
        }
        if (ec.active.isEmpty()) {
            return completeInstance(instanceId, process, true, operatorId, "流程结束");
        }
        saveActive(instanceId, ec.active);
        AdvanceResult ar = new AdvanceResult();
        ar.finished = false;
        ar.nextNodeName = activeNames(wf, ec.active);
        return ar;
    }

    private void advanceFrom(ExecContext ec, String nodeId, String incomingEdgeId, int depth) {
        String current = nodeId;
        String edgeKey = incomingEdgeId;
        for (int step = 0; step < 120; step++) {
            if (ec.steps++ > 500) {
                log(ec.instanceId, ec.process.getProcessId(), null, null, "error", "流程执行步数超限，已终止", ec.operatorId);
                return;
            }
            JSONObject node = findNode(ec.wf, current);
            if (node == null) {
                return;
            }
            String type = node.getString("type");
            String id = node.getString("id");
            String name = node.getString("name");
            if ("start".equals(type)) {
                followOutgoing(ec, id, depth);
                return;
            }
            if ("approve".equals(type) || "joint".equals(type)) {
                List<User> approvers = resolveNodeApprovers(node, ec.process, ec.ctx);
                if (approvers.isEmpty()) {
                    log(ec.instanceId, ec.process.getProcessId(), id, name, "skip", "未找到审批人，节点自动通过", ec.operatorId);
                    followOutgoing(ec, id, depth);
                    return;
                }
                if (("approve".equals(type) && !"any".equals(node.getString("mode")))
                        || ("joint".equals(type) && "seq".equals(node.getString("mode")))) {
                    approvers = approvers.subList(0, 1);
                }
                createTasks(ec, node, approvers);
                ec.active.add(id);
                return;
            }
            if ("condition".equals(type)) {
                String target = null;
                String matched = null;
                String expression = node.getString("expression");
                if (expression != null && !expression.trim().isEmpty()) {
                    boolean exprHit = false;
                    try {
                        exprHit = evaluateExpression(expression, ec.ctx);
                    } catch (Exception ignored) {
                        exprHit = false;
                    }
                    if (exprHit) {
                        target = node.getString("expressionTarget");
                        matched = "命中表达式 " + expression;
                    }
                }
                JSONArray conditions = node.getJSONArray("conditions");
                if ((target == null || target.isEmpty()) && conditions != null) {
                    for (int i = 0; i < conditions.size(); i++) {
                        JSONObject cond = conditions.getJSONObject(i);
                        Object actual = ec.ctx.get(cond.getString("field"));
                        if (evaluateCondition(actual, cond.getString("operator"), cond.getString("value"))) {
                            target = cond.getString("target");
                            matched = "命中条件 " + cond.getString("field") + " " + cond.getString("operator") + " " + cond.getString("value");
                            break;
                        }
                    }
                }
                if (target == null || target.isEmpty()) {
                    target = node.getString("defaultTarget");
                    matched = "未命中条件，走默认分支";
                }
                JSONObject targetNode = findNode(ec.wf, target);
                log(ec.instanceId, ec.process.getProcessId(), id, name, "condition",
                        "条件分支「" + name + "」：" + matched + " → " + (targetNode == null ? "结束" : targetNode.getString("name")), ec.operatorId);
                if (target == null || target.isEmpty() || targetNode == null) {
                    return;
                }
                String key = edgeIdBetween(ec.wf, id, target);
                if (key == null) {
                    key = (expression != null && !expression.trim().isEmpty() && target.equals(node.getString("expressionTarget")))
                            ? "expr:" + id + ":" + target : "cond:" + id + ":" + target;
                }
                current = target;
                edgeKey = key;
                continue;
            }
            if ("auto".equals(type)) {
                String expression = node.getString("expression");
                boolean hit = true;
                if (expression != null && !expression.trim().isEmpty()) {
                    try {
                        hit = evaluateExpression(expression, ec.ctx);
                    } catch (Exception ignored) {
                        hit = false;
                    }
                }
                String autoAction = "reject".equals(node.getString("autoAction")) ? "reject" : "approve";
                if (!hit) {
                    log(ec.instanceId, ec.process.getProcessId(), id, name, "auto",
                            "自动审批节点「" + name + "」未命中条件表达式，继续流转", ec.operatorId);
                    followOutgoing(ec, id, depth);
                    return;
                }
                if ("reject".equals(autoAction)) {
                    log(ec.instanceId, ec.process.getProcessId(), id, name, "auto",
                            "自动审批节点「" + name + "」命中规则，自动驳回", ec.operatorId);
                    rejectInstance(ec.instanceId, ec.process, ec.operatorId, "自动审批驳回", id, name);
                    ec.completed = true;
                    return;
                }
                log(ec.instanceId, ec.process.getProcessId(), id, name, "auto",
                        "自动审批节点「" + name + "」命中规则，自动通过", ec.operatorId);
                followOutgoing(ec, id, depth);
                return;
            }
            if ("timer".equals(type)) {
                double delayHours = node.getDoubleValue("delayHours");
                if (delayHours <= 0) {
                    delayHours = 1;
                }
                long minutes = Math.max(1L, Math.round(delayHours * 60));
                jdbc.update("INSERT INTO ai_workflow_task (instance_id, process_id, node_id, node_name, node_type, status, due_at, sla_level, created_at) "
                        + "VALUES (?, ?, ?, ?, 'timer', 'pending', DATE_ADD(NOW(), INTERVAL ? MINUTE), 0, NOW())",
                        ec.instanceId, ec.process.getProcessId(), id, name, minutes);
                log(ec.instanceId, ec.process.getProcessId(), id, name, "timer_wait",
                        "节点「" + name + "」等待 " + formatHours(delayHours) + " 小时后继续", ec.operatorId);
                ec.active.add(id);
                return;
            }
            if ("message".equals(type) || "cc".equals(type)) {
                sendMessageOrCc(ec, node);
                followOutgoing(ec, id, depth);
                return;
            }
            if ("parallel".equals(type)) {
                List<JSONObject> edges = outgoingEdges(ec.wf, id);
                log(ec.instanceId, ec.process.getProcessId(), id, name, "fork",
                        "并行网关「" + name + "」：同时进入 " + edges.size() + " 条分支", ec.operatorId);
                if (edges.isEmpty()) {
                    return;
                }
                for (JSONObject edge : edges) {
                    advanceFrom(ec, edge.getString("target"), edge.getString("id"), depth);
                }
                return;
            }
            if ("join".equals(type)) {
                String branchKey = edgeKey == null ? ("join:" + id) : edgeKey;
                try {
                    jdbc.update("INSERT IGNORE INTO ai_workflow_join (instance_id, node_id, branch_key, created_at) VALUES (?, ?, ?, NOW())",
                            ec.instanceId, id, branchKey);
                } catch (Exception ignored) {
                    // duplicate arrival
                }
                Set<String> required = incomingBranchKeys(ec.wf, id);
                Integer arrived = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM ai_workflow_join WHERE instance_id = ? AND node_id = ?", Integer.class, ec.instanceId, id);
                int arrivedCount = arrived == null ? 0 : arrived;
                log(ec.instanceId, ec.process.getProcessId(), id, name, "join",
                        "汇聚网关「" + name + "」已到达 " + arrivedCount + "/" + required.size() + " 条分支", ec.operatorId);
                if (arrivedCount < required.size()) {
                    ec.active.add(id);
                    return;
                }
                jdbc.update("DELETE FROM ai_workflow_join WHERE instance_id = ? AND node_id = ?", ec.instanceId, id);
                ec.active.remove(id);
                log(ec.instanceId, ec.process.getProcessId(), id, name, "join",
                        "汇聚网关「" + name + "」全部分支到达，继续流转", ec.operatorId);
                followOutgoing(ec, id, depth);
                return;
            }
            if ("subprocess".equals(type)) {
                enterSubprocess(ec, node, depth);
                return;
            }
            if ("signal".equals(type)) {
                String signalName = node.getString("signalName") == null ? "" : node.getString("signalName");
                log(ec.instanceId, ec.process.getProcessId(), id, name, "signal_wait",
                        "节点「" + name + "」等待信号「" + signalName + "」", ec.operatorId);
                ec.active.add(id);
                return;
            }
            if ("end".equals(type)) {
                log(ec.instanceId, ec.process.getProcessId(), id, name, "branch_end", "分支到达结束节点「" + name + "」", ec.operatorId);
                return;
            }
            return;
        }
    }

    private void followOutgoing(ExecContext ec, String nodeId, int depth) {
        List<JSONObject> edges = outgoingEdges(ec.wf, nodeId);
        if (edges.isEmpty()) {
            return;
        }
        for (JSONObject edge : edges) {
            advanceFrom(ec, edge.getString("target"), edge.getString("id"), depth);
        }
    }

    private String formatHours(double hours) {
        if (hours == Math.floor(hours)) {
            return String.valueOf((long) hours);
        }
        return String.valueOf(hours);
    }

    private void rejectInstance(Long instanceId, ProcessList process, Long operatorId, String reason, String nodeId, String nodeName) {
        Long processId = process.getProcessId();
        jdbc.update("UPDATE ai_workflow_task SET status = 'skipped' WHERE instance_id = ? AND status = 'pending'", instanceId);
        skipDescendantTasks(instanceId);
        jdbc.update("UPDATE aoa_reviewed SET status_id = 32, advice = ?, reviewed_time = NOW() WHERE pro_id = ? AND status_id = 23",
                reason, processId);
        process.setStatusId(26L);
        processListDao.save(process);
        jdbc.update("UPDATE ai_workflow_instance SET status = 'rejected', current_node_ids = NULL, finished_at = NOW() WHERE id = ?", instanceId);
        log(instanceId, processId, nodeId, nodeName, "end", "流程被驳回：" + reason, operatorId);
        Map<String, Object> inst = instanceRow(instanceId);
        if (inst != null && inst.get("parent_instance_id") != null) {
            rejectParentChain(toLong(inst.get("parent_instance_id")), process, operatorId, "子流程被驳回");
        }
        notify(operatorId, process.getUserId() == null ? null : process.getUserId().getUserId(),
                "【审批驳回】" + process.getProcessName(), "流程在「" + nodeName + "」被自动驳回：" + reason);
    }

    private void createTaskForApprover(Long instanceId, ProcessList process, JSONObject node, User approver, Long operatorId) {
        Long processId = process.getProcessId();
        String nodeId = node.getString("id");
        String nodeName = node.getString("name");
        String type = node.getString("type");
        double firstHours = 0;
        JSONArray slaLevels = node.getJSONArray("slaLevels");
        if (slaLevels != null && !slaLevels.isEmpty()) {
            firstHours = slaLevels.getJSONObject(0).getDoubleValue("afterHours");
        } else {
            firstHours = node.getDoubleValue("timeoutHours");
        }
        Reviewed reviewed = new Reviewed();
        reviewed.setUserId(approver);
        reviewed.setStatusId(23L);
        reviewed.setProId(process);
        reviewed.setDel(false);
        reviewed = reviewedDao.save(reviewed);
        if (firstHours > 0) {
            long minutes = Math.max(1L, Math.round(firstHours * 60));
            jdbc.update("INSERT INTO ai_workflow_task (instance_id, process_id, node_id, node_name, node_type, assignee_id, reviewed_id, status, due_at, sla_level, created_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, 'pending', DATE_ADD(NOW(), INTERVAL ? MINUTE), 0, NOW())",
                    instanceId, processId, nodeId, nodeName, type, approver.getUserId(), reviewed.getReviewedId(), minutes);
        } else {
            jdbc.update("INSERT INTO ai_workflow_task (instance_id, process_id, node_id, node_name, node_type, assignee_id, reviewed_id, status, sla_level, created_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, 'pending', 0, NOW())",
                    instanceId, processId, nodeId, nodeName, type, approver.getUserId(), reviewed.getReviewedId());
        }
        Long applicantId = process.getUserId() == null ? null : process.getUserId().getUserId();
        if (!approver.getUserId().equals(applicantId)) {
            notify(applicantId, approver.getUserId(),
                    "【待审批】" + (process.getUserId() == null ? "" : process.getUserId().getRealName())
                            + " 提交了「" + process.getTypeNmae() + "」",
                    "当前节点：" + nodeName + "（依次审批）；" + (process.getProcessDescribe() == null ? "" : process.getProcessDescribe()));
        }
        log(instanceId, processId, nodeId, nodeName, "seq", "依次审批：下一位审批人「" + approver.getRealName() + "」", operatorId);
    }

    private void createTasks(ExecContext ec, JSONObject node, List<User> approvers) {
        Long processId = ec.process.getProcessId();
        String nodeId = node.getString("id");
        String nodeName = node.getString("name");
        String type = node.getString("type");
        JSONArray slaLevels = node.getJSONArray("slaLevels");
        double firstHours = 0;
        if (slaLevels != null && !slaLevels.isEmpty()) {
            firstHours = slaLevels.getJSONObject(0).getDoubleValue("afterHours");
        } else {
            firstHours = node.getDoubleValue("timeoutHours");
        }
        List<String> names = new ArrayList<>();
        for (User approver : approvers) {
            Reviewed reviewed = new Reviewed();
            reviewed.setUserId(approver);
            reviewed.setStatusId(23L);
            reviewed.setProId(ec.process);
            reviewed.setDel(false);
            reviewed = reviewedDao.save(reviewed);
            Long reviewedId = reviewed.getReviewedId();
            if (firstHours > 0) {
                long minutes = Math.max(1L, Math.round(firstHours * 60));
                jdbc.update("INSERT INTO ai_workflow_task (instance_id, process_id, node_id, node_name, node_type, assignee_id, reviewed_id, status, due_at, sla_level, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, 'pending', DATE_ADD(NOW(), INTERVAL ? MINUTE), 0, NOW())",
                        ec.instanceId, processId, nodeId, nodeName, type, approver.getUserId(), reviewedId, minutes);
            } else {
                jdbc.update("INSERT INTO ai_workflow_task (instance_id, process_id, node_id, node_name, node_type, assignee_id, reviewed_id, status, sla_level, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, 'pending', 0, NOW())",
                        ec.instanceId, processId, nodeId, nodeName, type, approver.getUserId(), reviewedId);
            }
            names.add(approver.getRealName());
            Long applicantId = ec.process.getUserId() == null ? null : ec.process.getUserId().getUserId();
            if (!approver.getUserId().equals(applicantId)) {
                notify(applicantId, approver.getUserId(),
                        "【待审批】" + (ec.process.getUserId() == null ? "" : ec.process.getUserId().getRealName())
                                + " 提交了「" + ec.process.getTypeNmae() + "」",
                        "当前节点：" + nodeName + "；" + (ec.process.getProcessDescribe() == null ? "" : ec.process.getProcessDescribe()));
            }
        }
        String enterLabel = "joint".equals(type)
                ? ("seq".equals(node.getString("mode")) ? "进入依次审批节点「" : "进入会审节点「")
                : "进入审批节点「";
        log(ec.instanceId, processId, nodeId, nodeName, "enter",
                enterLabel + nodeName + "」，审批人：" + String.join("、", names), ec.operatorId);
    }

    private void sendMessageOrCc(ExecContext ec, JSONObject node) {
        Long processId = ec.process.getProcessId();
        String nodeId = node.getString("id");
        String nodeName = node.getString("name");
        String type = node.getString("type");
        List<Long> recipients = resolveRecipients(node, ec.process);
        String content = renderTemplate(node.getString("content"), ec.process, ec.ctx, nodeName);
        if (content.isEmpty()) {
            content = ("cc".equals(type) ? "抄送" : "消息") + "：" + ec.process.getProcessName();
        }
        String title = ("cc".equals(type) ? "【抄送】" : "【流程消息】") + ec.process.getProcessName();
        Long from = ec.operatorId == null ? (ec.process.getUserId() == null ? null : ec.process.getUserId().getUserId()) : ec.operatorId;
        for (Long recipient : recipients) {
            notify(from, recipient, title, content);
        }
        log(ec.instanceId, processId, nodeId, nodeName, "cc".equals(type) ? "cc" : "message",
                ("cc".equals(type) ? "抄送" : "发送消息") + "给 " + recipients.size() + " 人：" + content, ec.operatorId);
    }

    private void enterSubprocess(ExecContext ec, JSONObject node, int depth) {
        Long processId = ec.process.getProcessId();
        String nodeId = node.getString("id");
        String nodeName = node.getString("name");
        Long templateId = node.getLong("templateId");
        if (depth >= MAX_SUBPROCESS_DEPTH) {
            log(ec.instanceId, processId, nodeId, nodeName, "skip", "子流程嵌套层级超过上限，自动通过", ec.operatorId);
            followOutgoing(ec, nodeId, depth);
            return;
        }
        String childWorkflow = null;
        Integer childVersion = null;
        Map<String, Object> resolved = templateId == null ? null : resolveVersion(templateId);
        if (resolved != null) {
            childWorkflow = (String) resolved.get("workflowJson");
            childVersion = resolved.get("version") == null ? null : ((Number) resolved.get("version")).intValue();
        }
        if (childWorkflow == null || childWorkflow.trim().isEmpty()) {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT workflow_json FROM ai_process_template WHERE id = ?", templateId);
            if (!rows.isEmpty() && rows.get(0).get("workflow_json") != null) {
                childWorkflow = String.valueOf(rows.get(0).get("workflow_json"));
            }
        }
        if (childWorkflow == null || childWorkflow.trim().isEmpty()) {
            log(ec.instanceId, processId, nodeId, nodeName, "skip", "子流程模板未配置流程图，自动通过", ec.operatorId);
            followOutgoing(ec, nodeId, depth);
            return;
        }
        JSONObject childWf = JSON.parseObject(childWorkflow);
        jdbc.update("INSERT INTO ai_workflow_instance (process_id, template_id, template_version, workflow_json, status, parent_instance_id, parent_node_id, created_at) "
                + "VALUES (?, ?, ?, ?, 'running', ?, ?, NOW())", processId, templateId, childVersion, childWorkflow, ec.instanceId, nodeId);
        Long childId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        log(ec.instanceId, processId, nodeId, nodeName, "subprocess", "进入子流程「" + nodeName + "」（模板 #" + templateId + "）", ec.operatorId);
        log(childId, processId, null, null, "start", "子流程开始：" + nodeName, ec.operatorId);
        JSONObject childStart = findNodeByType(childWf, "start");
        if (childStart == null) {
            jdbc.update("UPDATE ai_workflow_instance SET status = 'approved', current_node_ids = NULL, finished_at = NOW() WHERE id = ?", childId);
            log(childId, processId, null, null, "end", "子流程缺少开始节点，自动结束", ec.operatorId);
            log(ec.instanceId, processId, nodeId, nodeName, "subprocess_end", "子流程「" + nodeName + "」已完成", ec.operatorId);
            followOutgoing(ec, nodeId, depth);
            return;
        }
        ExecContext childEc = new ExecContext();
        childEc.instanceId = childId;
        childEc.process = ec.process;
        childEc.wf = childWf;
        childEc.ctx = ec.ctx;
        childEc.operatorId = ec.operatorId;
        childEc.active = new LinkedHashSet<>();
        advanceFrom(childEc, childStart.getString("id"), null, depth + 1);
        if (childEc.active.isEmpty()) {
            jdbc.update("UPDATE ai_workflow_instance SET status = 'approved', current_node_ids = NULL, finished_at = NOW() WHERE id = ?", childId);
            log(childId, processId, null, null, "end", "子流程结束", ec.operatorId);
            log(ec.instanceId, processId, nodeId, nodeName, "subprocess_end", "子流程「" + nodeName + "」已完成", ec.operatorId);
            followOutgoing(ec, nodeId, depth);
        } else {
            saveActive(childId, childEc.active);
            ec.active.add(nodeId);
        }
    }

    private AdvanceResult completeInstance(Long instanceId, ProcessList process, boolean approved, Long operatorId, String detail) {
        Long processId = process.getProcessId();
        Map<String, Object> inst = instanceRow(instanceId);
        jdbc.update("UPDATE ai_workflow_instance SET status = ?, current_node_ids = NULL, finished_at = NOW() WHERE id = ?",
                approved ? "approved" : "rejected", instanceId);
        jdbc.update("DELETE FROM ai_workflow_join WHERE instance_id = ?", instanceId);
        log(instanceId, processId, null, null, "end", detail, operatorId);
        AdvanceResult ar = new AdvanceResult();
        ar.finished = true;
        ar.approved = approved;
        if (inst != null && inst.get("parent_instance_id") != null) {
            Long parentId = toLong(inst.get("parent_instance_id"));
            String parentNodeId = String.valueOf(inst.get("parent_node_id"));
            if (approved) {
                resumeParent(parentId, parentNodeId, process, operatorId);
            } else {
                rejectParentChain(parentId, process, operatorId, "子流程被驳回");
            }
            return ar;
        }
        if (approved) {
            notify(operatorId, process.getUserId() == null ? null : process.getUserId().getUserId(),
                    "【审批通过】" + process.getProcessName(),
                    "您的「" + process.getTypeNmae() + "」申请已全部审批通过：" + process.getProcessName());
        }
        return ar;
    }

    private void resumeParent(Long parentInstanceId, String parentNodeId, ProcessList process, Long operatorId) {
        Map<String, Object> parent = instanceRow(parentInstanceId);
        if (parent == null) {
            return;
        }
        JSONObject wf = JSON.parseObject(String.valueOf(parent.get("workflow_json")));
        ExecContext ec = new ExecContext();
        ec.instanceId = parentInstanceId;
        ec.process = process;
        ec.wf = wf;
        ec.ctx = buildContext(process, loadFormValues(process.getProcessId()));
        ec.operatorId = operatorId;
        ec.active = parseActive(parent.get("current_node_ids"));
        ec.active.remove(parentNodeId);
        log(parentInstanceId, process.getProcessId(), parentNodeId, nodeNameOf(wf, parentNodeId), "subprocess_end",
                "子流程「" + nodeNameOf(wf, parentNodeId) + "」已完成，继续流转", operatorId);
        followOutgoing(ec, parentNodeId, 0);
        if (ec.active.isEmpty()) {
            completeInstance(parentInstanceId, process, true, operatorId, "流程结束");
        } else {
            saveActive(parentInstanceId, ec.active);
        }
    }

    private void rejectParentChain(Long parentInstanceId, ProcessList process, Long operatorId, String detail) {
        Map<String, Object> parent = instanceRow(parentInstanceId);
        if (parent == null) {
            return;
        }
        jdbc.update("UPDATE ai_workflow_task SET status = 'skipped' WHERE instance_id = ? AND status = 'pending'", parentInstanceId);
        skipDescendantTasks(parentInstanceId);
        jdbc.update("UPDATE ai_workflow_instance SET status = 'rejected', current_node_ids = NULL, finished_at = NOW() WHERE id = ?", parentInstanceId);
        jdbc.update("DELETE FROM ai_workflow_join WHERE instance_id = ?", parentInstanceId);
        log(parentInstanceId, process.getProcessId(), null, null, "end", detail, operatorId);
        if (parent.get("parent_instance_id") != null) {
            rejectParentChain(toLong(parent.get("parent_instance_id")), process, operatorId, detail);
        }
    }

    private void skipDescendantTasks(Long instanceId) {
        List<Long> children = jdbc.queryForList(
                "SELECT id FROM ai_workflow_instance WHERE parent_instance_id = ? AND status = 'running'", Long.class, instanceId);
        for (Long child : children) {
            jdbc.update("UPDATE ai_workflow_task SET status = 'skipped' WHERE instance_id = ? AND status = 'pending'", child);
            skipDescendantTasks(child);
        }
    }

    private Set<String> parseActive(Object raw) {
        Set<String> active = new LinkedHashSet<>();
        if (raw == null) {
            return active;
        }
        for (String part : String.valueOf(raw).split(",")) {
            if (!part.trim().isEmpty()) {
                active.add(part.trim());
            }
        }
        return active;
    }

    private void saveActive(Long instanceId, Set<String> active) {
        jdbc.update("UPDATE ai_workflow_instance SET current_node_ids = ? WHERE id = ?",
                active.isEmpty() ? null : String.join(",", active), instanceId);
    }

    private String activeNames(JSONObject wf, Set<String> active) {
        List<String> names = new ArrayList<>();
        for (String id : active) {
            JSONObject node = findNode(wf, id);
            if (node != null) {
                names.add(node.getString("name"));
            }
        }
        return String.join("、", names);
    }

    private String nodeNameOf(JSONObject wf, String nodeId) {
        JSONObject node = findNode(wf, nodeId);
        return node == null ? nodeId : node.getString("name");
    }

    private List<JSONObject> outgoingEdges(JSONObject wf, String nodeId) {
        List<JSONObject> list = new ArrayList<>();
        JSONArray edges = wf.getJSONArray("edges");
        if (edges == null) {
            return list;
        }
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            if (nodeId.equals(edge.getString("source"))) {
                list.add(edge);
            }
        }
        return list;
    }

    private String edgeIdBetween(JSONObject wf, String source, String target) {
        JSONArray edges = wf.getJSONArray("edges");
        if (edges == null) {
            return null;
        }
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            if (source.equals(edge.getString("source")) && target.equals(edge.getString("target"))) {
                return edge.getString("id");
            }
        }
        return null;
    }

    private Set<String> incomingBranchKeys(JSONObject wf, String joinId) {
        Set<String> keys = new LinkedHashSet<>();
        JSONArray edges = wf.getJSONArray("edges");
        if (edges != null) {
            for (int i = 0; i < edges.size(); i++) {
                JSONObject edge = edges.getJSONObject(i);
                if (joinId.equals(edge.getString("target"))) {
                    keys.add(edge.getString("id"));
                }
            }
        }
        JSONArray nodes = wf.getJSONArray("nodes");
        if (nodes != null) {
            for (int i = 0; i < nodes.size(); i++) {
                JSONObject node = nodes.getJSONObject(i);
                if (!"condition".equals(node.getString("type"))) {
                    continue;
                }
                boolean targets = false;
                JSONArray conds = node.getJSONArray("conditions");
                if (conds != null) {
                    for (int j = 0; j < conds.size(); j++) {
                        if (joinId.equals(conds.getJSONObject(j).getString("target"))) {
                            targets = true;
                            break;
                        }
                    }
                }
                if (joinId.equals(node.getString("defaultTarget"))) {
                    targets = true;
                }
                if (targets) {
                    keys.add("cond:" + node.getString("id") + ":" + joinId);
                }
            }
        }
        return keys;
    }

    private Map<String, Object> instanceRow(Long instanceId) {
        if (instanceId == null) {
            return null;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, process_id, template_id, template_version, workflow_json, status, current_node_ids, parent_instance_id, parent_node_id, created_at, finished_at "
                        + "FROM ai_workflow_instance WHERE id = ?", instanceId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private List<User> resolveNodeApprovers(JSONObject node, ProcessList process, Map<String, Object> ctx) {
        List<User> users = new ArrayList<>();
        JSONArray names = node.getJSONArray("approvers");
        if (names != null) {
            for (int i = 0; i < names.size(); i++) {
                for (User user : resolveApproverToken(names.getString(i), process, ctx)) {
                    if (user != null && !users.contains(user)) {
                        users.add(user);
                    }
                }
            }
        }
        if (users.isEmpty() && process.getUserId() != null && process.getUserId().getFatherId() != null) {
            userDao.findById(process.getUserId().getFatherId()).ifPresent(users::add);
        }
        return users;
    }

    private List<User> resolveApproverToken(String rawToken, ProcessList process, Map<String, Object> ctx) {
        List<User> users = new ArrayList<>();
        String token = trim(rawToken);
        if (token.isEmpty()) {
            return users;
        }
        if ("applicant".equals(token) || "initiator".equals(token)) {
            if (process.getUserId() != null) {
                users.add(process.getUserId());
            }
            return users;
        }
        if ("leader".equals(token) || token.startsWith("leader:")) {
            int levels = 1;
            if (token.startsWith("leader:")) {
                try {
                    levels = Math.max(1, Integer.parseInt(token.substring(7).trim()));
                } catch (Exception ignored) {
                    levels = 1;
                }
            }
            Long currentId = process.getUserId() == null ? null : process.getUserId().getFatherId();
            for (int i = 0; i < levels && currentId != null; i++) {
                User leader = userDao.findById(currentId).orElse(null);
                if (leader == null) {
                    break;
                }
                if (i == levels - 1) {
                    users.add(leader);
                }
                currentId = leader.getFatherId();
            }
            return users;
        }
        if (token.startsWith("role:")) {
            String key = token.substring(5).trim();
            Long roleId = resolveRoleId(key);
            if (roleId != null) {
                for (Long userId : jdbc.queryForList(
                        "SELECT user_id FROM aoa_user WHERE role_id = ? AND (is_lock IS NULL OR is_lock = 0) ORDER BY user_id", Long.class, roleId)) {
                    userDao.findById(userId).ifPresent(users::add);
                }
            }
            return users;
        }
        if (token.startsWith("dept:")) {
            String key = token.substring(5).trim();
            Long deptId = resolveDeptId(key);
            if (deptId != null) {
                for (Long userId : jdbc.queryForList(
                        "SELECT user_id FROM aoa_user WHERE dept_id = ? AND (is_lock IS NULL OR is_lock = 0) ORDER BY user_id", Long.class, deptId)) {
                    userDao.findById(userId).ifPresent(users::add);
                }
            }
            return users;
        }
        if (token.startsWith("deptleader:")) {
            String key = token.substring(11).trim();
            Long deptId = resolveDeptId(key);
            if (deptId != null) {
                List<Long> managers = jdbc.queryForList("SELECT deptmanager FROM aoa_dept WHERE dept_id = ?", Long.class, deptId);
                if (!managers.isEmpty() && managers.get(0) != null) {
                    userDao.findById(managers.get(0)).ifPresent(users::add);
                }
            }
            return users;
        }
        if (token.startsWith("field:")) {
            String fieldKey = token.substring(6).trim();
            Object value = ctx == null ? null : ctx.get(fieldKey);
            if (value != null && !String.valueOf(value).trim().isEmpty()) {
                User user = resolveUser(String.valueOf(value));
                if (user != null) {
                    users.add(user);
                }
            }
            return users;
        }
        User user = resolveUser(token);
        if (user != null) {
            users.add(user);
        }
        return users;
    }

    private Long resolveRoleId(String key) {
        if (key.isEmpty()) {
            return null;
        }
        try {
            Long id = Long.parseLong(key);
            Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM aoa_role_ WHERE role_id = ?", Integer.class, id);
            return exists != null && exists > 0 ? id : null;
        } catch (Exception ignored) {
            // try by name
        }
        List<Long> ids = jdbc.queryForList("SELECT role_id FROM aoa_role_ WHERE role_name = ? OR role_name LIKE ? LIMIT 1", Long.class, key, "%" + key + "%");
        return ids.isEmpty() ? null : ids.get(0);
    }

    private Long resolveDeptId(String key) {
        if (key.isEmpty()) {
            return null;
        }
        try {
            Long id = Long.parseLong(key);
            Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM aoa_dept WHERE dept_id = ?", Integer.class, id);
            return exists != null && exists > 0 ? id : null;
        } catch (Exception ignored) {
            // try by name
        }
        List<Long> ids = jdbc.queryForList("SELECT dept_id FROM aoa_dept WHERE dept_name = ? OR dept_name LIKE ? LIMIT 1", Long.class, key, "%" + key + "%");
        return ids.isEmpty() ? null : ids.get(0);
    }

    private List<Long> resolveRecipients(JSONObject node, ProcessList process) {
        List<Long> ids = new ArrayList<>();
        JSONArray recipients = node.getJSONArray("recipients");
        if (recipients != null) {
            for (int i = 0; i < recipients.size(); i++) {
                String token = trim(recipients.getString(i));
                if (token.isEmpty()) {
                    continue;
                }
                if ("applicant".equals(token)) {
                    if (process.getUserId() != null && !ids.contains(process.getUserId().getUserId())) {
                        ids.add(process.getUserId().getUserId());
                    }
                } else if ("leader".equals(token)) {
                    if (process.getUserId() != null && process.getUserId().getFatherId() != null
                            && !ids.contains(process.getUserId().getFatherId())) {
                        ids.add(process.getUserId().getFatherId());
                    }
                } else {
                    User user = resolveUser(token);
                    if (user != null && !ids.contains(user.getUserId())) {
                        ids.add(user.getUserId());
                    }
                }
            }
        }
        if (ids.isEmpty() && process.getUserId() != null) {
            ids.add(process.getUserId().getUserId());
        }
        return ids;
    }

    private String renderTemplate(String template, ProcessList process, Map<String, Object> ctx, String nodeName) {
        if (template == null || template.trim().isEmpty()) {
            return "";
        }
        String text = template;
        text = text.replace("{applicant}", process.getUserId() == null ? "" : process.getUserId().getRealName());
        text = text.replace("{title}", process.getProcessName() == null ? "" : process.getProcessName());
        text = text.replace("{type}", process.getTypeNmae() == null ? "" : process.getTypeNmae());
        text = text.replace("{node}", nodeName == null ? "" : nodeName);
        for (Map.Entry<String, Object> entry : ctx.entrySet()) {
            if (entry.getValue() != null) {
                text = text.replace("{" + entry.getKey() + "}", String.valueOf(entry.getValue()));
            }
        }
        return text;
    }

    private Map<String, Object> buildContext(ProcessList process, Map<String, Object> values) {
        Map<String, Object> ctx = new LinkedHashMap<>();
        if (values != null) {
            ctx.putAll(values);
        }
        ctx.put("title", process.getProcessName() == null ? "" : process.getProcessName());
        ctx.put("type", process.getTypeNmae() == null ? "" : process.getTypeNmae());
        ctx.put("applicant", process.getUserId() == null ? "" : process.getUserId().getRealName());
        Double amount = firstNumber(values, "amount", "金额", "total", "money");
        if (amount != null) {
            ctx.put("amount", amount);
        }
        Double days = firstNumber(values, "days", "天数", "leave_days");
        if (days != null) {
            ctx.put("days", days);
        }
        return ctx;
    }

    private Double firstNumber(Map<String, Object> values, String... keys) {
        if (values == null) {
            return null;
        }
        for (String key : keys) {
            Object value = values.get(key);
            if (value == null) {
                continue;
            }
            try {
                return Double.parseDouble(String.valueOf(value).trim());
            } catch (Exception ignored) {
                // try next key
            }
        }
        return null;
    }

    public boolean evaluateCondition(Object actual, String operator, String expected) {
        if (actual == null || operator == null || expected == null) {
            return false;
        }
        String a = String.valueOf(actual).trim();
        String b = expected.trim();
        if ("contains".equals(operator)) {
            return a.contains(b);
        }
        Double an = parseDouble(a);
        Double bn = parseDouble(b);
        if ("=".equals(operator)) {
            return an != null && bn != null ? an.doubleValue() == bn.doubleValue() : a.equals(b);
        }
        if ("!=".equals(operator)) {
            return an != null && bn != null ? an.doubleValue() != bn.doubleValue() : !a.equals(b);
        }
        if (an == null || bn == null) {
            return false;
        }
        switch (operator) {
            case "<=":
                return an <= bn;
            case "<":
                return an < bn;
            case ">=":
                return an >= bn;
            case ">":
                return an > bn;
            default:
                return false;
        }
    }

    private Double parseDouble(String value) {
        try {
            return Double.parseDouble(value);
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, Object> loadFormValues(Long processId) {
        Map<String, Object> values = new LinkedHashMap<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT values_json FROM ai_process_form_data WHERE process_id = ? ORDER BY id DESC LIMIT 1", processId);
            if (!rows.isEmpty() && rows.get(0).get("values_json") != null) {
                JSONObject parsed = JSON.parseObject(String.valueOf(rows.get(0).get("values_json")));
                if (parsed != null) {
                    for (String key : parsed.keySet()) {
                        values.put(key, parsed.get(key));
                    }
                }
            }
        } catch (Exception ignored) {
            // no form data
        }
        return values;
    }

    private JSONObject findNode(JSONObject wf, String nodeId) {
        if (wf == null || nodeId == null) {
            return null;
        }
        JSONArray nodes = wf.getJSONArray("nodes");
        if (nodes == null) {
            return null;
        }
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (nodeId.equals(node.getString("id"))) {
                return node;
            }
        }
        return null;
    }

    private JSONObject findNodeByType(JSONObject wf, String type) {
        JSONArray nodes = wf.getJSONArray("nodes");
        if (nodes == null) {
            return null;
        }
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (type.equals(node.getString("type"))) {
                return node;
            }
        }
        return null;
    }

    private void log(Long instanceId, Long processId, String nodeId, String nodeName, String action, String detail, Long operatorId) {
        try {
            String safeDetail = detail == null ? "" : (detail.length() > 480 ? detail.substring(0, 480) : detail);
            jdbc.update("INSERT INTO ai_workflow_log (instance_id, process_id, node_id, node_name, action, detail, operator_id, created_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, NOW())", instanceId, processId, nodeId, nodeName, action, safeDetail, operatorId);
        } catch (Exception e) {
            logger.warn("Failed to write workflow log: {}", e.getMessage());
        }
    }

    private void notify(Long fromUserId, Long toUserId, String title, String content) {
        if (toUserId == null) {
            return;
        }
        try {
            String safeTitle = title == null ? "流程通知" : (title.length() > 120 ? title.substring(0, 120) : title);
            String safeContent = content == null ? "" : (content.length() > 240 ? content.substring(0, 240) + "…" : content);
            jdbc.update("INSERT INTO aoa_notice_list (title, content, notice_time, modify_time, user_id, status_id, type_id, is_top) "
                    + "VALUES (?, ?, NOW(), NOW(), ?, 1, 15, 0)", safeTitle, safeContent, fromUserId);
            Long noticeId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            jdbc.update("INSERT INTO aoa_notice_user_relation (relatin_notice_id, relatin_user_id, is_read) VALUES (?, ?, 0)",
                    noticeId, toUserId);
        } catch (Exception e) {
            logger.warn("Failed to send workflow notice: {}", e.getMessage());
        }
    }

    private User resolveUser(String key) {
        if (key == null || key.trim().isEmpty()) {
            return null;
        }
        String k = key.trim();
        User user = userDao.findByUserName(k);
        if (user != null) {
            return user;
        }
        List<User> matches = userDao.findbyUserNameLike(k, PageRequest.of(0, 1)).getContent();
        return matches.isEmpty() ? null : matches.get(0);
    }

    private String userName(Long userId) {
        if (userId == null) {
            return "";
        }
        try {
            String name = jdbc.queryForObject("SELECT real_name FROM aoa_user WHERE user_id = ?", String.class, userId);
            return name == null ? "" : name;
        } catch (Exception e) {
            return "";
        }
    }

    private JSONArray normalizeStringArray(Object raw) {
        JSONArray array = new JSONArray();
        if (raw instanceof List) {
            for (Object entry : (List<?>) raw) {
                String value = trim(entry == null ? "" : String.valueOf(entry));
                if (!value.isEmpty() && !array.contains(value)) {
                    array.add(value);
                }
            }
        } else if (raw != null) {
            for (String part : String.valueOf(raw).split("[,;，；、\\s]+")) {
                String value = part.trim();
                if (!value.isEmpty() && !array.contains(value)) {
                    array.add(value);
                }
            }
        }
        return array;
    }

    private String defaultNodeName(String type) {
        switch (type) {
            case "start":
                return "开始";
            case "approve":
                return "审批";
            case "joint":
                return "会审";
            case "condition":
                return "条件分支";
            case "message":
                return "消息";
            case "cc":
                return "抄送";
            case "parallel":
                return "并行分支";
            case "join":
                return "汇聚";
            case "subprocess":
                return "子流程";
            case "signal":
                return "信号捕获";
            case "auto":
                return "自动审批";
            case "timer":
                return "等待延迟";
            case "end":
                return "结束";
            default:
                return type;
        }
    }

    // ------------------------------------------------------------------
    // Timeout boundary events & escalation
    // ------------------------------------------------------------------

    @Scheduled(fixedDelayString = "${ai.workflow.timeout-scan-ms:60000}")
    public void scanTimeouts() {
        long start = System.currentTimeMillis();
        try {
            Map<String, Object> result = processTimeouts();
            long processed = result.get("processed") == null ? 0 : ((Number) result.get("processed")).longValue();
            JobRuns.mark("工作流超时扫描", true, "处理超时任务 " + processed + " 项", System.currentTimeMillis() - start);
            if (processed > 0) {
                logger.info("Workflow timeout scan processed {} tasks", processed);
            }
        } catch (Exception e) {
            JobRuns.mark("工作流超时扫描", false, e.getMessage(), System.currentTimeMillis() - start);
            logger.warn("Workflow timeout scan failed: {}", e.getMessage());
        }
    }

    public Map<String, Object> processTimeouts() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT t.id, t.instance_id, t.process_id, t.node_id, t.node_name, t.assignee_id, t.reviewed_id, t.sla_level, i.workflow_json "
                        + "FROM ai_workflow_task t JOIN ai_workflow_instance i ON i.id = t.instance_id "
                        + "WHERE t.status = 'pending' AND t.due_at IS NOT NULL AND t.due_at <= NOW() AND i.status = 'running' ORDER BY t.id");
        int processed = 0;
        List<Map<String, Object>> details = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            try {
                Long taskId = toLong(row.get("id"));
                Long instanceId = toLong(row.get("instance_id"));
                Long processId = toLong(row.get("process_id"));
                String nodeId = String.valueOf(row.get("node_id"));
                String nodeName = row.get("node_name") == null ? "" : String.valueOf(row.get("node_name"));
                Long assigneeId = toLong(row.get("assignee_id"));
                Long reviewedId = toLong(row.get("reviewed_id"));
                int slaLevel = (int) num(row.get("sla_level"));
                JSONObject wf = JSON.parseObject(String.valueOf(row.get("workflow_json")));
                JSONObject node = findNode(wf, nodeId);
                if (node != null && "timer".equals(node.getString("type"))) {
                    ProcessList timerProcess = processListDao.findById(processId).orElse(null);
                    if (timerProcess == null) {
                        jdbc.update("UPDATE ai_workflow_task SET due_at = NULL WHERE id = ?", taskId);
                        continue;
                    }
                    jdbc.update("UPDATE ai_workflow_task SET status = 'approved', advice = '等待结束', acted_at = NOW() WHERE id = ?", taskId);
                    log(instanceId, processId, nodeId, nodeName, "timer", "节点「" + nodeName + "」等待结束，继续流转", null);
                    ExecContext ec = new ExecContext();
                    ec.instanceId = instanceId;
                    ec.process = timerProcess;
                    ec.wf = wf;
                    ec.ctx = buildContext(timerProcess, loadFormValues(processId));
                    Map<String, Object> instRow = instanceRow(instanceId);
                    ec.active = parseActive(instRow == null ? null : instRow.get("current_node_ids"));
                    ec.active.remove(nodeId);
                    followOutgoing(ec, nodeId, 0);
                    if (!ec.completed) {
                        if (ec.active.isEmpty()) {
                            completeInstance(instanceId, timerProcess, true, null, "流程结束");
                            Integer runningCount = jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM ai_workflow_instance WHERE process_id = ? AND status = 'running'", Integer.class, processId);
                            if (runningCount == null || runningCount == 0) {
                                timerProcess.setStatusId(25L);
                                processListDao.save(timerProcess);
                            }
                        } else {
                            saveActive(instanceId, ec.active);
                            if (timerProcess.getStatusId() != null && timerProcess.getStatusId() == 23L) {
                                timerProcess.setStatusId(24L);
                                processListDao.save(timerProcess);
                            }
                        }
                    }
                    processed++;
                    Map<String, Object> timerDetail = new LinkedHashMap<>();
                    timerDetail.put("taskId", taskId);
                    timerDetail.put("processId", processId);
                    timerDetail.put("nodeName", nodeName);
                    timerDetail.put("action", "timer");
                    timerDetail.put("level", 1);
                    details.add(timerDetail);
                    continue;
                }
                JSONArray levels = node == null ? null : node.getJSONArray("slaLevels");
                if (levels == null || levels.isEmpty()) {
                    levels = new JSONArray();
                    if (node != null && node.getDoubleValue("timeoutHours") > 0) {
                        JSONObject level = new JSONObject(true);
                        level.put("afterHours", node.getDoubleValue("timeoutHours"));
                        String action = trim(node.getString("timeoutAction"));
                        level.put("action", TIMEOUT_ACTIONS.contains(action) ? action : "notify");
                        level.put("user", trim(node.getString("timeoutUser")));
                        levels.add(level);
                    }
                }
                if (levels.isEmpty()) {
                    jdbc.update("UPDATE ai_workflow_task SET due_at = NULL WHERE id = ?", taskId);
                    continue;
                }
                int levelIndex = Math.min(Math.max(0, slaLevel), levels.size() - 1);
                JSONObject level = levels.getJSONObject(levelIndex);
                String action = trim(level.getString("action"));
                if (!TIMEOUT_ACTIONS.contains(action)) {
                    action = "notify";
                }
                String timeoutUser = trim(level.getString("user"));
                ProcessList process = processListDao.findById(processId).orElse(null);
                if (process == null) {
                    jdbc.update("UPDATE ai_workflow_task SET due_at = NULL WHERE id = ?", taskId);
                    continue;
                }
                Long applicantId = process.getUserId() == null ? null : process.getUserId().getUserId();
                Map<String, Object> detail = new LinkedHashMap<>();
                detail.put("taskId", taskId);
                detail.put("processId", processId);
                detail.put("nodeName", nodeName);
                detail.put("action", action);
                detail.put("level", levelIndex + 1);
                boolean taskEnded = false;
                if ("escalate".equals(action)) {
                    User target = resolveUser(timeoutUser);
                    if (target != null && !target.getUserId().equals(assigneeId)) {
                        jdbc.update("UPDATE ai_workflow_task SET assignee_id = ? WHERE id = ?", target.getUserId(), taskId);
                        if (reviewedId != null) {
                            jdbc.update("UPDATE aoa_reviewed SET user_id = ? WHERE reviewed_id = ? AND status_id = 23", target.getUserId(), reviewedId);
                        } else {
                            jdbc.update("UPDATE aoa_reviewed SET user_id = ? WHERE pro_id = ? AND user_id = ? AND status_id = 23 ORDER BY reviewed_id DESC LIMIT 1",
                                    target.getUserId(), processId, assigneeId);
                        }
                        notify(applicantId, target.getUserId(), "【超时升级】" + process.getProcessName(),
                                "节点「" + nodeName + "」超时未处理，已升级由您审批");
                        log(instanceId, processId, nodeId, nodeName, "timeout",
                                "节点「" + nodeName + "」超时（第 " + (levelIndex + 1) + " 级），已升级给 " + target.getRealName(), assigneeId);
                        detail.put("escalatedTo", target.getRealName());
                    } else {
                        notify(applicantId, assigneeId, "【超时提醒】" + process.getProcessName(),
                                "节点「" + nodeName + "」已超时，请尽快处理");
                        log(instanceId, processId, nodeId, nodeName, "timeout",
                                "节点「" + nodeName + "」超时（第 " + (levelIndex + 1) + " 级），未找到升级对象，已提醒当前审批人", assigneeId);
                    }
                } else if ("approve".equals(action) || "reject".equals(action)) {
                    boolean approve = "approve".equals(action);
                    User assignee = assigneeId == null ? null : userDao.findById(assigneeId).orElse(null);
                    Reviewed reviewed = reviewedId == null ? null : reviewedDao.findById(reviewedId).orElse(null);
                    if (reviewed == null && assignee != null) {
                        reviewed = reviewedDao.findByProIdAndUserId(processId, assignee);
                    }
                    if (assignee != null && reviewed != null && reviewed.getStatusId() != null && reviewed.getStatusId() == 23L) {
                        log(instanceId, processId, nodeId, nodeName, "timeout",
                                "节点「" + nodeName + "」超时（第 " + (levelIndex + 1) + " 级），系统自动" + (approve ? "批准" : "驳回"), assigneeId);
                        Map<String, Object> decision = handleDecision(process, assignee, reviewed, approve ? "批准" : "驳回",
                                approve ? "超时自动批准" : "超时自动驳回", assigneeId);
                        if (decision == null) {
                            jdbc.update("UPDATE ai_workflow_task SET due_at = NULL WHERE id = ?", taskId);
                        }
                    } else {
                        jdbc.update("UPDATE ai_workflow_task SET due_at = NULL WHERE id = ?", taskId);
                    }
                    taskEnded = true;
                } else {
                    notify(applicantId, assigneeId, "【超时提醒】" + process.getProcessName(),
                            "节点「" + nodeName + "」已超时，请尽快处理");
                    log(instanceId, processId, nodeId, nodeName, "timeout",
                            "节点「" + nodeName + "」超时（第 " + (levelIndex + 1) + " 级），已提醒审批人", assigneeId);
                }
                if (!taskEnded) {
                    scheduleNextSlaLevel(taskId, levels, levelIndex);
                }
                processed++;
                details.add(detail);
            } catch (Exception e) {
                logger.warn("Failed to process workflow timeout task {}: {}", row.get("id"), e.getMessage());
            }
        }
        result.put("success", true);
        result.put("processed", processed);
        result.put("details", details);
        result.put("message", "已处理 " + processed + " 条超时任务");
        return result;
    }

    private void scheduleNextSlaLevel(Long taskId, JSONArray levels, int currentIndex) {
        int next = currentIndex + 1;
        if (next < levels.size()) {
            double currentHours = levels.getJSONObject(currentIndex).getDoubleValue("afterHours");
            double nextHours = levels.getJSONObject(next).getDoubleValue("afterHours");
            long gapMinutes = Math.max(1L, Math.round((nextHours - currentHours) * 60));
            jdbc.update("UPDATE ai_workflow_task SET sla_level = ?, due_at = DATE_ADD(NOW(), INTERVAL ? MINUTE) WHERE id = ?",
                    next, gapMinutes, taskId);
        } else {
            jdbc.update("UPDATE ai_workflow_task SET due_at = NULL WHERE id = ?", taskId);
        }
    }

    // ------------------------------------------------------------------
    // Version release / gray rollout
    // ------------------------------------------------------------------

    public Map<String, Object> resolveVersion(Long templateId) {
        if (templateId == null) {
            return null;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT version, workflow_json, gray_percent FROM ai_process_template_version WHERE template_id = ? AND status = 'published' ORDER BY version DESC",
                templateId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> chosen = pickVersionRow(rows, ThreadLocalRandom.current().nextInt(100));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("version", toLong(chosen.get("version")));
        out.put("workflowJson", String.valueOf(chosen.get("workflow_json")));
        out.put("grayPercent", num(chosen.get("gray_percent")));
        return out;
    }

    Map<String, Object> pickVersionRow(List<Map<String, Object>> rows, int roll) {
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        if (rows.size() == 1) {
            return rows.get(0);
        }
        Map<String, Object> latest = rows.get(0);
        int gray = (int) num(latest.get("gray_percent"));
        if (gray >= 100) {
            return latest;
        }
        if (gray <= 0) {
            return rows.get(1);
        }
        return roll < gray ? latest : rows.get(1);
    }

    public Map<String, Object> publishVersion(Long templateId, Integer grayPercent, Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, name, workflow_json, form_fields, approvers FROM ai_process_template WHERE id = ?", templateId);
        if (rows.isEmpty()) {
            result.put("success", false);
            result.put("message", "流程模板不存在");
            return result;
        }
        Map<String, Object> tpl = rows.get(0);
        String workflowJson = tpl.get("workflow_json") == null ? "" : String.valueOf(tpl.get("workflow_json")).trim();
        if (workflowJson.isEmpty() || "null".equals(workflowJson)) {
            result.put("success", false);
            result.put("message", "请先在流程设计器中设计并保存流程图");
            return result;
        }
        int gray = grayPercent == null ? 100 : Math.max(0, Math.min(100, grayPercent));
        Integer maxVersion = jdbc.queryForObject(
                "SELECT COALESCE(MAX(version), 0) FROM ai_process_template_version WHERE template_id = ?", Integer.class, templateId);
        int nextVersion = (maxVersion == null ? 0 : maxVersion) + 1;
        jdbc.update("INSERT INTO ai_process_template_version (template_id, version, workflow_json, form_fields, approvers, status, gray_percent, created_by, created_at, published_at) "
                + "VALUES (?, ?, ?, ?, ?, 'published', ?, ?, NOW(), NOW())",
                templateId, nextVersion, workflowJson, tpl.get("form_fields"), tpl.get("approvers"), gray, userId);
        result.put("success", true);
        result.put("version", nextVersion);
        result.put("grayPercent", gray);
        result.put("message", "已发布版本 v" + nextVersion + (gray >= 100 ? "（全量）" : "（灰度 " + gray + "%）"));
        return result;
    }

    public Map<String, Object> rollbackVersion(Long templateId, Integer version) {
        Map<String, Object> result = new LinkedHashMap<>();
        Integer exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_process_template_version WHERE template_id = ? AND version = ?", Integer.class, templateId, version);
        if (exists == null || exists == 0) {
            result.put("success", false);
            result.put("message", "版本不存在");
            return result;
        }
        jdbc.update("UPDATE ai_process_template_version SET status = 'archived' WHERE template_id = ?", templateId);
        jdbc.update("UPDATE ai_process_template_version SET status = 'published', gray_percent = 100 WHERE template_id = ? AND version = ?",
                templateId, version);
        result.put("success", true);
        result.put("message", "已回滚到版本 v" + version + "（全量生效）");
        return result;
    }

    public List<Map<String, Object>> listVersions(Long templateId) {
        List<Map<String, Object>> items = new ArrayList<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT v.id, v.version, v.status, v.gray_percent, v.workflow_json, v.created_by, v.created_at, v.published_at, u.real_name AS creator_name "
                        + "FROM ai_process_template_version v LEFT JOIN aoa_user u ON u.user_id = v.created_by "
                        + "WHERE v.template_id = ? ORDER BY v.version DESC", templateId);
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(row.get("id")));
            item.put("version", toLong(row.get("version")));
            item.put("status", row.get("status"));
            item.put("grayPercent", num(row.get("gray_percent")));
            item.put("creator", row.get("creator_name") == null ? "" : row.get("creator_name"));
            item.put("createdAt", fmt(row.get("created_at")));
            item.put("publishedAt", fmt(row.get("published_at")));
            int nodeCount = 0;
            int edgeCount = 0;
            try {
                JSONObject wf = JSON.parseObject(String.valueOf(row.get("workflow_json")));
                if (wf != null) {
                    nodeCount = wf.getJSONArray("nodes") == null ? 0 : wf.getJSONArray("nodes").size();
                    edgeCount = wf.getJSONArray("edges") == null ? 0 : wf.getJSONArray("edges").size();
                }
            } catch (Exception ignored) {
                // ignore malformed snapshot
            }
            item.put("nodeCount", nodeCount);
            item.put("edgeCount", edgeCount);
            items.add(item);
        }
        return items;
    }

    // ------------------------------------------------------------------
    // Field level permission matrix
    // ------------------------------------------------------------------

    public String normalizeFieldPermissions(Object raw, JSONArray fields, JSONObject workflow) {
        if (raw == null) {
            return null;
        }
        JSONObject input;
        try {
            if (raw instanceof String) {
                String text = String.valueOf(raw).trim();
                if (text.isEmpty() || "null".equals(text)) {
                    return null;
                }
                input = JSON.parseObject(text);
            } else {
                input = JSON.parseObject(JSON.toJSONString(raw));
            }
        } catch (Exception e) {
            return null;
        }
        if (input == null) {
            return null;
        }
        Set<String> fieldKeys = new HashSet<>();
        if (fields != null) {
            for (int i = 0; i < fields.size(); i++) {
                JSONObject field = fields.getJSONObject(i);
                if (field != null && field.getString("key") != null) {
                    fieldKeys.add(field.getString("key"));
                }
            }
        }
        Set<String> nodeIds = new HashSet<>();
        if (workflow != null && workflow.getJSONArray("nodes") != null) {
            JSONArray nodes = workflow.getJSONArray("nodes");
            for (int i = 0; i < nodes.size(); i++) {
                JSONObject node = nodes.getJSONObject(i);
                String type = node.getString("type");
                if ("approve".equals(type) || "joint".equals(type)) {
                    nodeIds.add(node.getString("id"));
                }
            }
        }
        JSONObject out = new JSONObject(true);
        for (String scope : input.keySet()) {
            if (!"submit".equals(scope)) {
                if (!scope.startsWith("node:") || !nodeIds.contains(scope.substring(5))) {
                    continue;
                }
            }
            JSONObject perms = input.getJSONObject(scope);
            if (perms == null) {
                continue;
            }
            JSONObject clean = new JSONObject(true);
            for (String key : perms.keySet()) {
                if (!fieldKeys.contains(key)) {
                    continue;
                }
                String value = trim(perms.getString(key));
                if (FIELD_PERMISSIONS.contains(value)) {
                    clean.put(key, value);
                }
            }
            if (!clean.isEmpty()) {
                out.put(scope, clean);
            }
        }
        return out.isEmpty() ? null : out.toJSONString();
    }

    public Map<String, Object> formData(Long processId, Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> processes = jdbc.queryForList(
                "SELECT process_id, process_user_id, process_name, type_name FROM aoa_process_list WHERE process_id = ?", processId);
        if (processes.isEmpty()) {
            result.put("success", false);
            result.put("message", "流程申请不存在");
            return result;
        }
        Map<String, Object> process = processes.get(0);
        Long applicantId = toLong(process.get("process_user_id"));
        Long templateId = null;
        List<Map<String, Object>> formRows = jdbc.queryForList(
                "SELECT template_id, values_json FROM ai_process_form_data WHERE process_id = ? ORDER BY id DESC LIMIT 1", processId);
        if (!formRows.isEmpty()) {
            templateId = toLong(formRows.get(0).get("template_id"));
        }
        if (templateId == null) {
            List<Map<String, Object>> instRows = jdbc.queryForList(
                    "SELECT template_id FROM ai_workflow_instance WHERE process_id = ? AND parent_instance_id IS NULL ORDER BY id DESC LIMIT 1", processId);
            if (!instRows.isEmpty()) {
                templateId = toLong(instRows.get(0).get("template_id"));
            }
        }
        JSONArray fields = new JSONArray();
        JSONObject permissions = null;
        if (templateId != null) {
            List<Map<String, Object>> tplRows = jdbc.queryForList(
                    "SELECT form_fields, field_permissions_json FROM ai_process_template WHERE id = ?", templateId);
            if (!tplRows.isEmpty()) {
                fields = parseArray(tplRows.get(0).get("form_fields"));
                permissions = parseObject(tplRows.get(0).get("field_permissions_json"));
            }
        }
        Map<String, Object> values = new LinkedHashMap<>();
        if (!formRows.isEmpty() && formRows.get(0).get("values_json") != null) {
            JSONObject parsed = parseObject(formRows.get(0).get("values_json"));
            if (parsed != null) {
                for (String key : parsed.keySet()) {
                    values.put(key, parsed.get(key));
                }
            }
        }
        String scope = "view";
        Long taskInstanceId = null;
        String taskNodeId = null;
        String taskNodeName = null;
        List<Map<String, Object>> tasks = jdbc.queryForList(
                "SELECT t.instance_id, t.node_id, t.node_name FROM ai_workflow_task t JOIN ai_workflow_instance i ON i.id = t.instance_id "
                        + "WHERE t.process_id = ? AND t.assignee_id = ? AND t.status = 'pending' AND i.status = 'running' ORDER BY t.id LIMIT 1",
                processId, userId);
        if (!tasks.isEmpty()) {
            taskInstanceId = toLong(tasks.get(0).get("instance_id"));
            taskNodeId = String.valueOf(tasks.get(0).get("node_id"));
            taskNodeName = tasks.get(0).get("node_name") == null ? "" : String.valueOf(tasks.get(0).get("node_name"));
            scope = "node:" + taskNodeId;
        } else if (applicantId != null && applicantId.equals(userId)) {
            scope = "submit";
        }
        JSONObject scopePerms = permissions == null ? null : permissions.getJSONObject(scope);
        List<Map<String, Object>> fieldItems = new ArrayList<>();
        for (int i = 0; i < fields.size(); i++) {
            JSONObject field = fields.getJSONObject(i);
            if (field == null) {
                continue;
            }
            String key = field.getString("key");
            boolean required = Boolean.TRUE.equals(field.getBoolean("required"));
            String permission = scopePerms == null ? null : scopePerms.getString(key);
            if (permission == null) {
                if ("submit".equals(scope)) {
                    permission = required ? "required" : "editable";
                } else {
                    permission = "readonly";
                }
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", key);
            item.put("label", field.getString("label"));
            item.put("type", field.getString("type") == null ? "text" : field.getString("type"));
            item.put("options", field.getString("options") == null ? "" : field.getString("options"));
            item.put("required", required);
            item.put("value", values.get(key) == null ? "" : String.valueOf(values.get(key)));
            item.put("permission", permission);
            fieldItems.add(item);
        }
        result.put("success", true);
        result.put("processId", processId);
        result.put("scope", scope);
        result.put("nodeId", taskNodeId);
        result.put("nodeName", taskNodeName == null ? "" : taskNodeName);
        result.put("instanceId", taskInstanceId);
        result.put("fields", fieldItems);
        result.put("values", values);
        return result;
    }

    public Map<String, Object> saveFormData(Long processId, Long userId, Map<String, Object> values) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> tasks = jdbc.queryForList(
                "SELECT t.instance_id, t.node_id, t.node_name FROM ai_workflow_task t JOIN ai_workflow_instance i ON i.id = t.instance_id "
                        + "WHERE t.process_id = ? AND t.assignee_id = ? AND t.status = 'pending' AND i.status = 'running' ORDER BY t.id LIMIT 1",
                processId, userId);
        if (tasks.isEmpty()) {
            result.put("success", false);
            result.put("message", "当前没有可编辑表单的待办节点");
            return result;
        }
        Long instanceId = toLong(tasks.get(0).get("instance_id"));
        String nodeId = String.valueOf(tasks.get(0).get("node_id"));
        String nodeName = tasks.get(0).get("node_name") == null ? "" : String.valueOf(tasks.get(0).get("node_name"));
        List<Map<String, Object>> formRows = jdbc.queryForList(
                "SELECT id, template_id, values_json FROM ai_process_form_data WHERE process_id = ? ORDER BY id DESC LIMIT 1", processId);
        if (formRows.isEmpty()) {
            result.put("success", false);
            result.put("message", "该流程没有表单数据");
            return result;
        }
        Long formId = toLong(formRows.get(0).get("id"));
        Long templateId = toLong(formRows.get(0).get("template_id"));
        JSONObject current = parseObject(formRows.get(0).get("values_json"));
        if (current == null) {
            current = new JSONObject(true);
        }
        JSONArray fields = new JSONArray();
        JSONObject permissions = null;
        if (templateId != null) {
            List<Map<String, Object>> tplRows = jdbc.queryForList(
                    "SELECT form_fields, field_permissions_json FROM ai_process_template WHERE id = ?", templateId);
            if (!tplRows.isEmpty()) {
                fields = parseArray(tplRows.get(0).get("form_fields"));
                permissions = parseObject(tplRows.get(0).get("field_permissions_json"));
            }
        }
        JSONObject scopePerms = permissions == null ? null : permissions.getJSONObject("node:" + nodeId);
        List<String> changed = new ArrayList<>();
        for (int i = 0; i < fields.size(); i++) {
            JSONObject field = fields.getJSONObject(i);
            if (field == null) {
                continue;
            }
            String key = field.getString("key");
            String permission = scopePerms == null ? null : scopePerms.getString(key);
            if (permission == null) {
                permission = "readonly";
            }
            if ("hidden".equals(permission) || "readonly".equals(permission)) {
                continue;
            }
            if (values == null || !values.containsKey(key)) {
                if ("required".equals(permission)) {
                    result.put("success", false);
                    result.put("message", "请填写必填项：" + field.getString("label"));
                    return result;
                }
                continue;
            }
            String value = values.get(key) == null ? "" : String.valueOf(values.get(key)).trim();
            if ("required".equals(permission) && value.isEmpty()) {
                result.put("success", false);
                result.put("message", "请填写必填项：" + field.getString("label"));
                return result;
            }
            String old = current.getString(key);
            if (old == null || !old.equals(value)) {
                changed.add(field.getString("label"));
            }
            current.put(key, value);
        }
        jdbc.update("UPDATE ai_process_form_data SET values_json = ? WHERE id = ?", current.toJSONString(), formId);
        if (!changed.isEmpty()) {
            log(instanceId, processId, nodeId, nodeName, "form_edit", "审批人修改了表单字段：" + String.join("、", changed), userId);
        }
        result.put("success", true);
        result.put("message", changed.isEmpty() ? "表单未发生变化" : "已保存表单修改：" + String.join("、", changed));
        result.put("values", current);
        return result;
    }

    // ------------------------------------------------------------------
    // Simulation & replay
    // ------------------------------------------------------------------

    private static class SimContext {
        JSONObject wf;
        Map<String, Object> ctx;
        Map<String, String> decisions;
        List<Map<String, Object>> steps = new ArrayList<>();
        Set<String> approvers = new LinkedHashSet<>();
        Set<String> active = new LinkedHashSet<>();
        Map<String, Set<String>> joinArrivals = new HashMap<>();
        boolean rejected;
        int stepsCount;
        int depth;
    }

    public Map<String, Object> simulate(String workflowJson, Map<String, Object> values, Map<String, String> decisions) {
        Map<String, Object> result = new LinkedHashMap<>();
        JSONObject wf;
        try {
            wf = JSON.parseObject(workflowJson);
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "流程图 JSON 格式错误");
            return result;
        }
        if (wf == null || wf.getJSONArray("nodes") == null) {
            result.put("success", false);
            result.put("message", "流程图不存在");
            return result;
        }
        JSONObject start = findNodeByType(wf, "start");
        if (start == null) {
            result.put("success", false);
            result.put("message", "流程图缺少开始节点");
            return result;
        }
        SimContext sc = new SimContext();
        sc.wf = wf;
        sc.ctx = new LinkedHashMap<>();
        if (values != null) {
            sc.ctx.putAll(values);
        }
        sc.ctx.putIfAbsent("title", values == null || values.get("title") == null ? "模拟申请" : values.get("title"));
        sc.ctx.putIfAbsent("type", values == null || values.get("type") == null ? "模拟流程" : values.get("type"));
        sc.ctx.putIfAbsent("applicant", values == null || values.get("applicant") == null ? "模拟申请人" : values.get("applicant"));
        Double amount = firstNumber(values, "amount", "金额", "total", "money");
        if (amount != null) {
            sc.ctx.put("amount", amount);
        }
        Double days = firstNumber(values, "days", "天数", "leave_days");
        if (days != null) {
            sc.ctx.put("days", days);
        }
        sc.decisions = decisions == null ? new HashMap<>() : decisions;
        simAdvance(sc, start.getString("id"), null, 0);
        boolean approved = !sc.rejected && sc.active.isEmpty();
        result.put("success", true);
        result.put("approved", approved);
        result.put("rejected", sc.rejected);
        result.put("steps", sc.steps);
        result.put("approvers", new ArrayList<>(sc.approvers));
        result.put("message", sc.rejected ? "模拟结果：流程被驳回" : (approved ? "模拟结果：流程通过" : "模拟结果：流程在节点等待处理"));
        return result;
    }

    private void simAdvance(SimContext sc, String nodeId, String edgeKey, int depth) {
        String current = nodeId;
        String incoming = edgeKey;
        for (int step = 0; step < 120; step++) {
            if (sc.stepsCount++ > 500) {
                return;
            }
            JSONObject node = findNode(sc.wf, current);
            if (node == null) {
                return;
            }
            String type = node.getString("type");
            String id = node.getString("id");
            String name = node.getString("name");
            if ("start".equals(type)) {
                simFollow(sc, id, depth);
                return;
            }
            if ("approve".equals(type) || "joint".equals(type)) {
                JSONArray approvers = node.getJSONArray("approvers");
                List<String> names = new ArrayList<>();
                if (approvers != null) {
                    for (int i = 0; i < approvers.size(); i++) {
                        names.add(approvers.getString(i));
                        sc.approvers.add(approvers.getString(i));
                    }
                }
                String decision = sc.decisions.getOrDefault(id, "批准");
                boolean reject = "驳回".equals(decision);
                Map<String, Object> stepItem = new LinkedHashMap<>();
                stepItem.put("nodeId", id);
                stepItem.put("nodeName", name);
                stepItem.put("type", type);
                stepItem.put("action", reject ? "reject" : "approve");
                String simLabel = "joint".equals(type)
                        ? ("seq".equals(node.getString("mode")) ? "依次审批" : "会审")
                        : "审批";
                stepItem.put("detail", simLabel + "：" + String.join("、", names) + " · " + decision);
                sc.steps.add(stepItem);
                if (reject) {
                    sc.rejected = true;
                    return;
                }
                simFollow(sc, id, depth);
                return;
            }
            if ("condition".equals(type)) {
                String target = null;
                String matched = null;
                String expression = node.getString("expression");
                if (expression != null && !expression.trim().isEmpty()) {
                    boolean exprHit = false;
                    try {
                        exprHit = evaluateExpression(expression, sc.ctx);
                    } catch (Exception ignored) {
                        exprHit = false;
                    }
                    if (exprHit) {
                        target = node.getString("expressionTarget");
                        matched = "命中表达式 " + expression;
                    }
                }
                JSONArray conditions = node.getJSONArray("conditions");
                if ((target == null || target.isEmpty()) && conditions != null) {
                    for (int i = 0; i < conditions.size(); i++) {
                        JSONObject cond = conditions.getJSONObject(i);
                        Object actual = sc.ctx.get(cond.getString("field"));
                        if (evaluateCondition(actual, cond.getString("operator"), cond.getString("value"))) {
                            target = cond.getString("target");
                            matched = "命中条件 " + cond.getString("field") + " " + cond.getString("operator") + " " + cond.getString("value");
                            break;
                        }
                    }
                }
                if (target == null || target.isEmpty()) {
                    target = node.getString("defaultTarget");
                    matched = "未命中条件，走默认分支";
                }
                JSONObject targetNode = findNode(sc.wf, target);
                Map<String, Object> stepItem = new LinkedHashMap<>();
                stepItem.put("nodeId", id);
                stepItem.put("nodeName", name);
                stepItem.put("type", type);
                stepItem.put("action", "condition");
                stepItem.put("detail", "条件分支「" + name + "」：" + matched + " → " + (targetNode == null ? "结束" : targetNode.getString("name")));
                sc.steps.add(stepItem);
                if (target == null || target.isEmpty() || targetNode == null) {
                    return;
                }
                String key = edgeIdBetween(sc.wf, id, target);
                if (key == null) {
                    key = "cond:" + id + ":" + target;
                }
                current = target;
                incoming = key;
                continue;
            }
            if ("auto".equals(type)) {
                String expression = node.getString("expression");
                boolean hit = true;
                if (expression != null && !expression.trim().isEmpty()) {
                    try {
                        hit = evaluateExpression(expression, sc.ctx);
                    } catch (Exception ignored) {
                        hit = false;
                    }
                }
                String autoAction = "reject".equals(node.getString("autoAction")) ? "reject" : "approve";
                Map<String, Object> stepItem = new LinkedHashMap<>();
                stepItem.put("nodeId", id);
                stepItem.put("nodeName", name);
                stepItem.put("type", type);
                stepItem.put("action", "auto");
                if (!hit) {
                    stepItem.put("detail", "自动审批节点「" + name + "」未命中条件表达式，继续流转");
                    sc.steps.add(stepItem);
                    simFollow(sc, id, depth);
                    return;
                }
                if ("reject".equals(autoAction)) {
                    stepItem.put("detail", "自动审批节点「" + name + "」命中规则，自动驳回");
                    sc.steps.add(stepItem);
                    sc.rejected = true;
                    return;
                }
                stepItem.put("detail", "自动审批节点「" + name + "」命中规则，自动通过");
                sc.steps.add(stepItem);
                simFollow(sc, id, depth);
                return;
            }
            if ("timer".equals(type)) {
                double delayHours = node.getDoubleValue("delayHours");
                if (delayHours <= 0) {
                    delayHours = 1;
                }
                Map<String, Object> stepItem = new LinkedHashMap<>();
                stepItem.put("nodeId", id);
                stepItem.put("nodeName", name);
                stepItem.put("type", type);
                stepItem.put("action", "timer");
                stepItem.put("detail", "等待 " + formatHours(delayHours) + " 小时（模拟视为已到期）");
                sc.steps.add(stepItem);
                simFollow(sc, id, depth);
                return;
            }
            if ("message".equals(type) || "cc".equals(type)) {
                String content = node.getString("content") == null ? "" : node.getString("content");
                for (Map.Entry<String, Object> entry : sc.ctx.entrySet()) {
                    if (entry.getValue() != null) {
                        content = content.replace("{" + entry.getKey() + "}", String.valueOf(entry.getValue()));
                    }
                }
                content = content.replace("{node}", name);
                JSONArray recipients = node.getJSONArray("recipients");
                List<String> to = new ArrayList<>();
                if (recipients != null) {
                    for (int i = 0; i < recipients.size(); i++) {
                        to.add(recipients.getString(i));
                    }
                }
                Map<String, Object> stepItem = new LinkedHashMap<>();
                stepItem.put("nodeId", id);
                stepItem.put("nodeName", name);
                stepItem.put("type", type);
                stepItem.put("action", "cc".equals(type) ? "cc" : "message");
                stepItem.put("detail", ("cc".equals(type) ? "抄送" : "发送消息") + "给 " + String.join("、", to) + "：" + content);
                sc.steps.add(stepItem);
                simFollow(sc, id, depth);
                return;
            }
            if ("parallel".equals(type)) {
                List<JSONObject> edges = outgoingEdges(sc.wf, id);
                Map<String, Object> stepItem = new LinkedHashMap<>();
                stepItem.put("nodeId", id);
                stepItem.put("nodeName", name);
                stepItem.put("type", type);
                stepItem.put("action", "fork");
                stepItem.put("detail", "并行网关「" + name + "」：同时进入 " + edges.size() + " 条分支");
                sc.steps.add(stepItem);
                for (JSONObject edge : edges) {
                    simAdvance(sc, edge.getString("target"), edge.getString("id"), depth);
                }
                return;
            }
            if ("join".equals(type)) {
                String branchKey = incoming == null ? ("join:" + id) : incoming;
                Set<String> arrivals = sc.joinArrivals.computeIfAbsent(id, k -> new LinkedHashSet<>());
                arrivals.add(branchKey);
                Set<String> required = incomingBranchKeys(sc.wf, id);
                Map<String, Object> stepItem = new LinkedHashMap<>();
                stepItem.put("nodeId", id);
                stepItem.put("nodeName", name);
                stepItem.put("type", type);
                stepItem.put("action", "join");
                stepItem.put("detail", "汇聚网关「" + name + "」已到达 " + arrivals.size() + "/" + required.size() + " 条分支");
                sc.steps.add(stepItem);
                if (arrivals.size() < required.size()) {
                    sc.active.add(id);
                    return;
                }
                sc.active.remove(id);
                simFollow(sc, id, depth);
                return;
            }
            if ("subprocess".equals(type)) {
                Long templateId = node.getLong("templateId");
                Map<String, Object> stepItem = new LinkedHashMap<>();
                stepItem.put("nodeId", id);
                stepItem.put("nodeName", name);
                stepItem.put("type", type);
                stepItem.put("action", "subprocess");
                String childWorkflow = null;
                Map<String, Object> resolved = templateId == null ? null : resolveVersion(templateId);
                if (resolved != null) {
                    childWorkflow = (String) resolved.get("workflowJson");
                }
                if (childWorkflow == null || childWorkflow.trim().isEmpty()) {
                    List<Map<String, Object>> rows = jdbc.queryForList("SELECT workflow_json FROM ai_process_template WHERE id = ?", templateId);
                    if (!rows.isEmpty() && rows.get(0).get("workflow_json") != null) {
                        childWorkflow = String.valueOf(rows.get(0).get("workflow_json"));
                    }
                }
                if (depth >= MAX_SUBPROCESS_DEPTH || childWorkflow == null || childWorkflow.trim().isEmpty()) {
                    stepItem.put("detail", "子流程「" + name + "」未配置或层级超限，自动通过");
                    sc.steps.add(stepItem);
                    simFollow(sc, id, depth);
                    return;
                }
                JSONObject childWf = JSON.parseObject(childWorkflow);
                JSONObject childStart = findNodeByType(childWf, "start");
                stepItem.put("detail", "进入子流程「" + name + "」（模板 #" + templateId + "）");
                sc.steps.add(stepItem);
                if (childStart == null) {
                    simFollow(sc, id, depth);
                    return;
                }
                SimContext child = new SimContext();
                child.wf = childWf;
                child.ctx = sc.ctx;
                child.decisions = sc.decisions;
                child.depth = depth + 1;
                simAdvance(child, childStart.getString("id"), null, depth + 1);
                sc.steps.addAll(child.steps);
                sc.approvers.addAll(child.approvers);
                if (child.rejected) {
                    sc.rejected = true;
                    return;
                }
                simFollow(sc, id, depth);
                return;
            }
            if ("signal".equals(type)) {
                String signalName = node.getString("signalName") == null ? "" : node.getString("signalName");
                Map<String, Object> stepItem = new LinkedHashMap<>();
                stepItem.put("nodeId", id);
                stepItem.put("nodeName", name);
                stepItem.put("type", type);
                stepItem.put("action", "signal");
                stepItem.put("detail", "等待信号「" + signalName + "」（模拟视为已收到）");
                sc.steps.add(stepItem);
                simFollow(sc, id, depth);
                return;
            }
            if ("end".equals(type)) {
                Map<String, Object> stepItem = new LinkedHashMap<>();
                stepItem.put("nodeId", id);
                stepItem.put("nodeName", name);
                stepItem.put("type", type);
                stepItem.put("action", "end");
                stepItem.put("detail", "到达结束节点「" + name + "」");
                sc.steps.add(stepItem);
                return;
            }
            return;
        }
    }

    private void simFollow(SimContext sc, String nodeId, int depth) {
        List<JSONObject> edges = outgoingEdges(sc.wf, nodeId);
        for (JSONObject edge : edges) {
            simAdvance(sc, edge.getString("target"), edge.getString("id"), depth);
        }
    }

    public Map<String, Object> replay(Long processId) {
        Map<String, Object> detail = detail(processId);
        if (detail == null) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", false);
            result.put("message", "该流程未使用可视化工作流");
            return result;
        }
        List<Map<String, Object>> instances = jdbc.queryForList(
                "SELECT id, workflow_json FROM ai_workflow_instance WHERE process_id = ? AND parent_instance_id IS NULL ORDER BY id DESC LIMIT 1", processId);
        JSONObject wf = instances.isEmpty() ? null : JSON.parseObject(String.valueOf(instances.get(0).get("workflow_json")));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("instance", detail.get("instance"));
        result.put("workflow", wf == null ? null : wf);
        result.put("steps", detail.get("logs"));
        result.put("nodes", detail.get("nodes"));
        return result;
    }

    // ------------------------------------------------------------------
    // Instance monitoring
    // ------------------------------------------------------------------

    public Map<String, Object> monitor(String status, Long templateId, String keyword, Integer limit) {
        int lim = limit == null || limit <= 0 ? 50 : Math.min(limit, 200);
        StringBuilder sql = new StringBuilder(
                "SELECT i.id, i.process_id, i.template_id, i.template_version, i.status, i.current_node_ids, i.workflow_json, i.created_at, i.finished_at, "
                        + "p.process_name, p.type_name, u.real_name AS applicant, t.name AS template_name, "
                        + "(SELECT COUNT(*) FROM ai_workflow_task k WHERE k.instance_id = i.id AND k.status = 'pending' AND k.node_type <> 'timer') AS pending_tasks, "
                        + "(SELECT COUNT(*) FROM ai_workflow_task k WHERE k.instance_id = i.id AND k.status = 'pending' AND k.node_type <> 'timer' AND k.due_at IS NOT NULL AND k.due_at <= NOW()) AS overdue_tasks "
                        + "FROM ai_workflow_instance i LEFT JOIN aoa_process_list p ON p.process_id = i.process_id "
                        + "LEFT JOIN aoa_user u ON u.user_id = p.process_user_id LEFT JOIN ai_process_template t ON t.id = i.template_id "
                        + "WHERE i.parent_instance_id IS NULL");
        List<Object> args = new ArrayList<>();
        if (status != null && !status.trim().isEmpty()) {
            sql.append(" AND i.status = ?");
            args.add(status.trim());
        }
        if (templateId != null) {
            sql.append(" AND i.template_id = ?");
            args.add(templateId);
        }
        if (keyword != null && !keyword.trim().isEmpty()) {
            sql.append(" AND (p.process_name LIKE ? OR p.type_name LIKE ? OR u.real_name LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
        }
        sql.append(" ORDER BY i.id DESC LIMIT ?");
        args.add(lim);
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("instanceId", toLong(row.get("id")));
            item.put("processId", toLong(row.get("process_id")));
            item.put("templateId", toLong(row.get("template_id")));
            item.put("templateVersion", toLong(row.get("template_version")));
            item.put("templateName", row.get("template_name") == null ? "" : row.get("template_name"));
            item.put("title", row.get("process_name") == null ? "" : row.get("process_name"));
            item.put("type", row.get("type_name") == null ? "" : row.get("type_name"));
            item.put("applicant", row.get("applicant") == null ? "" : row.get("applicant"));
            item.put("status", row.get("status"));
            item.put("currentNodes", currentNodesLabel(row.get("workflow_json"), row.get("current_node_ids")));
            item.put("pendingTasks", num(row.get("pending_tasks")));
            item.put("overdueTasks", num(row.get("overdue_tasks")));
            item.put("createdAt", fmt(row.get("created_at")));
            item.put("finishedAt", fmt(row.get("finished_at")));
            item.put("durationMinutes", durationMinutes(row.get("created_at"), row.get("finished_at")));
            items.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("instances", items);
        result.put("stats", monitorStats());
        return result;
    }

    public Map<String, Object> monitorStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        Map<String, Object> counts = jdbc.queryForMap(
                "SELECT COUNT(*) AS total, COALESCE(SUM(status = 'running'), 0) AS running, COALESCE(SUM(status = 'approved'), 0) AS approved, "
                        + "COALESCE(SUM(status = 'rejected'), 0) AS rejected, COALESCE(SUM(status = 'cancelled'), 0) AS cancelled "
                        + "FROM ai_workflow_instance WHERE parent_instance_id IS NULL");
        stats.put("total", num(counts.get("total")));
        stats.put("running", num(counts.get("running")));
        stats.put("approved", num(counts.get("approved")));
        stats.put("rejected", num(counts.get("rejected")));
        stats.put("cancelled", num(counts.get("cancelled")));
        Long pending = jdbc.queryForObject("SELECT COUNT(*) FROM ai_workflow_task WHERE status = 'pending' AND node_type <> 'timer'", Long.class);
        Long overdue = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_workflow_task WHERE status = 'pending' AND node_type <> 'timer' AND due_at IS NOT NULL AND due_at <= NOW()", Long.class);
        stats.put("pendingTasks", pending == null ? 0 : pending);
        stats.put("overdueTasks", overdue == null ? 0 : overdue);
        Double avg = jdbc.queryForObject(
                "SELECT COALESCE(AVG(TIMESTAMPDIFF(MINUTE, created_at, finished_at)), 0) FROM ai_workflow_instance WHERE parent_instance_id IS NULL AND finished_at IS NOT NULL",
                Double.class);
        stats.put("avgDurationMinutes", avg == null ? 0 : Math.round(avg));
        List<Map<String, Object>> byTemplate = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT i.template_id, COALESCE(t.name, '未知模板') AS template_name, COUNT(*) AS total, "
                        + "COALESCE(SUM(i.status = 'running'), 0) AS running, "
                        + "COALESCE(AVG(CASE WHEN i.finished_at IS NOT NULL THEN TIMESTAMPDIFF(MINUTE, i.created_at, i.finished_at) END), 0) AS avg_minutes "
                        + "FROM ai_workflow_instance i LEFT JOIN ai_process_template t ON t.id = i.template_id "
                        + "WHERE i.parent_instance_id IS NULL GROUP BY i.template_id, t.name ORDER BY total DESC LIMIT 10")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("templateId", toLong(row.get("template_id")));
            item.put("templateName", row.get("template_name"));
            item.put("total", num(row.get("total")));
            item.put("running", num(row.get("running")));
            item.put("avgMinutes", Math.round(num(row.get("avg_minutes"))));
            byTemplate.add(item);
        }
        stats.put("byTemplate", byTemplate);
        List<Map<String, Object>> bottlenecks = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT node_name, COUNT(*) AS pending, COALESCE(SUM(due_at IS NOT NULL AND due_at <= NOW()), 0) AS overdue "
                        + "FROM ai_workflow_task WHERE status = 'pending' AND node_type <> 'timer' GROUP BY node_name ORDER BY pending DESC LIMIT 8")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("nodeName", row.get("node_name"));
            item.put("pending", num(row.get("pending")));
            item.put("overdue", num(row.get("overdue")));
            bottlenecks.add(item);
        }
        stats.put("bottlenecks", bottlenecks);
        return stats;
    }

    public Map<String, Object> urgeOverdue() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT t.id, t.instance_id, t.process_id, t.node_id, t.node_name, t.assignee_id, p.process_name, p.type_name, p.process_user_id "
                        + "FROM ai_workflow_task t JOIN ai_workflow_instance i ON i.id = t.instance_id "
                        + "LEFT JOIN aoa_process_list p ON p.process_id = t.process_id "
                        + "WHERE t.status = 'pending' AND t.node_type <> 'timer' AND t.due_at IS NOT NULL AND t.due_at <= NOW() AND i.status = 'running' ORDER BY t.id");
        int urged = 0;
        for (Map<String, Object> row : rows) {
            try {
                Long taskId = toLong(row.get("id"));
                Long instanceId = toLong(row.get("instance_id"));
                Long processId = toLong(row.get("process_id"));
                String nodeId = String.valueOf(row.get("node_id"));
                String nodeName = row.get("node_name") == null ? "" : String.valueOf(row.get("node_name"));
                Long assigneeId = toLong(row.get("assignee_id"));
                Long applicantId = toLong(row.get("process_user_id"));
                String title = row.get("process_name") == null ? "流程申请" : String.valueOf(row.get("process_name"));
                notify(applicantId, assigneeId, "【超时催办】" + title, "节点「" + nodeName + "」已超时，请尽快处理");
                jdbc.update("UPDATE ai_workflow_task SET due_at = DATE_ADD(NOW(), INTERVAL 1 HOUR) WHERE id = ?", taskId);
                log(instanceId, processId, nodeId, nodeName, "urge", "超时催办：已提醒审批人处理节点「" + nodeName + "」", applicantId);
                urged++;
            } catch (Exception e) {
                logger.warn("Failed to urge overdue task {}: {}", row.get("id"), e.getMessage());
            }
        }
        result.put("success", true);
        result.put("urged", urged);
        result.put("message", urged == 0 ? "当前没有超时任务" : "已催办 " + urged + " 条超时任务");
        return result;
    }

    private String currentNodesLabel(Object workflowJson, Object currentNodeIds) {
        if (currentNodeIds == null || String.valueOf(currentNodeIds).trim().isEmpty()) {
            return "";
        }
        try {
            JSONObject wf = JSON.parseObject(String.valueOf(workflowJson));
            Set<String> active = parseActive(currentNodeIds);
            return activeNames(wf, active);
        } catch (Exception e) {
            return String.valueOf(currentNodeIds);
        }
    }

    private long durationMinutes(Object createdAt, Object finishedAt) {
        if (createdAt == null) {
            return 0;
        }
        try {
            LocalDateTime start = toLocalDateTime(createdAt);
            LocalDateTime end = finishedAt == null ? LocalDateTime.now() : toLocalDateTime(finishedAt);
            if (start == null || end == null) {
                return 0;
            }
            long minutes = java.time.Duration.between(start, end).toMinutes();
            return Math.max(0, minutes);
        } catch (Exception e) {
            return 0;
        }
    }

    private LocalDateTime toLocalDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) value).toLocalDateTime();
        }
        if (value instanceof LocalDateTime) {
            return (LocalDateTime) value;
        }
        if (value instanceof java.util.Date) {
            return new java.sql.Timestamp(((java.util.Date) value).getTime()).toLocalDateTime();
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Expression evaluation
    // ------------------------------------------------------------------

    public boolean evaluateExpression(String expression, Map<String, Object> ctx) {
        if (expression == null || expression.trim().isEmpty()) {
            return false;
        }
        ExprParser parser = new ExprParser(expression, ctx == null ? new HashMap<>() : ctx);
        Object value = parser.parse();
        return truthy(value);
    }

    private static boolean truthy(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue() != 0;
        }
        String text = String.valueOf(value).trim();
        return !text.isEmpty() && !"false".equalsIgnoreCase(text) && !"0".equals(text);
    }

    private static class ExprParser {
        private final String src;
        private final Map<String, Object> ctx;
        private int pos;

        ExprParser(String src, Map<String, Object> ctx) {
            this.src = src;
            this.ctx = ctx;
        }

        Object parse() {
            Object value = parseOr();
            skipWs();
            if (pos < src.length()) {
                throw new IllegalArgumentException("无法解析位置 " + pos + " 附近的字符");
            }
            return value;
        }

        private void skipWs() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
                pos++;
            }
        }

        private boolean match(String token) {
            skipWs();
            if (src.startsWith(token, pos)) {
                pos += token.length();
                return true;
            }
            return false;
        }

        private Object parseOr() {
            Object left = parseAnd();
            while (match("||")) {
                Object right = parseAnd();
                left = truthy(left) || truthy(right);
            }
            return left;
        }

        private Object parseAnd() {
            Object left = parseNot();
            while (match("&&")) {
                Object right = parseNot();
                left = truthy(left) && truthy(right);
            }
            return left;
        }

        private Object parseNot() {
            skipWs();
            if (pos < src.length() && src.charAt(pos) == '!' && !src.startsWith("!=", pos)) {
                pos++;
                return !truthy(parseNot());
            }
            return parseComparison();
        }

        private Object parseComparison() {
            Object left = parsePrimary();
            skipWs();
            String[] ops = {">=", "<=", "==", "!=", ">", "<"};
            for (String op : ops) {
                if (src.startsWith(op, pos)) {
                    pos += op.length();
                    Object right = parsePrimary();
                    return compare(left, op, right);
                }
            }
            return left;
        }

        private Object parsePrimary() {
            skipWs();
            if (pos >= src.length()) {
                throw new IllegalArgumentException("表达式不完整");
            }
            char c = src.charAt(pos);
            if (c == '(') {
                pos++;
                Object value = parseOr();
                skipWs();
                if (pos >= src.length() || src.charAt(pos) != ')') {
                    throw new IllegalArgumentException("缺少右括号");
                }
                pos++;
                return value;
            }
            if (c == '\'' || c == '"') {
                char quote = c;
                pos++;
                StringBuilder sb = new StringBuilder();
                while (pos < src.length() && src.charAt(pos) != quote) {
                    sb.append(src.charAt(pos++));
                }
                if (pos >= src.length()) {
                    throw new IllegalArgumentException("字符串未闭合");
                }
                pos++;
                return sb.toString();
            }
            if (Character.isDigit(c) || (c == '-' && pos + 1 < src.length() && Character.isDigit(src.charAt(pos + 1)))) {
                int start = pos;
                if (c == '-') {
                    pos++;
                }
                while (pos < src.length() && (Character.isDigit(src.charAt(pos)) || src.charAt(pos) == '.')) {
                    pos++;
                }
                return Double.parseDouble(src.substring(start, pos));
            }
            if (Character.isLetter(c) || c == '_') {
                int start = pos;
                while (pos < src.length() && (Character.isLetterOrDigit(src.charAt(pos)) || src.charAt(pos) == '_' || src.charAt(pos) == '.')) {
                    pos++;
                }
                String name = src.substring(start, pos);
                skipWs();
                if (pos < src.length() && src.charAt(pos) == '(') {
                    pos++;
                    List<Object> args = new ArrayList<>();
                    skipWs();
                    if (pos < src.length() && src.charAt(pos) != ')') {
                        args.add(parseOr());
                        while (match(",")) {
                            args.add(parseOr());
                        }
                    }
                    skipWs();
                    if (pos >= src.length() || src.charAt(pos) != ')') {
                        throw new IllegalArgumentException("函数缺少右括号");
                    }
                    pos++;
                    return callFunction(name, args);
                }
                if ("true".equalsIgnoreCase(name)) {
                    return true;
                }
                if ("false".equalsIgnoreCase(name)) {
                    return false;
                }
                if ("null".equalsIgnoreCase(name)) {
                    return null;
                }
                return ctx.get(name);
            }
            throw new IllegalArgumentException("无法识别的字符 '" + c + "'");
        }

        private Object callFunction(String name, List<Object> args) {
            if ("contains".equals(name) && args.size() == 2) {
                return args.get(0) != null && args.get(1) != null && String.valueOf(args.get(0)).contains(String.valueOf(args.get(1)));
            }
            if ("startsWith".equals(name) && args.size() == 2) {
                return args.get(0) != null && args.get(1) != null && String.valueOf(args.get(0)).startsWith(String.valueOf(args.get(1)));
            }
            if ("endsWith".equals(name) && args.size() == 2) {
                return args.get(0) != null && args.get(1) != null && String.valueOf(args.get(0)).endsWith(String.valueOf(args.get(1)));
            }
            if ("len".equals(name) && args.size() == 1) {
                return args.get(0) == null ? 0 : String.valueOf(args.get(0)).length();
            }
            if ("in".equals(name) && args.size() == 2) {
                if (args.get(0) == null || args.get(1) == null) {
                    return false;
                }
                for (String part : String.valueOf(args.get(1)).split(",")) {
                    if (part.trim().equals(String.valueOf(args.get(0)).trim())) {
                        return true;
                    }
                }
                return false;
            }
            throw new IllegalArgumentException("不支持的函数 " + name);
        }

        private Object compare(Object left, String op, Object right) {
            Double ln = toNumber(left);
            Double rn = toNumber(right);
            if (ln != null && rn != null) {
                switch (op) {
                    case ">":
                        return ln > rn;
                    case ">=":
                        return ln >= rn;
                    case "<":
                        return ln < rn;
                    case "<=":
                        return ln <= rn;
                    case "==":
                        return ln.doubleValue() == rn.doubleValue();
                    case "!=":
                        return ln.doubleValue() != rn.doubleValue();
                    default:
                        return false;
                }
            }
            String ls = left == null ? "" : String.valueOf(left);
            String rs = right == null ? "" : String.valueOf(right);
            switch (op) {
                case "==":
                    return ls.equals(rs);
                case "!=":
                    return !ls.equals(rs);
                case ">":
                    return ls.compareTo(rs) > 0;
                case ">=":
                    return ls.compareTo(rs) >= 0;
                case "<":
                    return ls.compareTo(rs) < 0;
                case "<=":
                    return ls.compareTo(rs) <= 0;
                default:
                    return false;
            }
        }

        private Double toNumber(Object value) {
            if (value == null) {
                return null;
            }
            if (value instanceof Number) {
                return ((Number) value).doubleValue();
            }
            try {
                return Double.parseDouble(String.valueOf(value).trim());
            } catch (Exception e) {
                return null;
            }
        }
    }

    // ------------------------------------------------------------------
    // Signals & boundary events
    // ------------------------------------------------------------------

    public Map<String, Object> signal(Long processId, String signalName, Long operatorId) {
        Map<String, Object> result = new LinkedHashMap<>();
        String name = signalName == null ? "" : signalName.trim();
        List<Map<String, Object>> instances = jdbc.queryForList(
                "SELECT id, workflow_json, current_node_ids FROM ai_workflow_instance WHERE process_id = ? AND status = 'running' ORDER BY id", processId);
        if (instances.isEmpty()) {
            result.put("success", false);
            result.put("message", "流程当前没有运行中的实例");
            return result;
        }
        ProcessList process = processListDao.findById(processId).orElse(null);
        if (process == null) {
            result.put("success", false);
            result.put("message", "流程申请不存在");
            return result;
        }
        int handled = 0;
        List<String> details = new ArrayList<>();
        for (Map<String, Object> inst : instances) {
            Long instanceId = toLong(inst.get("id"));
            JSONObject wf = JSON.parseObject(String.valueOf(inst.get("workflow_json")));
            Set<String> active = parseActive(inst.get("current_node_ids"));
            if (active.isEmpty()) {
                continue;
            }
            for (String nodeId : new ArrayList<>(active)) {
                JSONObject node = findNode(wf, nodeId);
                if (node == null) {
                    continue;
                }
                String type = node.getString("type");
                if ("approve".equals(type) || "joint".equals(type)) {
                    String boundarySignal = node.getString("boundarySignal");
                    if (boundarySignal == null || boundarySignal.isEmpty() || (!name.isEmpty() && !boundarySignal.equals(name))) {
                        continue;
                    }
                    String target = node.getString("boundaryTarget");
                    if (target == null || target.isEmpty() || findNode(wf, target) == null) {
                        continue;
                    }
                    List<Long> reviewedIds = jdbc.queryForList(
                            "SELECT reviewed_id FROM ai_workflow_task WHERE instance_id = ? AND node_id = ? AND status = 'pending' AND reviewed_id IS NOT NULL",
                            Long.class, instanceId, nodeId);
                    jdbc.update("UPDATE ai_workflow_task SET status = 'skipped', advice = ? WHERE instance_id = ? AND node_id = ? AND status = 'pending'",
                            "边界信号「" + boundarySignal + "」中断", instanceId, nodeId);
                    for (Long rid : reviewedIds) {
                        jdbc.update("UPDATE aoa_reviewed SET status_id = 32, advice = ?, reviewed_time = NOW() WHERE reviewed_id = ? AND status_id = 23",
                                "边界信号「" + boundarySignal + "」中断", rid);
                    }
                    active.remove(nodeId);
                    log(instanceId, processId, nodeId, node.getString("name"), "boundary",
                            "收到信号「" + boundarySignal + "」，触发边界事件，节点「" + node.getString("name") + "」被中断 → " + nodeNameOf(wf, target), operatorId);
                    ExecContext ec = new ExecContext();
                    ec.instanceId = instanceId;
                    ec.process = process;
                    ec.wf = wf;
                    ec.ctx = buildContext(process, loadFormValues(processId));
                    ec.operatorId = operatorId;
                    ec.active = active;
                    advanceFrom(ec, target, "boundary:" + nodeId + ":" + target, 0);
                    active = ec.active;
                    handled++;
                    details.add("边界事件：" + node.getString("name"));
                    if (ec.completed) {
                        continue;
                    }
                    if (active.isEmpty()) {
                        completeInstance(instanceId, process, true, operatorId, "边界事件结束流程");
                        continue;
                    }
                    saveActive(instanceId, active);
                }
            }
            for (String nodeId : new ArrayList<>(active)) {
                JSONObject node = findNode(wf, nodeId);
                if (node == null || !"signal".equals(node.getString("type"))) {
                    continue;
                }
                String signalNameOnNode = node.getString("signalName");
                if (signalNameOnNode == null || signalNameOnNode.isEmpty() || (!name.isEmpty() && !signalNameOnNode.equals(name))) {
                    continue;
                }
                active.remove(nodeId);
                log(instanceId, processId, nodeId, node.getString("name"), "signal",
                        "收到信号「" + signalNameOnNode + "」，节点「" + node.getString("name") + "」继续流转", operatorId);
                ExecContext ec = new ExecContext();
                ec.instanceId = instanceId;
                ec.process = process;
                ec.wf = wf;
                ec.ctx = buildContext(process, loadFormValues(processId));
                ec.operatorId = operatorId;
                ec.active = active;
                followOutgoing(ec, nodeId, 0);
                active = ec.active;
                handled++;
                details.add("信号节点：" + node.getString("name"));
                if (ec.completed) {
                    continue;
                }
                if (active.isEmpty()) {
                    completeInstance(instanceId, process, true, operatorId, "流程结束");
                    continue;
                }
                saveActive(instanceId, active);
            }
        }
        if (handled == 0) {
            result.put("success", false);
            result.put("message", "没有等待该信号的节点");
            return result;
        }
        Integer running = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_workflow_instance WHERE process_id = ? AND status = 'running'", Integer.class, processId);
        if (running == null || running == 0) {
            process.setStatusId(25L);
            processListDao.save(process);
        } else if (process.getStatusId() != null && process.getStatusId() == 23L) {
            process.setStatusId(24L);
            processListDao.save(process);
        }
        result.put("success", true);
        result.put("handled", handled);
        result.put("details", details);
        result.put("message", "信号「" + (name.isEmpty() ? "*" : name) + "」已送达，处理 " + handled + " 个等待节点");
        return result;
    }

    // ------------------------------------------------------------------
    // Change impact analysis & instance migration
    // ------------------------------------------------------------------

    public Map<String, Object> analyzeImpact(String oldWorkflowJson, String newWorkflowJson) {
        Map<String, Object> impact = new LinkedHashMap<>();
        JSONObject oldWf = parseObject(oldWorkflowJson);
        JSONObject newWf = parseObject(newWorkflowJson);
        Map<String, JSONObject> oldNodes = new LinkedHashMap<>();
        Map<String, JSONObject> newNodes = new LinkedHashMap<>();
        if (oldWf != null && oldWf.getJSONArray("nodes") != null) {
            for (int i = 0; i < oldWf.getJSONArray("nodes").size(); i++) {
                JSONObject node = oldWf.getJSONArray("nodes").getJSONObject(i);
                oldNodes.put(node.getString("id"), node);
            }
        }
        if (newWf != null && newWf.getJSONArray("nodes") != null) {
            for (int i = 0; i < newWf.getJSONArray("nodes").size(); i++) {
                JSONObject node = newWf.getJSONArray("nodes").getJSONObject(i);
                newNodes.put(node.getString("id"), node);
            }
        }
        List<Map<String, Object>> added = new ArrayList<>();
        List<Map<String, Object>> removed = new ArrayList<>();
        List<Map<String, Object>> changed = new ArrayList<>();
        for (JSONObject node : newNodes.values()) {
            if (!oldNodes.containsKey(node.getString("id"))) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", node.getString("id"));
                item.put("name", node.getString("name"));
                item.put("type", node.getString("type"));
                added.add(item);
            }
        }
        for (JSONObject node : oldNodes.values()) {
            if (!newNodes.containsKey(node.getString("id"))) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", node.getString("id"));
                item.put("name", node.getString("name"));
                item.put("type", node.getString("type"));
                removed.add(item);
            }
        }
        for (JSONObject oldNode : oldNodes.values()) {
            JSONObject newNode = newNodes.get(oldNode.getString("id"));
            if (newNode == null) {
                continue;
            }
            List<String> changes = new ArrayList<>();
            if (!trim(oldNode.getString("name")).equals(trim(newNode.getString("name")))) {
                changes.add("名称：" + oldNode.getString("name") + " → " + newNode.getString("name"));
            }
            if (!trim(oldNode.getString("type")).equals(trim(newNode.getString("type")))) {
                changes.add("类型：" + oldNode.getString("type") + " → " + newNode.getString("type"));
            }
            if (!String.valueOf(oldNode.get("approvers")).equals(String.valueOf(newNode.get("approvers")))) {
                changes.add("审批人变更");
            }
            if (!trim(oldNode.getString("mode")).equals(trim(newNode.getString("mode")))) {
                changes.add("审批模式变更");
            }
            if (!String.valueOf(oldNode.get("conditions")).equals(String.valueOf(newNode.get("conditions")))
                    || !trim(oldNode.getString("defaultTarget")).equals(trim(newNode.getString("defaultTarget")))
                    || !trim(oldNode.getString("expression")).equals(trim(newNode.getString("expression")))
                    || !trim(oldNode.getString("expressionTarget")).equals(trim(newNode.getString("expressionTarget")))) {
                changes.add("分支条件变更");
            }
            if (!String.valueOf(oldNode.get("slaLevels")).equals(String.valueOf(newNode.get("slaLevels")))) {
                changes.add("SLA 策略变更");
            }
            if (!trim(oldNode.getString("boundarySignal")).equals(trim(newNode.getString("boundarySignal")))
                    || !trim(oldNode.getString("boundaryTarget")).equals(trim(newNode.getString("boundaryTarget")))) {
                changes.add("边界信号变更");
            }
            if (!changes.isEmpty()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", oldNode.getString("id"));
                item.put("name", newNode.getString("name"));
                item.put("changes", changes);
                changed.add(item);
            }
        }
        Set<String> oldEdges = new LinkedHashSet<>();
        Set<String> newEdges = new LinkedHashSet<>();
        if (oldWf != null && oldWf.getJSONArray("edges") != null) {
            for (int i = 0; i < oldWf.getJSONArray("edges").size(); i++) {
                JSONObject edge = oldWf.getJSONArray("edges").getJSONObject(i);
                oldEdges.add(edge.getString("source") + "->" + edge.getString("target"));
            }
        }
        if (newWf != null && newWf.getJSONArray("edges") != null) {
            for (int i = 0; i < newWf.getJSONArray("edges").size(); i++) {
                JSONObject edge = newWf.getJSONArray("edges").getJSONObject(i);
                newEdges.add(edge.getString("source") + "->" + edge.getString("target"));
            }
        }
        List<String> addedEdges = new ArrayList<>();
        for (String edge : newEdges) {
            if (!oldEdges.contains(edge)) {
                addedEdges.add(edge);
            }
        }
        List<String> removedEdges = new ArrayList<>();
        for (String edge : oldEdges) {
            if (!newEdges.contains(edge)) {
                removedEdges.add(edge);
            }
        }
        impact.put("addedNodes", added);
        impact.put("removedNodes", removed);
        impact.put("changedNodes", changed);
        impact.put("addedEdges", addedEdges);
        impact.put("removedEdges", removedEdges);
        impact.put("changed", !added.isEmpty() || !removed.isEmpty() || !changed.isEmpty() || !addedEdges.isEmpty() || !removedEdges.isEmpty());
        return impact;
    }

    public long runningInstanceCount(Long templateId) {
        if (templateId == null) {
            return 0;
        }
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_workflow_instance WHERE template_id = ? AND status = 'running' AND parent_instance_id IS NULL",
                Long.class, templateId);
        return count == null ? 0 : count;
    }

    public Map<String, Object> migrateInstances(Long templateId, String newWorkflowJson, Long operatorId) {
        Map<String, Object> result = new LinkedHashMap<>();
        JSONObject newWf = parseObject(newWorkflowJson);
        if (newWf == null || newWf.getJSONArray("nodes") == null) {
            result.put("success", false);
            result.put("message", "新流程图不存在");
            return result;
        }
        Map<String, JSONObject> newNodeById = new LinkedHashMap<>();
        Map<String, JSONObject> newNodeByName = new LinkedHashMap<>();
        for (int i = 0; i < newWf.getJSONArray("nodes").size(); i++) {
            JSONObject node = newWf.getJSONArray("nodes").getJSONObject(i);
            newNodeById.put(node.getString("id"), node);
            newNodeByName.put(trim(node.getString("name")) + "|" + trim(node.getString("type")), node);
        }
        List<Map<String, Object>> instances = jdbc.queryForList(
                "SELECT id, process_id, workflow_json, current_node_ids FROM ai_workflow_instance WHERE template_id = ? AND status = 'running' AND parent_instance_id IS NULL ORDER BY id",
                templateId);
        int migrated = 0;
        int skipped = 0;
        List<Map<String, Object>> details = new ArrayList<>();
        for (Map<String, Object> inst : instances) {
            Long instanceId = toLong(inst.get("id"));
            Long processId = toLong(inst.get("process_id"));
            JSONObject oldWf = parseObject(inst.get("workflow_json"));
            Set<String> active = parseActive(inst.get("current_node_ids"));
            Set<String> mapped = new LinkedHashSet<>();
            boolean ok = true;
            List<String> unmapped = new ArrayList<>();
            for (String nodeId : active) {
                if (newNodeById.containsKey(nodeId)) {
                    mapped.add(nodeId);
                    continue;
                }
                JSONObject oldNode = oldWf == null ? null : findNode(oldWf, nodeId);
                JSONObject byName = oldNode == null ? null : newNodeByName.get(trim(oldNode.getString("name")) + "|" + trim(oldNode.getString("type")));
                if (byName != null) {
                    mapped.add(byName.getString("id"));
                } else {
                    ok = false;
                    unmapped.add(nodeId);
                }
            }
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("instanceId", instanceId);
            detail.put("processId", processId);
            if (ok) {
                jdbc.update("UPDATE ai_workflow_instance SET workflow_json = ?, current_node_ids = ? WHERE id = ?",
                        newWorkflowJson, mapped.isEmpty() ? null : String.join(",", mapped), instanceId);
                log(instanceId, processId, null, null, "migrate", "流程实例已迁移到新版本流程图", operatorId);
                migrated++;
                detail.put("migrated", true);
            } else {
                skipped++;
                detail.put("migrated", false);
                detail.put("unmappedNodes", unmapped);
            }
            details.add(detail);
        }
        result.put("success", true);
        result.put("migrated", migrated);
        result.put("skipped", skipped);
        result.put("details", details);
        result.put("message", "已迁移 " + migrated + " 个运行中实例" + (skipped > 0 ? "，" + skipped + " 个因节点无法映射被跳过" : ""));
        return result;
    }

    // ------------------------------------------------------------------
    // Process mining
    // ------------------------------------------------------------------

    public Map<String, Object> mining(Long templateId, Integer days) {
        int windowDays = days == null || days <= 0 ? 30 : Math.min(days, 365);
        StringBuilder sql = new StringBuilder(
                "SELECT i.id, i.process_id, i.template_id, i.status, i.created_at, i.finished_at, p.process_name "
                        + "FROM ai_workflow_instance i LEFT JOIN aoa_process_list p ON p.process_id = i.process_id "
                        + "WHERE i.parent_instance_id IS NULL AND i.created_at >= DATE_SUB(NOW(), INTERVAL ? DAY)");
        List<Object> args = new ArrayList<>();
        args.add(windowDays);
        if (templateId != null) {
            sql.append(" AND i.template_id = ?");
            args.add(templateId);
        }
        sql.append(" ORDER BY i.id");
        List<Map<String, Object>> instances = jdbc.queryForList(sql.toString(), args.toArray());
        Map<Long, Map<String, Object>> instanceById = new LinkedHashMap<>();
        for (Map<String, Object> inst : instances) {
            instanceById.put(toLong(inst.get("id")), inst);
        }
        Map<String, List<Map<String, Object>>> logsByInstance = new LinkedHashMap<>();
        Map<String, Integer> variantCount = new LinkedHashMap<>();
        Map<String, Long> variantDuration = new LinkedHashMap<>();
        Map<String, Integer> variantApproved = new LinkedHashMap<>();
        Map<String, List<Long>> nodeWaits = new LinkedHashMap<>();
        Map<String, Integer> nodeRejects = new LinkedHashMap<>();
        Map<String, Integer> nodeVisits = new LinkedHashMap<>();
        List<Map<String, Object>> deviations = new ArrayList<>();
        Map<String, Integer> throughput = new LinkedHashMap<>();
        if (!instances.isEmpty()) {
            List<Map<String, Object>> logs = jdbc.queryForList(
                    "SELECT instance_id, node_id, node_name, action, detail, created_at FROM ai_workflow_log WHERE instance_id IN (SELECT id FROM ai_workflow_instance WHERE parent_instance_id IS NULL AND created_at >= DATE_SUB(NOW(), INTERVAL ? DAY)"
                            + (templateId != null ? " AND template_id = ?" : "") + ") ORDER BY instance_id, id",
                    args.toArray());
            for (Map<String, Object> log : logs) {
                String key = String.valueOf(log.get("instance_id"));
                logsByInstance.computeIfAbsent(key, k -> new ArrayList<>()).add(log);
            }
        }
        for (Map.Entry<Long, Map<String, Object>> entry : instanceById.entrySet()) {
            Long instanceId = entry.getKey();
            Map<String, Object> inst = entry.getValue();
            List<Map<String, Object>> logs = logsByInstance.getOrDefault(String.valueOf(instanceId), new ArrayList<>());
            List<String> path = new ArrayList<>();
            Map<String, LocalDateTime> enterTimes = new HashMap<>();
            List<String> deviationActions = new ArrayList<>();
            for (Map<String, Object> log : logs) {
                String action = String.valueOf(log.get("action"));
                String nodeName = log.get("node_name") == null ? "" : String.valueOf(log.get("node_name"));
                if ("enter".equals(action)) {
                    enterTimes.put(nodeName, toLocalDateTime(log.get("created_at")));
                    nodeVisits.merge(nodeName, 1, Integer::sum);
                }
                if ("approve".equals(action) || "reject".equals(action)) {
                    LocalDateTime entered = enterTimes.get(nodeName);
                    LocalDateTime acted = toLocalDateTime(log.get("created_at"));
                    if (entered != null && acted != null) {
                        long minutes = Math.max(0, java.time.Duration.between(entered, acted).toMinutes());
                        nodeWaits.computeIfAbsent(nodeName, k -> new ArrayList<>()).add(minutes);
                    }
                    if ("reject".equals(action)) {
                        nodeRejects.merge(nodeName, 1, Integer::sum);
                    }
                }
                if ("reject".equals(action) || "skip".equals(action) || "timeout".equals(action) || "boundary".equals(action)
                        || "cancel".equals(action) || "terminate".equals(action) || "urge".equals(action)) {
                    deviationActions.add(action + (nodeName.isEmpty() ? "" : ":" + nodeName));
                }
                if (nodeName != null && !nodeName.isEmpty() && !"urge".equals(action) && !"form_edit".equals(action)) {
                    if (path.isEmpty() || !path.get(path.size() - 1).equals(nodeName)) {
                        path.add(nodeName);
                    }
                }
            }
            String variantKey = path.isEmpty() ? "（无节点记录）" : String.join(" → ", path);
            variantCount.merge(variantKey, 1, Integer::sum);
            LocalDateTime created = toLocalDateTime(inst.get("created_at"));
            LocalDateTime finished = toLocalDateTime(inst.get("finished_at"));
            if (created != null && finished != null) {
                long minutes = Math.max(0, java.time.Duration.between(created, finished).toMinutes());
                variantDuration.merge(variantKey, minutes, Long::sum);
                String day = finished.toLocalDate().toString();
                throughput.merge(day, 1, Integer::sum);
            }
            if ("approved".equals(String.valueOf(inst.get("status")))) {
                variantApproved.merge(variantKey, 1, Integer::sum);
            }
            if (!deviationActions.isEmpty()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("instanceId", instanceId);
                item.put("processId", toLong(inst.get("process_id")));
                item.put("title", inst.get("process_name") == null ? "" : inst.get("process_name"));
                item.put("status", inst.get("status"));
                item.put("actions", deviationActions);
                deviations.add(item);
            }
        }
        List<Map<String, Object>> variants = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : variantCount.entrySet()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("path", entry.getKey());
            item.put("count", entry.getValue());
            long totalDuration = variantDuration.getOrDefault(entry.getKey(), 0L);
            item.put("avgMinutes", entry.getValue() == 0 ? 0 : Math.round((double) totalDuration / entry.getValue()));
            item.put("approved", variantApproved.getOrDefault(entry.getKey(), 0));
            variants.add(item);
        }
        variants.sort((a, b) -> ((Integer) b.get("count")).compareTo((Integer) a.get("count")));
        if (variants.size() > 10) {
            variants = new ArrayList<>(variants.subList(0, 10));
        }
        List<Map<String, Object>> nodeStats = new ArrayList<>();
        for (Map.Entry<String, List<Long>> entry : nodeWaits.entrySet()) {
            List<Long> waits = entry.getValue();
            long sum = 0;
            long max = 0;
            for (Long wait : waits) {
                sum += wait;
                max = Math.max(max, wait);
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("nodeName", entry.getKey());
            item.put("visits", nodeVisits.getOrDefault(entry.getKey(), waits.size()));
            item.put("avgWaitMinutes", waits.isEmpty() ? 0 : Math.round((double) sum / waits.size()));
            item.put("maxWaitMinutes", max);
            item.put("rejects", nodeRejects.getOrDefault(entry.getKey(), 0));
            nodeStats.add(item);
        }
        nodeStats.sort((a, b) -> ((Long) b.get("avgWaitMinutes")).compareTo((Long) a.get("avgWaitMinutes")));
        List<Map<String, Object>> throughputList = new ArrayList<>();
        List<String> daysList = new ArrayList<>(throughput.keySet());
        java.util.Collections.sort(daysList);
        for (String day : daysList) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("day", day);
            item.put("finished", throughput.get(day));
            throughputList.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("windowDays", windowDays);
        result.put("totalInstances", instances.size());
        result.put("variants", variants);
        result.put("nodeStats", nodeStats);
        result.put("deviations", deviations.size() > 20 ? new ArrayList<>(deviations.subList(0, 20)) : deviations);
        result.put("deviationCount", deviations.size());
        result.put("throughput", throughputList);
        return result;
    }

    // ------------------------------------------------------------------
    // Batch operations
    // ------------------------------------------------------------------

    public Map<String, Object> batchTerminate(List<Long> processIds, Long operatorId) {
        Map<String, Object> result = new LinkedHashMap<>();
        int terminated = 0;
        List<Long> skipped = new ArrayList<>();
        if (processIds != null) {
            for (Long processId : processIds) {
                if (processId == null) {
                    continue;
                }
                List<Map<String, Object>> instances = jdbc.queryForList(
                        "SELECT id FROM ai_workflow_instance WHERE process_id = ? AND status = 'running'", processId);
                if (instances.isEmpty()) {
                    skipped.add(processId);
                    continue;
                }
                for (Map<String, Object> inst : instances) {
                    Long instanceId = toLong(inst.get("id"));
                    jdbc.update("UPDATE ai_workflow_instance SET status = 'cancelled', current_node_ids = NULL, finished_at = NOW() WHERE id = ?", instanceId);
                    jdbc.update("UPDATE ai_workflow_task SET status = 'skipped', advice = '管理员终止流程' WHERE instance_id = ? AND status = 'pending'", instanceId);
                    jdbc.update("DELETE FROM ai_workflow_join WHERE instance_id = ?", instanceId);
                }
                jdbc.update("UPDATE aoa_reviewed SET status_id = 32, advice = '管理员终止流程', reviewed_time = NOW() WHERE pro_id = ? AND status_id = 23", processId);
                jdbc.update("UPDATE aoa_process_list SET status_id = 30 WHERE process_id = ?", processId);
                List<Map<String, Object>> rootRows = jdbc.queryForList(
                        "SELECT process_id, process_user_id, process_name FROM aoa_process_list WHERE process_id = ?", processId);
                if (!rootRows.isEmpty()) {
                    Long applicantId = toLong(rootRows.get(0).get("process_user_id"));
                    String title = rootRows.get(0).get("process_name") == null ? "流程申请" : String.valueOf(rootRows.get(0).get("process_name"));
                    notify(operatorId, applicantId, "【流程终止】" + title, "管理员已终止您的流程申请：" + title);
                    log(toLong(instances.get(0).get("id")), processId, null, null, "terminate", "管理员终止流程", operatorId);
                }
                terminated++;
            }
        }
        result.put("success", true);
        result.put("terminated", terminated);
        result.put("skipped", skipped);
        result.put("message", "已终止 " + terminated + " 个流程" + (skipped.isEmpty() ? "" : "，" + skipped.size() + " 个无运行中实例被跳过"));
        return result;
    }

    public Map<String, Object> batchTransfer(List<Long> processIds, String targetKey, String advice, Long operatorId) {
        Map<String, Object> result = new LinkedHashMap<>();
        User target = resolveUser(targetKey);
        if (target == null) {
            result.put("success", false);
            result.put("message", "未找到转办对象，请填写正确的账号或姓名");
            return result;
        }
        int transferred = 0;
        List<Long> skipped = new ArrayList<>();
        if (processIds != null) {
            for (Long processId : processIds) {
                if (processId == null) {
                    continue;
                }
                List<Map<String, Object>> tasks = jdbc.queryForList(
                        "SELECT t.id, t.instance_id, t.node_id, t.node_name, t.assignee_id, t.reviewed_id FROM ai_workflow_task t "
                                + "JOIN ai_workflow_instance i ON i.id = t.instance_id "
                                + "WHERE t.process_id = ? AND t.status = 'pending' AND t.node_type <> 'timer' AND i.status = 'running'", processId);
                if (tasks.isEmpty()) {
                    skipped.add(processId);
                    continue;
                }
                List<Map<String, Object>> processRows = jdbc.queryForList(
                        "SELECT process_name, process_user_id FROM aoa_process_list WHERE process_id = ?", processId);
                Long applicantId = processRows.isEmpty() ? null : toLong(processRows.get(0).get("process_user_id"));
                String title = processRows.isEmpty() || processRows.get(0).get("process_name") == null ? "流程申请" : String.valueOf(processRows.get(0).get("process_name"));
                for (Map<String, Object> task : tasks) {
                    Long taskId = toLong(task.get("id"));
                    Long instanceId = toLong(task.get("instance_id"));
                    Long reviewedId = toLong(task.get("reviewed_id"));
                    jdbc.update("UPDATE ai_workflow_task SET assignee_id = ? WHERE id = ?", target.getUserId(), taskId);
                    if (reviewedId != null) {
                        jdbc.update("UPDATE aoa_reviewed SET user_id = ? WHERE reviewed_id = ? AND status_id = 23", target.getUserId(), reviewedId);
                    }
                    log(instanceId, processId, String.valueOf(task.get("node_id")), String.valueOf(task.get("node_name")), "transfer",
                            "批量转办给 " + target.getRealName() + (advice == null || advice.trim().isEmpty() ? "" : "：" + advice.trim()), operatorId);
                }
                notify(applicantId, target.getUserId(), "【转办】" + title, "流程「" + title + "」已转办由您审批");
                transferred++;
            }
        }
        result.put("success", true);
        result.put("transferred", transferred);
        result.put("skipped", skipped);
        result.put("target", target.getRealName());
        result.put("message", "已转办 " + transferred + " 个流程给 " + target.getRealName() + (skipped.isEmpty() ? "" : "，" + skipped.size() + " 个无待办被跳过"));
        return result;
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

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String fmt(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) value).toLocalDateTime().format(DT);
        }
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).format(DT);
        }
        return String.valueOf(value);
    }

    private static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static long num(Object value) {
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
            return Long.parseLong(String.valueOf(value).trim());
        } catch (Exception e) {
            return 0L;
        }
    }
}
