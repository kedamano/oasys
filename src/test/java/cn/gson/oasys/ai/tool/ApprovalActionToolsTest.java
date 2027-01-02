package cn.gson.oasys.ai.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.ApprovalActionService;

class ApprovalActionToolsTest {

    private ApprovalActionService service;
    private WithdrawProcessTool withdrawTool;
    private TransferProcessTool transferTool;
    private AddApproverTool addApproverTool;
    private UrgeProcessTool urgeTool;
    private DelegateApprovalTool delegateTool;
    private CancelDelegationTool cancelTool;
    private GetMyDelegationsTool delegationsTool;
    private final ToolContext context = new ToolContext(4L, null, "李明");

    @BeforeEach
    void setUp() {
        service = mock(ApprovalActionService.class);
        withdrawTool = new WithdrawProcessTool();
        transferTool = new TransferProcessTool();
        addApproverTool = new AddApproverTool();
        urgeTool = new UrgeProcessTool();
        delegateTool = new DelegateApprovalTool();
        cancelTool = new CancelDelegationTool();
        delegationsTool = new GetMyDelegationsTool();
        ReflectionTestUtils.setField(withdrawTool, "approvalActionService", service);
        ReflectionTestUtils.setField(transferTool, "approvalActionService", service);
        ReflectionTestUtils.setField(addApproverTool, "approvalActionService", service);
        ReflectionTestUtils.setField(urgeTool, "approvalActionService", service);
        ReflectionTestUtils.setField(delegateTool, "approvalActionService", service);
        ReflectionTestUtils.setField(cancelTool, "approvalActionService", service);
        ReflectionTestUtils.setField(delegationsTool, "approvalActionService", service);
    }

    private Map<String, Object> ok(String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("message", message);
        return result;
    }

    private Map<String, Object> fail(String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", false);
        result.put("message", message);
        return result;
    }

    @Test
    void writeToolsRequireConfirmationAndDelegationsIsReadOnly() {
        assertTrue(withdrawTool.requiresConfirmation());
        assertTrue(transferTool.requiresConfirmation());
        assertTrue(addApproverTool.requiresConfirmation());
        assertTrue(urgeTool.requiresConfirmation());
        assertTrue(delegateTool.requiresConfirmation());
        assertTrue(cancelTool.requiresConfirmation());
        assertFalse(delegationsTool.requiresConfirmation());
        assertEquals("withdraw_process", withdrawTool.name());
        assertEquals("transfer_process", transferTool.name());
        assertEquals("add_approver", addApproverTool.name());
        assertEquals("urge_process", urgeTool.name());
        assertEquals("delegate_approval", delegateTool.name());
        assertEquals("cancel_delegation", cancelTool.name());
        assertEquals("get_my_delegations", delegationsTool.name());
    }

    @Test
    void withdrawValidatesArgumentsAndDelegates() {
        assertEquals("请提供流程 ID 或申请标题关键词", withdrawTool.execute(context, new JSONObject()).getError());

        JSONObject badId = new JSONObject();
        badId.put("process_id", "abc");
        assertEquals("流程 ID 格式不正确", withdrawTool.execute(context, badId).getError());

        when(service.withdraw(4L, null, "年假")).thenReturn(ok("已撤回申请「年假申请」"));
        JSONObject byTitle = new JSONObject();
        byTitle.put("title", "年假");
        ToolResult result = withdrawTool.execute(context, byTitle);
        assertTrue(result.isSuccess());
        assertEquals("已撤回申请「年假申请」", result.getSummary());
        verify(service).withdraw(4L, null, "年假");

        when(service.withdraw(4L, 84L, "")).thenReturn(fail("当前状态不可撤回，仅未处理的申请可撤回"));
        JSONObject byId = new JSONObject();
        byId.put("process_id", 84);
        ToolResult failed = withdrawTool.execute(context, byId);
        assertFalse(failed.isSuccess());
        assertEquals("当前状态不可撤回，仅未处理的申请可撤回", failed.getError());
    }

    @Test
    @SuppressWarnings("unchecked")
    void transferPassesTargetAndAdvice() {
        JSONObject missingTarget = new JSONObject();
        missingTarget.put("process_id", 84);
        assertEquals("缺少必填参数: to_user", transferTool.execute(context, missingTarget).getError());

        when(service.transfer(eq(4L), eq(84L), eq(""), any(Map.class))).thenReturn(ok("已转办给 小罗"));
        JSONObject args = new JSONObject();
        args.put("process_id", 84);
        args.put("to_user", "小罗");
        args.put("advice", "出差期间请代为处理");
        ToolResult result = transferTool.execute(context, args);
        assertTrue(result.isSuccess());
        assertEquals("已转办给 小罗", result.getSummary());

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(service).transfer(eq(4L), eq(84L), eq(""), body.capture());
        assertEquals("小罗", body.getValue().get("toUserName"));
        assertEquals("出差期间请代为处理", body.getValue().get("advice"));

        when(service.transfer(eq(4L), isNull(), eq("年假"), any(Map.class))).thenReturn(fail("该申请不在你的待审批列表中"));
        JSONObject byTitle = new JSONObject();
        byTitle.put("title", "年假");
        byTitle.put("to_user", "小罗");
        ToolResult failed = transferTool.execute(context, byTitle);
        assertFalse(failed.isSuccess());
        assertEquals("该申请不在你的待审批列表中", failed.getError());
    }

    @Test
    @SuppressWarnings("unchecked")
    void addApproverValidatesAndDelegates() {
        JSONObject missingTarget = new JSONObject();
        missingTarget.put("process_id", 84);
        assertEquals("缺少必填参数: to_user", addApproverTool.execute(context, missingTarget).getError());

        when(service.addApprover(eq(4L), eq(84L), eq(""), any(Map.class))).thenReturn(ok("已加签 小罗 协办审批"));
        JSONObject args = new JSONObject();
        args.put("process_id", 84);
        args.put("to_user", "小罗");
        ToolResult result = addApproverTool.execute(context, args);
        assertTrue(result.isSuccess());
        assertEquals("已加签 小罗 协办审批", result.getSummary());

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(service).addApprover(eq(4L), eq(84L), eq(""), body.capture());
        assertEquals("小罗", body.getValue().get("toUserName"));

        JSONObject noTarget = new JSONObject();
        noTarget.put("title", "年假");
        assertEquals("缺少必填参数: to_user", addApproverTool.execute(context, noTarget).getError());
    }

    @Test
    void urgeResolvesTitleAndSurfacesErrors() {
        JSONObject missing = new JSONObject();
        assertEquals("请提供流程 ID 或申请标题关键词", urgeTool.execute(context, missing).getError());

        when(service.urge(4L, 84L, "")).thenReturn(ok("已催办 2 位审批人"));
        JSONObject args = new JSONObject();
        args.put("process_id", 84);
        ToolResult result = urgeTool.execute(context, args);
        assertTrue(result.isSuccess());
        assertEquals("已催办 2 位审批人", result.getSummary());

        when(service.urge(4L, null, "报销")).thenReturn(fail("1 小时内已催办过该申请，请稍后再试"));
        JSONObject byTitle = new JSONObject();
        byTitle.put("title", "报销");
        ToolResult failed = urgeTool.execute(context, byTitle);
        assertFalse(failed.isSuccess());
        assertEquals("1 小时内已催办过该申请，请稍后再试", failed.getError());
    }

    @Test
    @SuppressWarnings("unchecked")
    void delegateApprovalValidatesAndBuildsBody() {
        JSONObject empty = new JSONObject();
        assertEquals("缺少必填参数: delegate_user", delegateTool.execute(context, empty).getError());

        JSONObject missingTime = new JSONObject();
        missingTime.put("delegate_user", "小罗");
        assertEquals("请填写委托开始和结束时间", delegateTool.execute(context, missingTime).getError());

        when(service.createDelegation(eq(4L), any(Map.class))).thenReturn(ok("已委托 小罗 在 2027-01-03 00:00 ~ 2027-01-05 23:59 代为审批"));
        JSONObject args = new JSONObject();
        args.put("delegate_user", "小罗");
        args.put("start_time", "2027-01-03");
        args.put("end_time", "2027-01-05");
        args.put("type_name", "请假申请");
        ToolResult result = delegateTool.execute(context, args);
        assertTrue(result.isSuccess());
        assertTrue(result.getSummary().contains("已委托 小罗"));

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(service).createDelegation(eq(4L), body.capture());
        assertEquals("小罗", body.getValue().get("delegateUserName"));
        assertEquals("2027-01-03", body.getValue().get("startTime"));
        assertEquals("2027-01-05", body.getValue().get("endTime"));
        assertEquals("请假申请", body.getValue().get("typeName"));

        when(service.createDelegation(eq(4L), any(Map.class))).thenReturn(fail("该时间段已有生效的审批委托，请先删除或调整时间"));
        ToolResult failed = delegateTool.execute(context, args);
        assertFalse(failed.isSuccess());
        assertEquals("该时间段已有生效的审批委托，请先删除或调整时间", failed.getError());
    }

    @Test
    void cancelDelegationValidatesId() {
        assertEquals("缺少必填参数: delegation_id", cancelTool.execute(context, new JSONObject()).getError());

        JSONObject badId = new JSONObject();
        badId.put("delegation_id", "x");
        assertEquals("委托 ID 格式不正确", cancelTool.execute(context, badId).getError());

        when(service.deleteDelegation(4L, 501L)).thenReturn(ok("已取消委托"));
        JSONObject args = new JSONObject();
        args.put("delegation_id", 501);
        ToolResult result = cancelTool.execute(context, args);
        assertTrue(result.isSuccess());
        assertEquals("已取消委托", result.getSummary());

        when(service.deleteDelegation(4L, 502L)).thenReturn(fail("委托不存在"));
        JSONObject missing = new JSONObject();
        missing.put("delegation_id", 502);
        ToolResult failed = cancelTool.execute(context, missing);
        assertFalse(failed.isSuccess());
        assertEquals("委托不存在", failed.getError());
    }

    @Test
    void getMyDelegationsSummarizesCounts() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> mine = new ArrayList<>();
        mine.add(new LinkedHashMap<>(Map.of("id", 501, "name", "小罗")));
        List<Map<String, Object>> toMe = new ArrayList<>();
        result.put("success", true);
        result.put("delegations", mine);
        result.put("toMe", toMe);
        when(service.delegations(4L)).thenReturn(result);

        ToolResult toolResult = delegationsTool.execute(context, new JSONObject());
        assertTrue(toolResult.isSuccess());
        assertEquals("我设置的审批委托 1 条，委托给我的 0 条", toolResult.getSummary());
        verify(service).delegations(4L);
    }
}
