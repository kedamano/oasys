package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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

    private JSONObject parallelWorkflow() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        nodes.add(node("p", "parallel", "并行分支"));
        JSONObject a1 = node("a1", "approve", "财务审批");
        a1.put("approvers", JSON.parseArray("[\"soli\"]"));
        nodes.add(a1);
        JSONObject a2 = node("a2", "approve", "法务审批");
        a2.put("approvers", JSON.parseArray("[\"无双\"]"));
        nodes.add(a2);
        nodes.add(node("j", "join", "汇聚"));
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "p"));
        edges.add(edge("p", "a1"));
        edges.add(edge("p", "a2"));
        edges.add(edge("a1", "j"));
        edges.add(edge("a2", "j"));
        edges.add(edge("j", "e"));
        return workflow(nodes, edges);
    }

    @Test
    void normalizesParallelAndJoinWorkflow() {
        Map<String, Object> result = service.normalize(parallelWorkflow());
        assertEquals(true, result.get("success"), String.valueOf(result.get("message")));
        JSONArray approvers = (JSONArray) result.get("approvers");
        assertEquals(2, approvers.size());
        assertTrue(approvers.contains("soli"));
        assertTrue(approvers.contains("无双"));
    }

    @Test
    void rejectsParallelWithSingleBranch() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        nodes.add(node("p", "parallel", "并行分支"));
        JSONObject a1 = node("a1", "approve", "审批");
        a1.put("approvers", JSON.parseArray("[\"soli\"]"));
        nodes.add(a1);
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "p"));
        edges.add(edge("p", "a1"));
        edges.add(edge("a1", "e"));
        Map<String, Object> result = service.normalize(workflow(nodes, edges));
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("并行网关"));
    }

    @Test
    void rejectsJoinWithSingleIncoming() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        JSONObject a1 = node("a1", "approve", "审批");
        a1.put("approvers", JSON.parseArray("[\"soli\"]"));
        nodes.add(a1);
        nodes.add(node("j", "join", "汇聚"));
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "a1"));
        edges.add(edge("a1", "j"));
        edges.add(edge("j", "e"));
        Map<String, Object> result = service.normalize(workflow(nodes, edges));
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("汇聚网关"));
    }

    @Test
    void simulatesParallelForkAndJoin() {
        Map<String, Object> result = service.simulate(parallelWorkflow().toJSONString(), new HashMap<>(), new HashMap<>());
        assertEquals(true, result.get("success"));
        assertEquals(true, result.get("approved"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> steps = (List<Map<String, Object>>) result.get("steps");
        List<String> actions = new ArrayList<>();
        for (Map<String, Object> step : steps) {
            actions.add(String.valueOf(step.get("action")));
        }
        assertTrue(actions.contains("fork"));
        assertTrue(actions.contains("join"));
        assertTrue(actions.contains("approve"));
        assertTrue(actions.contains("end"));
        @SuppressWarnings("unchecked")
        List<String> approvers = (List<String>) result.get("approvers");
        assertTrue(approvers.contains("soli"));
        assertTrue(approvers.contains("无双"));
    }

    @Test
    void simulatesConditionBranchAndReject() {
        Map<String, Object> values = new HashMap<>();
        values.put("amount", "8000");
        Map<String, Object> result = service.simulate(validWorkflow().toJSONString(), values, new HashMap<>());
        assertEquals(true, result.get("success"));
        assertEquals(true, result.get("approved"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> steps = (List<Map<String, Object>>) result.get("steps");
        boolean hitCondition = false;
        boolean hitManager = false;
        for (Map<String, Object> step : steps) {
            String detail = String.valueOf(step.get("detail"));
            if (detail.contains("命中条件 amount > 5000")) {
                hitCondition = true;
            }
            if ("总经理审批".equals(step.get("nodeName"))) {
                hitManager = true;
            }
        }
        assertTrue(hitCondition);
        assertTrue(hitManager);

        Map<String, String> decisions = new HashMap<>();
        decisions.put("a1", "驳回");
        Map<String, Object> rejected = service.simulate(validWorkflow().toJSONString(), values, decisions);
        assertEquals(true, rejected.get("rejected"));
        assertEquals(false, rejected.get("approved"));
    }

    @Test
    void normalizesFieldPermissions() {
        JSONArray fields = JSON.parseArray("[{\"key\":\"amount\",\"label\":\"金额\"},{\"key\":\"reason\",\"label\":\"事由\"}]");
        JSONObject wf = validWorkflow();
        JSONObject raw = JSON.parseObject("{\"submit\":{\"amount\":\"required\",\"reason\":\"hidden\",\"ghost\":\"editable\"},"
                + "\"node:a1\":{\"amount\":\"readonly\",\"reason\":\"editable\"},\"node:ghost\":{\"amount\":\"editable\"}}");
        String normalized = service.normalizeFieldPermissions(raw, fields, wf);
        assertNotNull(normalized);
        JSONObject parsed = JSON.parseObject(normalized);
        assertTrue(parsed.containsKey("submit"));
        assertTrue(parsed.containsKey("node:a1"));
        assertFalse(parsed.containsKey("node:ghost"));
        assertEquals("required", parsed.getJSONObject("submit").getString("amount"));
        assertEquals("hidden", parsed.getJSONObject("submit").getString("reason"));
        assertFalse(parsed.getJSONObject("submit").containsKey("ghost"));
        assertEquals("readonly", parsed.getJSONObject("node:a1").getString("amount"));
        assertEquals("editable", parsed.getJSONObject("node:a1").getString("reason"));
    }

    @Test
    void picksVersionByGrayPercent() {
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, Object> v2 = new HashMap<>();
        v2.put("version", 2);
        v2.put("gray_percent", 30);
        v2.put("workflow_json", "{}");
        Map<String, Object> v1 = new HashMap<>();
        v1.put("version", 1);
        v1.put("gray_percent", 100);
        v1.put("workflow_json", "{}");
        rows.add(v2);
        rows.add(v1);
        assertEquals(2L, ((Number) service.pickVersionRow(rows, 10).get("version")).longValue());
        assertEquals(1L, ((Number) service.pickVersionRow(rows, 50).get("version")).longValue());

        v2.put("gray_percent", 100);
        assertEquals(2L, ((Number) service.pickVersionRow(rows, 99).get("version")).longValue());
        v2.put("gray_percent", 0);
        assertEquals(1L, ((Number) service.pickVersionRow(rows, 0).get("version")).longValue());

        List<Map<String, Object>> single = new ArrayList<>();
        single.add(v2);
        assertEquals(2L, ((Number) service.pickVersionRow(single, 0).get("version")).longValue());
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
