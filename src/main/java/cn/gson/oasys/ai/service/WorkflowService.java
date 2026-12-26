package cn.gson.oasys.ai.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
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
 * cc, start and end nodes), integrating with the existing approval todo table.
 */
@Service
public class WorkflowService {

    private static final Logger logger = LoggerFactory.getLogger(WorkflowService.class);
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final Set<String> NODE_TYPES = new HashSet<>(Arrays.asList(
            "start", "approve", "joint", "condition", "message", "cc", "end"));
    private static final Set<String> OPERATORS = new HashSet<>(Arrays.asList("<=", "<", ">=", ">", "=", "!=", "contains"));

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
                    node.put("mode", "any".equals(mode) ? "any" : "all");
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
            } else if ("message".equals(type) || "cc".equals(type)) {
                node.put("recipients", normalizeStringArray(rawNode.get("recipients")));
                node.put("content", trim(rawNode.getString("content")));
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
        for (JSONObject node : nodeMap.values()) {
            adjacency.put(node.getString("id"), new ArrayList<>());
        }
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            adjacency.get(edge.getString("source")).add(edge.getString("target"));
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
            }
            if ("condition".equals(type)) {
                JSONArray conditions = node.getJSONArray("conditions");
                String defaultTarget = node.getString("defaultTarget");
                if ((conditions == null || conditions.isEmpty()) && (defaultTarget == null || defaultTarget.isEmpty())) {
                    result.put("success", false);
                    result.put("message", "条件分支「" + node.getString("name") + "」至少需要配置一个条件或默认分支");
                    return result;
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
        jdbc.update("INSERT INTO ai_workflow_instance (process_id, template_id, workflow_json, status, current_node_ids, created_at) "
                + "VALUES (?, ?, ?, 'running', NULL, NOW())", processId, templateId, workflowJson);
        Long instanceId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        log(instanceId, processId, null, null, "start", "流程开始：" + process.getProcessName(), applicantId);
        Map<String, Object> ctx = buildContext(process, values);
        JSONObject startNode = findNodeByType(wf, "start");
        AdvanceResult ar;
        if (startNode == null) {
            ar = finish(instanceId, process, true, applicantId, "流程缺少开始节点，自动结束");
        } else {
            ar = advance(instanceId, process, wf, startNode.getString("id"), ctx, applicantId);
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
        List<Map<String, Object>> instances = jdbc.queryForList(
                "SELECT id, workflow_json FROM ai_workflow_instance WHERE process_id = ? AND status = 'running' ORDER BY id DESC LIMIT 1",
                processId);
        if (instances.isEmpty()) {
            return null;
        }
        Long instanceId = toLong(instances.get(0).get("id"));
        JSONObject wf = JSON.parseObject(String.valueOf(instances.get(0).get("workflow_json")));
        Long assigneeId = reviewed.getUserId() == null ? null : reviewed.getUserId().getUserId();
        List<Map<String, Object>> tasks = jdbc.queryForList(
                "SELECT id, node_id, node_name, node_type FROM ai_workflow_task WHERE instance_id = ? AND assignee_id = ? AND status = 'pending' ORDER BY id LIMIT 1",
                instanceId, assigneeId);
        if (tasks.isEmpty()) {
            return null;
        }
        Map<String, Object> task = tasks.get(0);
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
            jdbc.update("UPDATE aoa_reviewed SET status_id = 32, advice = ?, reviewed_time = NOW() WHERE pro_id = ? AND status_id = 23",
                    "流程已由 " + me.getRealName() + " 驳回", processId);
            process.setStatusId(26L);
            processListDao.save(process);
            jdbc.update("UPDATE ai_workflow_instance SET status = 'rejected', current_node_ids = NULL, finished_at = NOW() WHERE id = ?", instanceId);
            log(instanceId, processId, nodeId, nodeName, "end", "流程被驳回", operatorId);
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
            jdbc.update("UPDATE ai_workflow_task SET status = 'skipped' WHERE instance_id = ? AND node_id = ? AND status = 'pending'",
                    instanceId, nodeId);
            jdbc.update("UPDATE aoa_reviewed SET status_id = 32, advice = ?, reviewed_time = NOW() WHERE pro_id = ? AND status_id = 23 AND reviewed_id <> ?",
                    "流程已由 " + me.getRealName() + " 处理", processId, reviewed.getReviewedId());
        }

        Map<String, Object> values = loadFormValues(processId);
        Map<String, Object> ctx = buildContext(process, values);
        String nextNodeId = firstTarget(wf, nodeId);
        AdvanceResult ar;
        if (nextNodeId == null) {
            ar = finish(instanceId, process, true, operatorId, "流程结束");
        } else {
            ar = advance(instanceId, process, wf, nextNodeId, ctx, operatorId);
        }
        if (ar.finished) {
            process.setStatusId(ar.approved ? 25L : 26L);
            processListDao.save(process);
        } else {
            process.setStatusId(24L);
            processListDao.save(process);
        }
        result.put("finished", ar.finished);
        result.put("approved", ar.approved);
        result.put("nextNode", ar.nextNodeName);
        String summary = "已批准流程 #" + processId + "（" + process.getTypeNmae() + "「" + process.getProcessName()
                + "」，节点：" + nodeName + "），意见：" + advice;
        if (ar.finished) {
            summary += ar.approved ? "；流程已完成" : "；流程已结束";
        } else if (ar.nextNodeName != null) {
            summary += "；已流转到「" + ar.nextNodeName + "」";
        }
        result.put("summary", summary);
        return result;
    }

    public void cancel(Long processId, Long userId) {
        List<Map<String, Object>> instances = jdbc.queryForList(
                "SELECT id FROM ai_workflow_instance WHERE process_id = ? AND status = 'running' ORDER BY id DESC LIMIT 1", processId);
        if (instances.isEmpty()) {
            return;
        }
        Long instanceId = toLong(instances.get(0).get("id"));
        jdbc.update("UPDATE ai_workflow_instance SET status = 'cancelled', current_node_ids = NULL, finished_at = NOW() WHERE id = ?", instanceId);
        jdbc.update("UPDATE ai_workflow_task SET status = 'skipped' WHERE instance_id = ? AND status = 'pending'", instanceId);
        log(instanceId, processId, null, null, "cancel", "申请人撤回申请", userId);
    }

    public Map<String, Object> detail(Long processId) {
        List<Map<String, Object>> instances = jdbc.queryForList(
                "SELECT id, template_id, workflow_json, status, current_node_ids, created_at, finished_at FROM ai_workflow_instance "
                        + "WHERE process_id = ? ORDER BY id DESC LIMIT 1", processId);
        if (instances.isEmpty()) {
            return null;
        }
        Map<String, Object> instance = instances.get(0);
        Long instanceId = toLong(instance.get("id"));
        JSONObject wf = JSON.parseObject(String.valueOf(instance.get("workflow_json")));
        List<Map<String, Object>> tasks = jdbc.queryForList(
                "SELECT id, node_id, node_name, node_type, assignee_id, status, advice, created_at, acted_at FROM ai_workflow_task WHERE instance_id = ? ORDER BY id", instanceId);
        List<Map<String, Object>> logs = jdbc.queryForList(
                "SELECT id, node_id, node_name, action, detail, operator_id, created_at FROM ai_workflow_log WHERE instance_id = ? ORDER BY id", instanceId);
        Map<String, List<Map<String, Object>>> tasksByNode = new LinkedHashMap<>();
        for (Map<String, Object> task : tasks) {
            String nodeId = String.valueOf(task.get("node_id"));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", toLong(task.get("id")));
            item.put("nodeId", nodeId);
            item.put("nodeName", task.get("node_name"));
            item.put("nodeType", task.get("node_type"));
            item.put("assigneeId", toLong(task.get("assignee_id")));
            item.put("assignee", userName(toLong(task.get("assignee_id"))));
            item.put("status", task.get("status"));
            item.put("advice", task.get("advice") == null ? "" : task.get("advice"));
            item.put("createdAt", fmt(task.get("created_at")));
            item.put("actedAt", fmt(task.get("acted_at")));
            tasksByNode.computeIfAbsent(nodeId, k -> new ArrayList<>()).add(item);
        }
        Set<String> activeNodes = new HashSet<>();
        if (instance.get("current_node_ids") != null) {
            for (String part : String.valueOf(instance.get("current_node_ids")).split(",")) {
                if (!part.trim().isEmpty()) {
                    activeNodes.add(part.trim());
                }
            }
        }
        Set<String> visitedNodes = new HashSet<>();
        for (Map<String, Object> log : logs) {
            if (log.get("node_id") != null) {
                visitedNodes.add(String.valueOf(log.get("node_id")));
            }
        }
        List<Map<String, Object>> nodes = new ArrayList<>();
        JSONArray wfNodes = wf.getJSONArray("nodes");
        for (int i = 0; i < wfNodes.size(); i++) {
            JSONObject node = wfNodes.getJSONObject(i);
            String nodeId = node.getString("id");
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
            String nodeType = node.getString("type");
            if ("start".equals(nodeType)) {
                status = "done";
            } else if ("end".equals(nodeType)) {
                String instanceStatus = String.valueOf(instance.get("status"));
                status = "approved".equals(instanceStatus) ? "done" : ("rejected".equals(instanceStatus) ? "rejected" : "pending");
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", nodeId);
            item.put("type", node.getString("type"));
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
        inst.put("status", instance.get("status"));
        inst.put("currentNodeIds", instance.get("current_node_ids") == null ? "" : instance.get("current_node_ids"));
        inst.put("createdAt", fmt(instance.get("created_at")));
        inst.put("finishedAt", fmt(instance.get("finished_at")));
        result.put("instance", inst);
        result.put("nodes", nodes);
        result.put("edges", wf.getJSONArray("edges"));
        result.put("logs", logItems);
        return result;
    }

    // ------------------------------------------------------------------
    // Advance logic
    // ------------------------------------------------------------------

    private static class AdvanceResult {
        boolean finished;
        boolean approved;
        String nextNodeName;
    }

    private AdvanceResult advance(Long instanceId, ProcessList process, JSONObject wf, String fromNodeId, Map<String, Object> ctx, Long operatorId) {
        Long processId = process.getProcessId();
        String current = fromNodeId;
        for (int step = 0; step < 60; step++) {
            JSONObject node = findNode(wf, current);
            if (node == null) {
                return finish(instanceId, process, true, operatorId, "流程节点不存在，自动结束");
            }
            String type = node.getString("type");
            String nodeId = node.getString("id");
            String nodeName = node.getString("name");
            if ("start".equals(type)) {
                String next = firstTarget(wf, nodeId);
                if (next == null) {
                    return finish(instanceId, process, true, operatorId, "流程结束");
                }
                current = next;
                continue;
            }
            if ("approve".equals(type) || "joint".equals(type)) {
                List<User> approvers = resolveNodeApprovers(node, process);
                if (approvers.isEmpty()) {
                    log(instanceId, processId, nodeId, nodeName, "skip", "未找到审批人，节点自动通过", operatorId);
                    String next = firstTarget(wf, nodeId);
                    if (next == null) {
                        return finish(instanceId, process, true, operatorId, "流程结束");
                    }
                    current = next;
                    continue;
                }
                if ("approve".equals(type) && !"any".equals(node.getString("mode"))) {
                    approvers = approvers.subList(0, 1);
                }
                List<String> names = new ArrayList<>();
                for (User approver : approvers) {
                    jdbc.update("INSERT INTO ai_workflow_task (instance_id, process_id, node_id, node_name, node_type, assignee_id, status, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, 'pending', NOW())",
                            instanceId, processId, nodeId, nodeName, type, approver.getUserId());
                    Reviewed reviewed = new Reviewed();
                    reviewed.setUserId(approver);
                    reviewed.setStatusId(23L);
                    reviewed.setProId(process);
                    reviewed.setDel(false);
                    reviewedDao.save(reviewed);
                    names.add(approver.getRealName());
                    Long applicantId = process.getUserId() == null ? null : process.getUserId().getUserId();
                    if (!approver.getUserId().equals(applicantId)) {
                        notify(applicantId, approver.getUserId(),
                                "【待审批】" + (process.getUserId() == null ? "" : process.getUserId().getRealName())
                                        + " 提交了「" + process.getTypeNmae() + "」",
                                "当前节点：" + nodeName + "；" + (process.getProcessDescribe() == null ? "" : process.getProcessDescribe()));
                    }
                }
                jdbc.update("UPDATE ai_workflow_instance SET current_node_ids = ? WHERE id = ?", nodeId, instanceId);
                log(instanceId, processId, nodeId, nodeName, "enter",
                        ("joint".equals(type) ? "进入会审节点「" : "进入审批节点「") + nodeName + "」，审批人：" + String.join("、", names), operatorId);
                AdvanceResult ar = new AdvanceResult();
                ar.finished = false;
                ar.nextNodeName = nodeName;
                return ar;
            }
            if ("condition".equals(type)) {
                String target = null;
                String matched = null;
                JSONArray conditions = node.getJSONArray("conditions");
                if (conditions != null) {
                    for (int i = 0; i < conditions.size(); i++) {
                        JSONObject cond = conditions.getJSONObject(i);
                        Object actual = ctx.get(cond.getString("field"));
                        if (evaluateCondition(actual, cond.getString("operator"), cond.getString("value"))) {
                            target = cond.getString("target");
                            matched = cond.getString("field") + " " + cond.getString("operator") + " " + cond.getString("value");
                            break;
                        }
                    }
                }
                if (target == null || target.isEmpty()) {
                    target = node.getString("defaultTarget");
                    matched = "未命中条件，走默认分支";
                } else {
                    matched = "命中条件 " + matched;
                }
                JSONObject targetNode = findNode(wf, target);
                log(instanceId, processId, nodeId, nodeName, "condition",
                        "条件分支「" + nodeName + "」：" + matched + " → " + (targetNode == null ? "结束" : targetNode.getString("name")), operatorId);
                if (target == null || target.isEmpty() || targetNode == null) {
                    return finish(instanceId, process, true, operatorId, "流程结束");
                }
                current = target;
                continue;
            }
            if ("message".equals(type) || "cc".equals(type)) {
                List<Long> recipients = resolveRecipients(node, process);
                String content = renderTemplate(node.getString("content"), process, ctx, nodeName);
                if (content.isEmpty()) {
                    content = ("cc".equals(type) ? "抄送" : "消息") + "：" + process.getProcessName();
                }
                String title = ("cc".equals(type) ? "【抄送】" : "【流程消息】") + process.getProcessName();
                Long from = operatorId == null ? (process.getUserId() == null ? null : process.getUserId().getUserId()) : operatorId;
                for (Long recipient : recipients) {
                    notify(from, recipient, title, content);
                }
                log(instanceId, processId, nodeId, nodeName, "cc".equals(type) ? "cc" : "message",
                        ("cc".equals(type) ? "抄送" : "发送消息") + "给 " + recipients.size() + " 人：" + content, operatorId);
                String next = firstTarget(wf, nodeId);
                if (next == null) {
                    return finish(instanceId, process, true, operatorId, "流程结束");
                }
                current = next;
                continue;
            }
            if ("end".equals(type)) {
                return finish(instanceId, process, true, operatorId, "流程结束");
            }
            return finish(instanceId, process, true, operatorId, "流程结束");
        }
        log(instanceId, processId, null, null, "error", "流程执行步数超限，已终止", operatorId);
        return finish(instanceId, process, false, operatorId, "流程执行步数超限，已终止");
    }

    private AdvanceResult finish(Long instanceId, ProcessList process, boolean approved, Long operatorId, String detail) {
        Long processId = process.getProcessId();
        jdbc.update("UPDATE ai_workflow_instance SET status = ?, current_node_ids = NULL, finished_at = NOW() WHERE id = ?",
                approved ? "approved" : "rejected", instanceId);
        log(instanceId, processId, null, null, "end", detail, operatorId);
        if (approved) {
            notify(operatorId, process.getUserId() == null ? null : process.getUserId().getUserId(),
                    "【审批通过】" + process.getProcessName(),
                    "您的「" + process.getTypeNmae() + "」申请已全部审批通过：" + process.getProcessName());
        }
        AdvanceResult ar = new AdvanceResult();
        ar.finished = true;
        ar.approved = approved;
        return ar;
    }

    private List<User> resolveNodeApprovers(JSONObject node, ProcessList process) {
        List<User> users = new ArrayList<>();
        JSONArray names = node.getJSONArray("approvers");
        if (names != null) {
            for (int i = 0; i < names.size(); i++) {
                User user = resolveUser(names.getString(i));
                if (user != null && !users.contains(user)) {
                    users.add(user);
                }
            }
        }
        if (users.isEmpty() && process.getUserId() != null && process.getUserId().getFatherId() != null) {
            userDao.findById(process.getUserId().getFatherId()).ifPresent(users::add);
        }
        return users;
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

    private String firstTarget(JSONObject wf, String nodeId) {
        JSONArray edges = wf.getJSONArray("edges");
        if (edges == null) {
            return null;
        }
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            if (nodeId.equals(edge.getString("source"))) {
                return edge.getString("target");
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
            case "end":
                return "结束";
            default:
                return type;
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
}
