package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;

class WorkflowGenerationServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        @Override
        public List<Map<String, Object>> queryForList(String sql) {
            return queryForList(sql, new Object[0]);
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            List<Map<String, Object>> rows = new ArrayList<>();
            if (sql.contains("FROM aoa_user WHERE is_lock")) {
                rows.add(user("soli", "小罗"));
                rows.add(user("伊丽莎白", "芳芳"));
                rows.add(user("小李父斯基", "李明"));
            }
            return rows;
        }

        @Override
        public <T> List<T> queryForList(String sql, Class<T> elementType, Object... args) {
            List<T> rows = new ArrayList<>();
            if (sql.contains("aoa_dept d JOIN aoa_user")) {
                String dept = args.length > 0 ? String.valueOf(args[0]) : "";
                if ("人事部".equals(dept)) {
                    rows.add(elementType.cast("甄姬"));
                } else if ("财务部".equals(dept)) {
                    rows.add(elementType.cast("soli"));
                }
            } else if (sql.contains("aoa_role_")) {
                String role = args.length > 0 ? String.valueOf(args[0]) : "";
                if ("总经理".equals(role)) {
                    rows.add(elementType.cast("伊丽莎白"));
                }
            }
            return rows;
        }

        private Map<String, Object> user(String userName, String realName) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("user_name", userName);
            row.put("real_name", realName);
            return row;
        }
    }

    private LlmClient llmClient;
    private WorkflowGenerationService service;

    @BeforeEach
    void setUp() {
        llmClient = mock(LlmClient.class);
        when(llmClient.isConfigured()).thenReturn(false);
        service = new WorkflowGenerationService();
        ReflectionTestUtils.setField(service, "workflowService", new WorkflowService());
        ReflectionTestUtils.setField(service, "llmClient", llmClient);
        ReflectionTestUtils.setField(service, "jdbc", new FakeJdbc());
    }

    @SuppressWarnings("unchecked")
    private List<JSONObject> nodes(Map<String, Object> result) {
        JSONObject workflow = (JSONObject) result.get("workflow");
        assertNotNull(workflow);
        List<JSONObject> nodes = new ArrayList<>();
        JSONArray array = workflow.getJSONArray("nodes");
        for (int i = 0; i < array.size(); i++) {
            nodes.add(array.getJSONObject(i));
        }
        return nodes;
    }

    private List<JSONObject> nodesOfType(Map<String, Object> result, String type) {
        List<JSONObject> matched = new ArrayList<>();
        for (JSONObject node : nodes(result)) {
            if (type.equals(node.getString("type"))) {
                matched.add(node);
            }
        }
        return matched;
    }

    @Test
    void generatesLeaveFlowWithAdditiveThresholds() {
        Map<String, Object> result = service.suggest("员工请假3天以上需要部门经理审批，超过5天加总经理审批");

        assertEquals(true, result.get("success"));
        assertEquals("rule", result.get("generatedBy"));
        assertEquals("请假申请", result.get("name"));
        assertEquals("人事流程", result.get("category"));
        assertTrue(((List<?>) result.get("formFields")).size() >= 4);

        List<JSONObject> conditions = nodesOfType(result, "condition");
        assertEquals(2, conditions.size());
        JSONObject first = conditions.get(0);
        JSONObject firstCond = first.getJSONArray("conditions").getJSONObject(0);
        assertEquals("days", firstCond.getString("field"));
        assertEquals(">=", firstCond.getString("operator"));
        assertEquals("3", firstCond.getString("value"));
        JSONObject second = conditions.get(1);
        JSONObject secondCond = second.getJSONArray("conditions").getJSONObject(0);
        assertEquals("days", secondCond.getString("field"));
        assertEquals(">", secondCond.getString("operator"));
        assertEquals("5", secondCond.getString("value"));

        List<JSONObject> approves = nodesOfType(result, "approve");
        assertEquals(2, approves.size());
        assertEquals("leader", approves.get(0).getJSONArray("approvers").getString(0));
        assertEquals("role:总经理", approves.get(1).getJSONArray("approvers").getString(0));

        JSONObject workflow = (JSONObject) result.get("workflow");
        JSONArray edges = workflow.getJSONArray("edges");
        boolean approveToSecondCondition = false;
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            if (approves.get(0).getString("id").equals(edge.getString("source"))
                    && second.getString("id").equals(edge.getString("target"))) {
                approveToSecondCondition = true;
            }
        }
        assertTrue(approveToSecondCondition, "additive threshold should chain after the first approver");
        assertEquals(true, new WorkflowService().normalize(workflow).get("success"));
    }

    @Test
    void generatesPurchaseFlowWithRangeBranch() {
        Map<String, Object> result = service.suggest("采购1000元以下由部门经理审批，1000到5000元由财务经理审批，超过5000元由总经理审批");

        assertEquals(true, result.get("success"));
        assertEquals("采购申请", result.get("name"));
        List<JSONObject> conditions = nodesOfType(result, "condition");
        assertEquals(3, conditions.size());
        assertEquals("amount <= 1000", "amount " + conditions.get(0).getJSONArray("conditions").getJSONObject(0).getString("operator") + " "
                + conditions.get(0).getJSONArray("conditions").getJSONObject(0).getString("value"));
        assertEquals("amount >= 1000 && amount <= 5000", conditions.get(1).getString("expression"));
        assertEquals(">", conditions.get(2).getJSONArray("conditions").getJSONObject(0).getString("operator"));
        assertEquals("5000", conditions.get(2).getJSONArray("conditions").getJSONObject(0).getString("value"));

        List<Object> approvers = new ArrayList<>((List<?>) result.get("approvers"));
        assertTrue(approvers.contains("leader"));
        assertTrue(approvers.contains("deptleader:财务部"));
        assertTrue(approvers.contains("role:总经理"));
        assertEquals(true, new WorkflowService().normalize(result.get("workflow")).get("success"));
    }

    @Test
    void generatesOtherwiseDefaultBranch() {
        Map<String, Object> result = service.suggest("报销超过5000元由总经理审批，否则由部门经理审批");

        assertEquals(true, result.get("success"));
        assertEquals("费用报销", result.get("name"));
        List<JSONObject> conditions = nodesOfType(result, "condition");
        assertEquals(1, conditions.size());
        String defaultTarget = conditions.get(0).getString("defaultTarget");
        assertTrue(defaultTarget.startsWith("approve_"));
        List<JSONObject> approves = nodesOfType(result, "approve");
        assertEquals(2, approves.size());
        boolean foundDefault = false;
        for (JSONObject approve : approves) {
            if (defaultTarget.equals(approve.getString("id"))) {
                foundDefault = true;
                assertEquals("leader", approve.getJSONArray("approvers").getString(0));
            }
        }
        assertTrue(foundDefault);
        assertEquals(true, new WorkflowService().normalize(result.get("workflow")).get("success"));
    }

    @Test
    void generatesSequentialJointAndCc() {
        Map<String, Object> result = service.suggest("出差申请需要直属上级和财务经理依次审批，抄送人事");

        assertEquals(true, result.get("success"));
        assertEquals("出差申请", result.get("name"));
        List<JSONObject> joints = nodesOfType(result, "joint");
        assertEquals(1, joints.size());
        assertEquals("seq", joints.get(0).getString("mode"));
        assertEquals(Arrays.asList("leader", "deptleader:财务部"), joints.get(0).getJSONArray("approvers").toJavaList(String.class));
        List<JSONObject> ccs = nodesOfType(result, "cc");
        assertEquals(1, ccs.size());
        assertEquals(Collections.singletonList("甄姬"), ccs.get(0).getJSONArray("recipients").toJavaList(String.class));
        assertEquals(true, new WorkflowService().normalize(result.get("workflow")).get("success"));
    }

    @Test
    void usesLlmDraftWhenValid() {
        when(llmClient.isConfigured()).thenReturn(true);
        String json = "{\"name\":\"设备借用申请\",\"category\":\"行政流程\",\"description\":\"借用办公设备\","
                + "\"formFields\":[{\"key\":\"device\",\"label\":\"设备名称\",\"type\":\"text\",\"required\":true}],"
                + "\"workflow\":{\"nodes\":["
                + "{\"id\":\"s\",\"type\":\"start\",\"name\":\"开始\",\"x\":80,\"y\":260},"
                + "{\"id\":\"a1\",\"type\":\"approve\",\"name\":\"行政审批\",\"x\":330,\"y\":260,\"approvers\":[\"soli\"],\"mode\":\"single\"},"
                + "{\"id\":\"e\",\"type\":\"end\",\"name\":\"结束\",\"x\":580,\"y\":260}],"
                + "\"edges\":[{\"id\":\"e1\",\"source\":\"s\",\"target\":\"a1\"},{\"id\":\"e2\",\"source\":\"a1\",\"target\":\"e\"}]}}";
        when(llmClient.chat(anyList(), any(), any())).thenReturn(new LlmResponse(json, Collections.emptyList(), "stop"));

        Map<String, Object> result = service.suggest("借用设备需要审批");

        assertEquals(true, result.get("success"));
        assertEquals("ai", result.get("generatedBy"));
        assertEquals("设备借用申请", result.get("name"));
        assertEquals("行政流程", result.get("category"));
        assertEquals(Collections.singletonList("soli"), result.get("approvers"));
        assertEquals(3, nodes(result).size());
    }

    @Test
    void fallsBackToRulesWhenLlmDraftInvalid() {
        when(llmClient.isConfigured()).thenReturn(true);
        String json = "{\"name\":\"坏流程\",\"workflow\":{\"nodes\":[],\"edges\":[]}}";
        when(llmClient.chat(anyList(), any(), any())).thenReturn(new LlmResponse(json, Collections.emptyList(), "stop"));

        Map<String, Object> result = service.suggest("报销超过3000元由财务经理审批");

        assertEquals(true, result.get("success"));
        assertEquals("rule", result.get("generatedBy"));
        assertEquals("费用报销", result.get("name"));
        assertFalse(nodesOfType(result, "condition").isEmpty());
    }

    @Test
    void repairsLlmDraftWithAliasesAndNamedTargets() {
        when(llmClient.isConfigured()).thenReturn(true);
        String json = "{\"name\":\"报销审批\",\"formFields\":[{\"label\":\"金额\",\"type\":\"number\",\"required\":true}],"
                + "\"workflow\":{\"nodes\":["
                + "{\"id\":\"n1\",\"type\":\"approval\",\"name\":\"部门审批\",\"approvers\":[{\"name\":\"soli\"}]},"
                + "{\"id\":\"n2\",\"type\":\"decision\",\"name\":\"金额判断\",\"conditions\":[{\"field\":\"amount\",\"operator\":\">\",\"value\":\"5000\",\"target\":\"总经理审批\"}],\"defaultTarget\":\"结束\"},"
                + "{\"id\":\"n3\",\"type\":\"approval\",\"name\":\"总经理审批\",\"approvers\":[\"伊丽莎白\"]}],"
                + "\"edges\":[{\"source\":\"n1\",\"target\":\"n2\"},{\"source\":\"n3\",\"target\":\"结束\"}]}}";
        when(llmClient.chat(anyList(), any(), any())).thenReturn(new LlmResponse(json, Collections.emptyList(), "stop"));

        Map<String, Object> result = service.suggest("报销超过5000元需要总经理审批");

        assertEquals(true, result.get("success"));
        assertEquals("ai", result.get("generatedBy"));
        assertEquals("报销审批", result.get("name"));
        List<JSONObject> conditions = nodesOfType(result, "condition");
        assertEquals(1, conditions.size());
        assertEquals("n3", conditions.get(0).getJSONArray("conditions").getJSONObject(0).getString("target"));
        assertEquals("end_1", conditions.get(0).getString("defaultTarget"));
        assertEquals(true, new WorkflowService().normalize(result.get("workflow")).get("success"));
    }

    @Test
    void dropsUnsupportedNodeTypesAndBypassesEdges() {
        when(llmClient.isConfigured()).thenReturn(true);
        String json = "{\"name\":\"信息填写流程\",\"workflow\":{\"nodes\":["
                + "{\"id\":\"s\",\"type\":\"start\",\"name\":\"开始\",\"x\":80,\"y\":260},"
                + "{\"id\":\"i\",\"type\":\"input\",\"name\":\"输入信息\",\"x\":320,\"y\":260},"
                + "{\"id\":\"a1\",\"type\":\"approve\",\"name\":\"部门审批\",\"x\":560,\"y\":260,\"approvers\":[\"soli\"]},"
                + "{\"id\":\"e\",\"type\":\"end\",\"name\":\"结束\",\"x\":800,\"y\":260}],"
                + "\"edges\":[{\"source\":\"s\",\"target\":\"i\"},{\"source\":\"i\",\"target\":\"a1\"},{\"source\":\"a1\",\"target\":\"e\"}]}}";
        when(llmClient.chat(anyList(), any(), any())).thenReturn(new LlmResponse(json, Collections.emptyList(), "stop"));

        Map<String, Object> result = service.suggest("填写信息后由部门审批");

        assertEquals(true, result.get("success"));
        assertEquals("ai", result.get("generatedBy"));
        assertEquals(3, nodes(result).size());
        JSONObject workflow = (JSONObject) result.get("workflow");
        JSONArray edges = workflow.getJSONArray("edges");
        boolean bypassed = false;
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            if ("s".equals(edge.getString("source")) && "a1".equals(edge.getString("target"))) {
                bypassed = true;
            }
        }
        assertTrue(bypassed, "edges through unsupported nodes should be bypassed");
        assertEquals(true, new WorkflowService().normalize(workflow).get("success"));
    }

    @Test
    void repairsDanglingApprovalNodesAndMissingEnd() {
        when(llmClient.isConfigured()).thenReturn(true);
        String json = "{\"name\":\"采购审批\",\"workflow\":{\"nodes\":["
                + "{\"id\":\"s\",\"type\":\"start\",\"name\":\"开始\",\"x\":80,\"y\":260},"
                + "{\"id\":\"c1\",\"type\":\"condition\",\"name\":\"金额判断\",\"x\":320,\"y\":260,\"conditions\":[{\"field\":\"amount\",\"operator\":\">\",\"value\":\"5000\",\"target\":\"a2\"}],\"defaultTarget\":\"a1\"},"
                + "{\"id\":\"a1\",\"type\":\"approve\",\"name\":\"部门经理审批\",\"x\":500,\"y\":460,\"approvers\":[\"leader\"]},"
                + "{\"id\":\"a2\",\"type\":\"approve\",\"name\":\"总经理审批\",\"x\":500,\"y\":60,\"approvers\":[\"role:总经理\"]}],"
                + "\"edges\":[{\"source\":\"s\",\"target\":\"c1\"},{\"source\":\"a2\",\"target\":\"结束\"}]}}";
        when(llmClient.chat(anyList(), any(), any())).thenReturn(new LlmResponse(json, Collections.emptyList(), "stop"));

        Map<String, Object> result = service.suggest("采购超过5000元由总经理审批，否则由部门经理审批");

        assertEquals(true, result.get("success"));
        assertEquals("ai", result.get("generatedBy"));
        assertEquals(true, new WorkflowService().normalize(result.get("workflow")).get("success"));
        JSONObject workflow = (JSONObject) result.get("workflow");
        JSONArray edges = workflow.getJSONArray("edges");
        boolean a1ToEnd = false;
        for (int i = 0; i < edges.size(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            if ("a1".equals(edge.getString("source")) && "end_1".equals(edge.getString("target"))) {
                a1ToEnd = true;
            }
        }
        assertTrue(a1ToEnd, "dangling approval node should be connected to end");
    }

    @Test
    void rejectsEmptyDescription() {
        Map<String, Object> result = service.suggest("  ");

        assertEquals(false, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("请用一句话描述"));
    }

    @Test
    void resolvesNamedUserApprover() {
        Map<String, Object> result = service.suggest("请假申请由小罗审批");

        assertEquals(true, result.get("success"));
        List<JSONObject> approves = nodesOfType(result, "approve");
        assertEquals(1, approves.size());
        assertEquals("小罗", approves.get(0).getJSONArray("approvers").getString(0));
        assertEquals(true, new WorkflowService().normalize(result.get("workflow")).get("success"));
    }
}
