package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.dao.AiSubscriptionRepository;

class ReminderServiceTest {

    private ReminderService service;
    private Map<String, Object> briefingData;

    @BeforeEach
    void setUp() {
        service = new ReminderService();
        briefingData = new LinkedHashMap<>();
        BriefingService briefing = mock(BriefingService.class);
        when(briefing.collect(5L)).thenAnswer(invocation -> briefingData);
        AiSubscriptionRepository subscriptions = mock(AiSubscriptionRepository.class);
        when(subscriptions.findByUserIdOrderByIdDesc(5L)).thenReturn(new ArrayList<>());
        ReflectionTestUtils.setField(service, "briefingService", briefing);
        ReflectionTestUtils.setField(service, "subscriptionRepository", subscriptions);
    }

    @Test
    @SuppressWarnings("unchecked")
    void collectAddsAttendanceFixApprovalReminderForAdmins() {
        briefingData.put("pendingAttendanceFixes", mapOf("count", 2));
        List<Map<String, Object>> reminders = service.collect(5L);
        Map<String, Object> fixReminder = reminders.stream()
                .filter(item -> "attendance_fix".equals(item.get("type")))
                .findFirst().orElse(null);
        assertTrue(fixReminder != null);
        assertEquals("warning", fixReminder.get("level"));
        assertEquals("待你审批的补卡", fixReminder.get("title"));
        assertEquals("有 2 条补卡申请等待你处理，可在待办工作台直接通过或驳回", fixReminder.get("description"));
        assertEquals("/todo", fixReminder.get("route"));
    }

    @Test
    void collectSkipsAttendanceFixReminderWhenNonePending() {
        briefingData.put("pendingAttendanceFixes", mapOf("count", 0));
        List<Map<String, Object>> reminders = service.collect(5L);
        assertTrue(reminders.stream().noneMatch(item -> "attendance_fix".equals(item.get("type"))));
    }

    private Map<String, Object> mapOf(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return map;
    }
}
