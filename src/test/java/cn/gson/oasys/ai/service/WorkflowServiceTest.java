package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    @Test
    void evaluatesExpressionOperatorsAndFunctions() {
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("amount", 8000);
        ctx.put("days", 3);
        ctx.put("title", "采购办公设备");
        ctx.put("type", "采购");
        ctx.put("vip", 1);
        assertTrue(service.evaluateExpression("amount > 5000 && days <= 3", ctx));
        assertFalse(service.evaluateExpression("amount > 5000 && days < 3", ctx));
        assertTrue(service.evaluateExpression("contains(title, '采购') || amount >= 10000", ctx));
        assertFalse(service.evaluateExpression("contains(title, '报销') || amount >= 10000", ctx));
        assertTrue(service.evaluateExpression("(amount > 5000 || vip == 1) && days <= 3", ctx));
        assertTrue(service.evaluateExpression("type == '采购'", ctx));
        assertFalse(service.evaluateExpression("type != '采购'", ctx));
        assertTrue(service.evaluateExpression("!contains(title, '测试')", ctx));
        assertTrue(service.evaluateExpression("len(title) > 3", ctx));
        assertTrue(service.evaluateExpression("startsWith(title, '采购')", ctx));
        assertTrue(service.evaluateExpression("endsWith(title, '设备')", ctx));
        assertTrue(service.evaluateExpression("in(type, '报销,采购')", ctx));
        assertFalse(service.evaluateExpression("in(type, '报销,出差')", ctx));
        assertFalse(service.evaluateExpression("", ctx));
        assertFalse(service.evaluateExpression("amount > 5000 && missing > 1", ctx));
    }

    @Test
    void rejectsInvalidExpressionSyntax() {
        assertThrows(IllegalArgumentException.class, () -> service.evaluateExpression("amount > ", new HashMap<>()));
        assertThrows(IllegalArgumentException.class, () -> service.evaluateExpression("(amount > 1", new HashMap<>()));
        assertThrows(IllegalArgumentException.class, () -> service.evaluateExpression("unknownFn(amount)", new HashMap<>()));
        assertThrows(IllegalArgumentException.class, () -> service.evaluateExpression("amount > 1 @ 2", new HashMap<>()));
    }

    private JSONObject signalWorkflow() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        JSONObject approve = node("a1", "approve", "部门审批");
        approve.put("approvers", JSON.parseArray("[\"role:4\"]"));
        JSONArray levels = new JSONArray();
        JSONObject l1 = new JSONObject(true);
        l1.put("afterHours", 24);
        l1.put("action", "notify");
        levels.add(l1);
        JSONObject l2 = new JSONObject(true);
        l2.put("afterHours", 48);
        l2.put("action", "escalate");
        l2.put("user", "soli");
        levels.add(l2);
        approve.put("slaLevels", levels);
        approve.put("boundarySignal", "cancel_order");
        approve.put("boundaryTarget", "e");
        nodes.add(approve);
        JSONObject signal = node("sig1", "signal", "等待收货");
        signal.put("signalName", "goods_received");
        nodes.add(signal);
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "a1"));
        edges.add(edge("a1", "sig1"));
        edges.add(edge("sig1", "e"));
        return workflow(nodes, edges);
    }

    @Test
    void normalizesSignalNodeSlaLevelsAndBoundarySignal() {
        Map<String, Object> result = service.normalize(signalWorkflow());
        assertEquals(true, result.get("success"), String.valueOf(result.get("message")));
        JSONObject parsed = JSON.parseObject(String.valueOf(result.get("workflowJson")));
        JSONObject approve = null;
        JSONObject signal = null;
        for (int i = 0; i < parsed.getJSONArray("nodes").size(); i++) {
            JSONObject item = parsed.getJSONArray("nodes").getJSONObject(i);
            if ("a1".equals(item.getString("id"))) {
                approve = item;
            }
            if ("sig1".equals(item.getString("id"))) {
                signal = item;
            }
        }
        assertNotNull(approve);
        assertNotNull(signal);
        assertEquals(2, approve.getJSONArray("slaLevels").size());
        assertEquals(24, approve.getIntValue("timeoutHours"));
        assertEquals("notify", approve.getString("timeoutAction"));
        assertEquals("cancel_order", approve.getString("boundarySignal"));
        assertEquals("e", approve.getString("boundaryTarget"));
        assertEquals("goods_received", signal.getString("signalName"));
    }

    @Test
    void rejectsSignalNodeWithoutName() {
        JSONObject wf = signalWorkflow();
        for (int i = 0; i < wf.getJSONArray("nodes").size(); i++) {
            JSONObject item = wf.getJSONArray("nodes").getJSONObject(i);
            if ("sig1".equals(item.getString("id"))) {
                item.put("signalName", "  ");
            }
        }
        Map<String, Object> result = service.normalize(wf);
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("信号名称"));
    }

    @Test
    void rejectsBoundarySignalWithoutTarget() {
        JSONObject wf = signalWorkflow();
        for (int i = 0; i < wf.getJSONArray("nodes").size(); i++) {
            JSONObject item = wf.getJSONArray("nodes").getJSONObject(i);
            if ("a1".equals(item.getString("id"))) {
                item.put("boundaryTarget", "ghost");
            }
        }
        Map<String, Object> result = service.normalize(wf);
        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("边界信号目标节点不存在"));
    }

    @Test
    void normalizesConditionExpressionAndRejectsBadSyntax() {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        JSONObject condition = node("c1", "condition", "组合条件");
        condition.put("expression", "amount > 5000 && days <= 3 || contains(title, '采购')");
        condition.put("expressionTarget", "a1");
        condition.put("defaultTarget", "e");
        nodes.add(condition);
        JSONObject approve = node("a1", "approve", "审批");
        approve.put("approvers", JSON.parseArray("[\"soli\"]"));
        nodes.add(approve);
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "c1"));
        edges.add(edge("a1", "e"));
        Map<String, Object> ok = service.normalize(workflow(nodes, edges));
        assertEquals(true, ok.get("success"), String.valueOf(ok.get("message")));
        JSONObject parsed = JSON.parseObject(String.valueOf(ok.get("workflowJson")));
        JSONObject saved = null;
        for (int i = 0; i < parsed.getJSONArray("nodes").size(); i++) {
            JSONObject item = parsed.getJSONArray("nodes").getJSONObject(i);
            if ("c1".equals(item.getString("id"))) {
                saved = item;
            }
        }
        assertNotNull(saved);
        assertEquals("amount > 5000 && days <= 3 || contains(title, '采购')", saved.getString("expression"));
        assertEquals("a1", saved.getString("expressionTarget"));

        condition.put("expression", "amount > ");
        Map<String, Object> bad = service.normalize(workflow(nodes, edges));
        assertEquals(false, bad.get("success"));
        assertTrue(String.valueOf(bad.get("message")).contains("表达式语法错误"));

        condition.put("expression", "amount > 5000");
        condition.put("expressionTarget", "ghost");
        Map<String, Object> missing = service.normalize(workflow(nodes, edges));
        assertEquals(false, missing.get("success"));
        assertTrue(String.valueOf(missing.get("message")).contains("表达式目标节点不存在"));
    }

    @Test
    void analyzeImpactDetectsNodeAndEdgeChanges() {
        String oldJson = JSON.toJSONString(validWorkflow());
        Map<String, Object> same = service.analyzeImpact(oldJson, oldJson);
        assertEquals(false, same.get("changed"));
        assertEquals(0, ((List<?>) same.get("addedNodes")).size());
        assertEquals(0, ((List<?>) same.get("removedNodes")).size());
        assertEquals(0, ((List<?>) same.get("changedNodes")).size());

        JSONObject next = validWorkflow();
        JSONArray nodes = next.getJSONArray("nodes");
        JSONArray kept = new JSONArray();
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject item = nodes.getJSONObject(i);
            if ("m1".equals(item.getString("id"))) {
                continue;
            }
            if ("a1".equals(item.getString("id"))) {
                item.put("name", "部门经理审批");
                item.put("approvers", JSON.parseArray("[\"role:4\"]"));
            }
            kept.add(item);
        }
        JSONObject added = node("a3", "approve", "财务复核");
        added.put("approvers", JSON.parseArray("[\"soli\"]"));
        kept.add(added);
        next.put("nodes", kept);
        JSONArray edges = next.getJSONArray("edges");
        JSONArray keptEdges = new JSONArray();
        for (int i = 0; i < edges.size(); i++) {
            JSONObject item = edges.getJSONObject(i);
            if ("m1".equals(item.getString("source"))) {
                continue;
            }
            keptEdges.add(item);
        }
        keptEdges.add(edge("a3", "e"));
        next.put("edges", keptEdges);

        Map<String, Object> impact = service.analyzeImpact(oldJson, JSON.toJSONString(next));
        assertEquals(true, impact.get("changed"));
        List<?> addedNodes = (List<?>) impact.get("addedNodes");
        List<?> removedNodes = (List<?>) impact.get("removedNodes");
        List<?> changedNodes = (List<?>) impact.get("changedNodes");
        assertEquals(1, addedNodes.size());
        assertEquals("a3", ((Map<?, ?>) addedNodes.get(0)).get("id"));
        assertEquals(1, removedNodes.size());
        assertEquals("m1", ((Map<?, ?>) removedNodes.get(0)).get("id"));
        assertEquals(1, changedNodes.size());
        assertEquals("a1", ((Map<?, ?>) changedNodes.get(0)).get("id"));
        assertTrue(((List<?>) ((Map<?, ?>) changedNodes.get(0)).get("changes")).size() >= 2);
        assertEquals(1, ((List<?>) impact.get("addedEdges")).size());
        assertEquals(1, ((List<?>) impact.get("removedEdges")).size());
    }

    private JSONObject scenarioWorkflow(String autoAction, String autoExpression, double delayHours) {
        JSONArray nodes = new JSONArray();
        nodes.add(node("s", "start", "开始"));
        JSONObject joint = node("j1", "joint", "依次审批");
        joint.put("approvers", JSON.parseArray("[\"soli\",\"小李父斯基\"]"));
        joint.put("mode", "seq");
        nodes.add(joint);
        JSONObject auto = node("auto1", "auto", "自动审批");
        auto.put("autoAction", autoAction);
        if (autoExpression != null) {
            auto.put("expression", autoExpression);
        }
        nodes.add(auto);
        JSONObject timer = node("t1", "timer", "等待公示");
        timer.put("delayHours", delayHours);
        nodes.add(timer);
        nodes.add(node("e", "end", "结束"));
        JSONArray edges = new JSONArray();
        edges.add(edge("s", "j1"));
        edges.add(edge("j1", "auto1"));
        edges.add(edge("auto1", "t1"));
        edges.add(edge("t1", "e"));
        return workflow(nodes, edges);
    }

    @Test
    void normalizesSequentialAutoAndTimerNodes() {
        Map<String, Object> result = service.normalize(scenarioWorkflow("approve", "amount <= 500", 2));
        assertEquals(true, result.get("success"), String.valueOf(result.get("message")));
        JSONObject parsed = JSON.parseObject(String.valueOf(result.get("workflowJson")));
        JSONObject joint = null;
        JSONObject auto = null;
        JSONObject timer = null;
        for (int i = 0; i < parsed.getJSONArray("nodes").size(); i++) {
            JSONObject item = parsed.getJSONArray("nodes").getJSONObject(i);
            if ("j1".equals(item.getString("id"))) {
                joint = item;
            }
            if ("auto1".equals(item.getString("id"))) {
                auto = item;
            }
            if ("t1".equals(item.getString("id"))) {
                timer = item;
            }
        }
        assertNotNull(joint);
        assertNotNull(auto);
        assertNotNull(timer);
        assertEquals("seq", joint.getString("mode"));
        assertEquals("approve", auto.getString("autoAction"));
        assertEquals("amount <= 500", auto.getString("expression"));
        assertEquals(2.0, timer.getDoubleValue("delayHours"), 0.001);

        Map<String, Object> badExpr = service.normalize(scenarioWorkflow("approve", "amount > ", 2));
        assertEquals(false, badExpr.get("success"));
        assertTrue(String.valueOf(badExpr.get("message")).contains("自动审批节点"));

        Map<String, Object> defaultDelay = service.normalize(scenarioWorkflow("reject", null, 0));
        assertEquals(true, defaultDelay.get("success"), String.valueOf(defaultDelay.get("message")));
        JSONObject parsedDelay = JSON.parseObject(String.valueOf(defaultDelay.get("workflowJson")));
        for (int i = 0; i < parsedDelay.getJSONArray("nodes").size(); i++) {
            JSONObject item = parsedDelay.getJSONArray("nodes").getJSONObject(i);
            if ("t1".equals(item.getString("id"))) {
                assertEquals(1.0, item.getDoubleValue("delayHours"), 0.001);
            }
            if ("auto1".equals(item.getString("id"))) {
                assertEquals("reject", item.getString("autoAction"));
            }
        }
    }

    @Test
    void simulatesSequentialAutoAndTimerNodes() {
        String wfJson = String.valueOf(service.normalize(scenarioWorkflow("approve", "amount <= 500", 2)).get("workflowJson"));
        Map<String, Object> values = new HashMap<>();
        values.put("amount", "300");
        Map<String, Object> hit = service.simulate(wfJson, values, new HashMap<>());
        assertEquals(true, hit.get("success"), String.valueOf(hit.get("message")));
        assertEquals(true, hit.get("approved"));
        List<?> steps = (List<?>) hit.get("steps");
        boolean hasSeq = false;
        boolean hasAutoPass = false;
        boolean hasTimer = false;
        for (Object item : steps) {
            Map<?, ?> step = (Map<?, ?>) item;
            String detail = String.valueOf(step.get("detail"));
            if ("approve".equals(step.get("action")) && detail.contains("依次审批")) {
                hasSeq = true;
            }
            if ("auto".equals(step.get("action")) && detail.contains("自动通过")) {
                hasAutoPass = true;
            }
            if ("timer".equals(step.get("action")) && detail.contains("等待 2 小时")) {
                hasTimer = true;
            }
        }
        assertTrue(hasSeq);
        assertTrue(hasAutoPass);
        assertTrue(hasTimer);

        values.put("amount", "1000");
        Map<String, Object> miss = service.simulate(wfJson, values, new HashMap<>());
        assertEquals(true, miss.get("approved"));
        boolean hasAutoSkip = false;
        for (Object item : (List<?>) miss.get("steps")) {
            Map<?, ?> step = (Map<?, ?>) item;
            if ("auto".equals(step.get("action")) && String.valueOf(step.get("detail")).contains("未命中条件表达式")) {
                hasAutoSkip = true;
            }
        }
        assertTrue(hasAutoSkip);

        String rejectJson = String.valueOf(service.normalize(scenarioWorkflow("reject", null, 1)).get("workflowJson"));
        Map<String, Object> rejected = service.simulate(rejectJson, values, new HashMap<>());
        assertEquals(true, rejected.get("rejected"));
        assertEquals(false, rejected.get("approved"));
    }
}
