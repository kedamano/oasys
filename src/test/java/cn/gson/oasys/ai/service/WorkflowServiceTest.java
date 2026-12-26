package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

class WorkflowServiceTest {

    private WorkflowService service;

    @BeforeEach
    void setUp() {
        service = new WorkflowService();
    }

    private JSONObject node(String id, String type, String name) {
        JSONObject node = new JSONObject(true);
        node.put("id", id);
        node.put("type", type);
        node.put("name", name);
        node.put("x", 100);
        node.put("y", 100);
        return node;
    }

    private JSONObject edge(String source, String target) {
        JSONObject edge = new JSONObject(true);
        edge.put("source", source);
        edge.put("target", target);
        return edge;
    }

    private JSONObject workflow(JSONArray nodes, JSONArray edges) {
        JSONObject wf = new JSONObject(true);
        wf.put("nodes", nodes);
        wf.put("edges", edges);
        return wf;
    }

    private JSONObject validWorkflow() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        JSONObject approve = node("a1", "approve", "部门审批");
        approve.put("approvers", JSON.parseArray("[\"soli\"]"));
        nodes.add(approve);
        JSONObject joint = node("j1", "joint", "会审");
        joint.put("approvers", JSON.parseArray("[\"soli\",\"小李父斯基\"]"));
        joint.put("mode", "all");
        nodes.add(joint);
        JSONObject condition = node("c1", "condition", "金额判断");
        JSONArray conditions = new JSONArray();
        JSONObject cond = new JSONObject(true);
        cond.put("field", "amount");
        cond.put("operator", ">");
        cond.put("value", "5000");
        cond.put("target", "a2");
        conditions.add(cond);
        condition.put("conditions", conditions);
        condition.put("defaultTarget", "m1");
        nodes.add(condition);
        JSONObject approve2 = node("a2", "approve", "总经理审批");
        approve2.put("approvers", JSON.parseArray("[\"无双\"]"));
        nodes.add(approve2);
        JSONObject message = node("m1", "message", "通知申请人");
        message.put("recipients", JSON.parseArray("[\"applicant\"]"));
        message.put("content", "金额 {amount}");
        nodes.add(message);
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "a1"));
        edges.add(edge("a1", "j1"));
        edges.add(edge("j1", "c1"));
        edges.add(edge("a2", "e"));
        edges.add(edge("m1", "e"));
        return workflow(nodes, edges);
    }

    @Test
    void normalizesValidWorkflowAndDerivesApprovers() {
        Map<String, Object> result = service.normalize(validWorkflow());
        assertEquals(true, result.get("success"), String.valueOf(result.get("message")));
        assertNotNull(result.get("workflowJson"));
        JSONArray approvers = (JSONArray) result.get("approvers");
        assertEquals(3, approvers.size());
        assertTrue(approvers.contains("soli"));
        assertTrue(approvers.contains("小李父斯基"));
        assertTrue(approvers.contains("无双"));
        JSONObject parsed = JSON.parseObject(String.valueOf(result.get("workflowJson")));
        assertEquals(7, parsed.getJSONArray("nodes").size());
        assertEquals(5, parsed.getJSONArray("edges").size());
    }

    @Test
    void rejectsMissingStart() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("a1", "approve", "审批"));
        JSONObject approve = nodes.getJSONObject(0);
        approve.put("approvers", JSON.parseArray("[\"soli\"]"));
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("a1", "e"));
        Map<String, Object> result = service.normalize(workflow(nodes, edges));
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("开始节点"));
    }

    @Test
    void rejectsMultipleStartNodes() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s1", "start", "开始1"));
        nodes.add(node("s2", "start", "开始2"));
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s1", "e"));
        edges.add(edge("s2", "e"));
        Map<String, Object> result = service.normalize(workflow(nodes, edges));
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("一个开始节点"));
    }

    @Test
    void rejectsMissingEnd() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        JSONObject approve = node("a1", "approve", "审批");
        approve.put("approvers", JSON.parseArray("[\"soli\"]"));
        nodes.add(approve);
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "a1"));
        Map<String, Object> result = service.normalize(workflow(nodes, edges));
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("结束节点"));
    }

    @Test
    void rejectsDisconnectedNode() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        nodes.add(node("e", "end", "结束"));
        JSONObject orphan = node("a1", "approve", "孤立审批");
        orphan.put("approvers", JSON.parseArray("[\"soli\"]"));
        nodes.add(orphan);
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "e"));
        edges.add(edge("a1", "e"));
        Map<String, Object> result = service.normalize(workflow(nodes, edges));
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("未与开始节点连通"));
    }

    @Test
    void rejectsCycle() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        JSONObject a1 = node("a1", "approve", "审批1");
        a1.put("approvers", JSON.parseArray("[\"soli\"]"));
        nodes.add(a1);
        JSONObject a2 = node("a2", "approve", "审批2");
        a2.put("approvers", JSON.parseArray("[\"soli\"]"));
        nodes.add(a2);
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "a1"));
        edges.add(edge("a1", "a2"));
        edges.add(edge("a2", "a1"));
        edges.add(edge("a2", "e"));
        Map<String, Object> result = service.normalize(workflow(nodes, edges));
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("循环"));
    }

    @Test
    void rejectsApproverMissing() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        nodes.add(node("a1", "approve", "审批"));
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "a1"));
        edges.add(edge("a1", "e"));
        Map<String, Object> result = service.normalize(workflow(nodes, edges));
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("审批人"));
    }

    @Test
    void rejectsConditionTargetMissing() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        JSONObject condition = node("c1", "condition", "条件");
        JSONArray conditions = new JSONArray();
        JSONObject cond = new JSONObject(true);
        cond.put("field", "amount");
        cond.put("operator", ">");
        cond.put("value", "100");
        cond.put("target", "ghost");
        conditions.add(cond);
        condition.put("conditions", conditions);
        nodes.add(condition);
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "c1"));
        Map<String, Object> result = service.normalize(workflow(nodes, edges));
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("目标节点不存在"));
    }

    @Test
    void rejectsConditionWithoutBranches() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        nodes.add(node("c1", "condition", "条件"));
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "c1"));
        Map<String, Object> result = service.normalize(workflow(nodes, edges));
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("条件分支"));
    }

    @Test
    void rejectsNodeWithoutOutgoingEdge() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        JSONObject approve = node("a1", "approve", "审批");
        approve.put("approvers", JSON.parseArray("[\"soli\"]"));
        nodes.add(approve);
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "a1"));
        Map<String, Object> result = service.normalize(workflow(nodes, edges));
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("还没有连线"));
    }

    @Test
    void evaluatesConditions() {
        assertTrue(service.evaluateCondition(8000, ">", "5000"));
        assertFalse(service.evaluateCondition(3000, ">", "5000"));
        assertTrue(service.evaluateCondition("3000", "<=", "5000"));
        assertTrue(service.evaluateCondition(5000, ">=", "5000"));
        assertTrue(service.evaluateCondition(5000, "=", "5000"));
        assertTrue(service.evaluateCondition(5000, "!=", "5001"));
        assertTrue(service.evaluateCondition("采购申请", "contains", "采购"));
        assertFalse(service.evaluateCondition("报销申请", "contains", "采购"));
        assertFalse(service.evaluateCondition(null, ">", "1"));
        assertFalse(service.evaluateCondition("abc", ">", "1"));
    }
}
