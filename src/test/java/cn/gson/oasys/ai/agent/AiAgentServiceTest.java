package cn.gson.oasys.ai.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.dao.AiConversationPinRepository;
import cn.gson.oasys.ai.dao.AiConversationRepository;
import cn.gson.oasys.ai.dao.AiMessageRepository;
import cn.gson.oasys.ai.dao.AiPendingActionRepository;
import cn.gson.oasys.ai.entity.AiConversation;
import cn.gson.oasys.ai.entity.AiMessage;
import cn.gson.oasys.ai.entity.AiPendingAction;
import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;
import cn.gson.oasys.ai.llm.LlmToolCall;
import cn.gson.oasys.ai.service.BriefingService;
import cn.gson.oasys.ai.tool.AiTool;
import cn.gson.oasys.ai.tool.AiToolRegistry;
import cn.gson.oasys.ai.tool.OaToolSupport;
import cn.gson.oasys.ai.tool.ToolContext;
import cn.gson.oasys.ai.tool.ToolResult;
import cn.gson.oasys.model.entity.user.User;

class AiAgentServiceTest {

    private LlmClient llm;
    private AiToolRegistry registry;
    private AiConversationRepository conversationRepository;
    private AiMessageRepository messageRepository;
    private AiPendingActionRepository pendingActionRepository;
    private AiConversationPinRepository pinRepository;
    private BriefingService briefingService;
    private OaToolSupport support;
    private AiAgentService service;
    private List<AiMessage> messageStore;
    private User user;

    @BeforeEach
    void setUp() {
        llm = mock(LlmClient.class);
        registry = mock(AiToolRegistry.class);
        conversationRepository = mock(AiConversationRepository.class);
        messageRepository = mock(AiMessageRepository.class);
        pendingActionRepository = mock(AiPendingActionRepository.class);
        pinRepository = mock(AiConversationPinRepository.class);
        briefingService = mock(BriefingService.class);
        support = mock(OaToolSupport.class);

        user = new User();
        user.setUserId(5L);
        user.setUserName("soli");
        user.setRealName("小罗");
        when(support.user(5L)).thenReturn(user);

        messageStore = new ArrayList<>();
        when(conversationRepository.save(any(AiConversation.class))).thenAnswer(invocation -> {
            AiConversation conversation = invocation.getArgument(0);
            if (conversation.getId() == null) {
                conversation.setId(1L);
            }
            return conversation;
        });
        when(messageRepository.save(any(AiMessage.class))).thenAnswer(invocation -> {
            AiMessage message = invocation.getArgument(0);
            if (message.getId() == null) {
                message.setId((long) (messageStore.size() + 1));
            }
            messageStore.add(message);
            return message;
        });
        when(messageRepository.findByConversationIdOrderByIdAsc(anyLong()))
                .thenAnswer(invocation -> new ArrayList<>(messageStore));
        when(registry.definitions(any())).thenReturn(Collections.emptyList());

        service = new AiAgentService(llm, registry, conversationRepository, messageRepository,
                pendingActionRepository, pinRepository, briefingService, support);
    }

    private AiTool tool(String name, String label, boolean requiresConfirmation) {
        AiTool tool = mock(AiTool.class);
        when(tool.name()).thenReturn(name);
        when(tool.label()).thenReturn(label);
        when(tool.requiresConfirmation()).thenReturn(requiresConfirmation);
        return tool;
    }

    @Test
    void readToolLoopExecutesToolAndProducesFinalAnswer() {
        AiTool tool = tool("get_my_tasks", "查询我的任务", false);
        when(registry.get("get_my_tasks")).thenReturn(tool);
        when(registry.execute(eq("get_my_tasks"), any(ToolContext.class), any(JSONObject.class)))
                .thenReturn(ToolResult.success("找到 2 条待办任务", null));
        when(llm.chat(anyList(), anyList(), any()))
                .thenReturn(new LlmResponse("", List.of(new LlmToolCall("call_1", "get_my_tasks", "{}")), "tool_calls"))
                .thenReturn(new LlmResponse("你有 2 个待办任务。", Collections.emptyList(), "stop"));

        Map<String, Object> result = service.chat(5L, null, "我有哪些待办任务？");

        assertTrue((Boolean) result.get("success"));
        assertEquals("你有 2 个待办任务。", result.get("content"));
        verify(registry).execute(eq("get_my_tasks"), any(ToolContext.class), any(JSONObject.class));
        verify(llm, times(2)).chat(anyList(), anyList(), any());
        assertEquals(4, messageStore.size());
        assertEquals("user", messageStore.get(0).getRole());
        assertEquals("assistant", messageStore.get(1).getRole());
        assertTrue(messageStore.get(1).getToolCallsJson().contains("get_my_tasks"));
        assertEquals("tool", messageStore.get(2).getRole());
        assertEquals("call_1", messageStore.get(2).getToolCallId());
        assertEquals("assistant", messageStore.get(3).getRole());
        assertEquals("你有 2 个待办任务。", messageStore.get(3).getContent());
    }

    @Test
    void writeToolPausesForConfirmationWithoutExecuting() {
        AiTool tool = tool("create_leave_request", "发起请假申请", true);
        when(registry.get("create_leave_request")).thenReturn(tool);
        when(pendingActionRepository.save(any(AiPendingAction.class))).thenAnswer(invocation -> {
            AiPendingAction action = invocation.getArgument(0);
            action.setId(10L);
            return action;
        });
        String args = "{\"leave_type\":\"事假\",\"start_time\":\"2026-12-26 09:00\",\"end_time\":\"2026-12-26 12:00\",\"reason\":\"个人事务\"}";
        when(llm.chat(anyList(), anyList(), any()))
                .thenReturn(new LlmResponse("", List.of(new LlmToolCall("call_2", "create_leave_request", args)), "tool_calls"));

        Map<String, Object> result = service.chat(5L, null, "帮我请明天上午的假");

        assertFalse((Boolean) result.get("success"));
        assertEquals("操作等待确认", result.get("message"));
        verify(registry, never()).execute(anyString(), any(ToolContext.class), any(JSONObject.class));

        ArgumentCaptor<AiPendingAction> captor = ArgumentCaptor.forClass(AiPendingAction.class);
        verify(pendingActionRepository).save(captor.capture());
        AiPendingAction saved = captor.getValue();
        assertEquals(AiPendingAction.PENDING, saved.getStatus());
        assertEquals("create_leave_request", saved.getToolName());
        assertEquals("call_2", saved.getToolCallId());
        assertTrue(saved.getSummary().contains("事假 1.0 天"), "summary should compute missing days: " + saved.getSummary());

        assertEquals(3, messageStore.size());
        assertEquals("tool", messageStore.get(2).getRole());
        assertTrue(messageStore.get(2).getContent().contains("pending_confirmation"));
        assertTrue(messageStore.get(2).getContent().contains("10"));
    }

    @Test
    void confirmExecutesPendingActionAndContinuesConversation() {
        AiTool tool = tool("create_leave_request", "发起请假申请", true);
        when(registry.get("create_leave_request")).thenReturn(tool);
        when(registry.execute(eq("create_leave_request"), any(ToolContext.class), any(JSONObject.class)))
                .thenReturn(ToolResult.success("已提交请假申请 #26", Collections.singletonMap("processId", 26)));

        AiConversation conversation = new AiConversation(5L, "请假");
        conversation.setId(1L);
        AiPendingAction action = new AiPendingAction();
        action.setId(10L);
        action.setConversationId(1L);
        action.setUserId(5L);
        action.setToolName("create_leave_request");
        action.setToolCallId("call_2");
        action.setArgumentsJson("{\"leave_type\":\"事假\"}");
        action.setStatus(AiPendingAction.PENDING);
        action.setCreatedAt(new Date());
        AiMessage toolMessage = new AiMessage(1L, "tool", "{\"status\":\"pending_confirmation\"}");
        toolMessage.setToolCallId("call_2");

        when(pendingActionRepository.findById(10L)).thenReturn(Optional.of(action));
        when(conversationRepository.findById(1L)).thenReturn(Optional.of(conversation));
        when(messageRepository.findFirstByConversationIdAndToolCallIdOrderByIdDesc(1L, "call_2")).thenReturn(toolMessage);
        when(llm.chat(anyList(), anyList(), any()))
                .thenReturn(new LlmResponse("请假申请已提交，审批人是芳芳。", Collections.emptyList(), "stop"));

        Map<String, Object> result = service.confirm(5L, 10L, true);

        assertTrue((Boolean) result.get("success"));
        assertEquals(AiPendingAction.EXECUTED, result.get("status"));
        assertEquals("请假申请已提交，审批人是芳芳。", result.get("content"));
        assertEquals(AiPendingAction.EXECUTED, action.getStatus());
        assertTrue(toolMessage.getContent().contains("已提交请假申请 #26"));
        verify(registry).execute(eq("create_leave_request"), any(ToolContext.class), any(JSONObject.class));
    }

    @Test
    void cancelMarksActionCancelledWithoutExecuting() {
        AiTool tool = tool("create_leave_request", "发起请假申请", true);
        when(registry.get("create_leave_request")).thenReturn(tool);

        AiConversation conversation = new AiConversation(5L, "请假");
        conversation.setId(1L);
        AiPendingAction action = new AiPendingAction();
        action.setId(11L);
        action.setConversationId(1L);
        action.setUserId(5L);
        action.setToolName("create_leave_request");
        action.setToolCallId("call_3");
        action.setArgumentsJson("{}");
        action.setStatus(AiPendingAction.PENDING);
        action.setCreatedAt(new Date());
        AiMessage toolMessage = new AiMessage(1L, "tool", "{\"status\":\"pending_confirmation\"}");
        toolMessage.setToolCallId("call_3");

        when(pendingActionRepository.findById(11L)).thenReturn(Optional.of(action));
        when(conversationRepository.findById(1L)).thenReturn(Optional.of(conversation));
        when(messageRepository.findFirstByConversationIdAndToolCallIdOrderByIdDesc(1L, "call_3")).thenReturn(toolMessage);
        when(llm.chat(anyList(), anyList(), any()))
                .thenReturn(new LlmResponse("好的，已取消这次请假申请。", Collections.emptyList(), "stop"));

        Map<String, Object> result = service.confirm(5L, 11L, false);

        assertTrue((Boolean) result.get("success"));
        assertEquals(AiPendingAction.CANCELLED, action.getStatus());
        assertEquals("好的，已取消这次请假申请。", result.get("content"));
        assertTrue(toolMessage.getContent().contains("cancelled"));
        verify(registry, never()).execute(anyString(), any(ToolContext.class), any(JSONObject.class));
    }

    @Test
    void confirmRejectsActionOwnedByAnotherUser() {
        AiPendingAction action = new AiPendingAction();
        action.setId(12L);
        action.setUserId(99L);
        action.setStatus(AiPendingAction.PENDING);
        when(pendingActionRepository.findById(12L)).thenReturn(Optional.of(action));

        Map<String, Object> result = service.confirm(5L, 12L, true);

        assertFalse((Boolean) result.get("success"));
        assertEquals("待确认操作不存在", result.get("message"));
        verify(registry, never()).execute(anyString(), any(ToolContext.class), any(JSONObject.class));
    }

    @Test
    void briefingFallsBackToRuleBasedSummaryWhenLlmFails() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", "2026-12-25");
        data.put("user", Collections.singletonMap("name", "小罗"));
        data.put("tasks", Map.of("openCount", 2, "overdueCount", 1));
        data.put("pendingApprovals", Map.of("count", 3));
        data.put("schedules", Collections.emptyList());
        data.put("notices", Map.of("unread", 4));
        data.put("attendance", Map.of("todayRecords", Collections.emptyList()));
        when(briefingService.collect(5L)).thenReturn(data);
        when(llm.isConfigured()).thenReturn(true);
        when(llm.chat(anyList(), any(), any())).thenThrow(new RuntimeException("network down"));

        Map<String, Object> result = service.briefing(5L);

        assertEquals("rule", result.get("generatedBy"));
        String summary = String.valueOf(result.get("summary"));
        assertTrue(summary.contains("小罗"));
        assertTrue(summary.contains("2 项"));
        assertTrue(summary.contains("1 项已逾期"));
        assertTrue(summary.contains("3 项"));
    }
}
