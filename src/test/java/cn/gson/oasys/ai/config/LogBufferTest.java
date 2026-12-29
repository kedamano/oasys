package cn.gson.oasys.ai.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LogBufferTest {

    @BeforeEach
    void setUp() {
        LogBuffer.clear();
    }

    @Test
    void ignoresInfoAndDebugEntries() {
        LogBuffer.add("INFO", "cn.gson.oasys.Demo", "info line", System.currentTimeMillis());
        LogBuffer.add("DEBUG", "cn.gson.oasys.Demo", "debug line", System.currentTimeMillis());
        assertTrue(LogBuffer.recent(10).isEmpty());
    }

    @Test
    void keepsNewestFirstAndShortensLogger() {
        long now = System.currentTimeMillis();
        LogBuffer.add("WARN", "cn.gson.oasys.ai.service.PushService", "warn line", now);
        LogBuffer.add("ERROR", "cn.gson.oasys.ai.service.WorkflowService", "error line", now + 1000);
        List<Map<String, Object>> rows = LogBuffer.recent(10);
        assertEquals(2, rows.size());
        assertEquals("ERROR", rows.get(0).get("level"));
        assertEquals("WorkflowService", rows.get(0).get("logger"));
        assertEquals("error line", rows.get(0).get("message"));
        assertEquals("WARN", rows.get(1).get("level"));
        assertEquals("PushService", rows.get(1).get("logger"));
    }

    @Test
    void capsCapacityAndRespectsLimit() {
        long now = System.currentTimeMillis();
        for (int i = 0; i < 60; i++) {
            LogBuffer.add("WARN", "cn.gson.oasys.Demo", "line " + i, now + i);
        }
        assertEquals(50, LogBuffer.recent(100).size());
        assertEquals(5, LogBuffer.recent(5).size());
        assertEquals("line 59", LogBuffer.recent(1).get(0).get("message"));
    }

    @Test
    void truncatesLongMessagesAndNormalizesNewlines() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            sb.append('x');
        }
        LogBuffer.add("ERROR", "Demo", "第一行\n第二行 " + sb, System.currentTimeMillis());
        String message = String.valueOf(LogBuffer.recent(1).get(0).get("message"));
        assertFalse(message.contains("\n"));
        assertTrue(message.endsWith("..."));
        assertTrue(message.length() <= 303);
        assertTrue(message.startsWith("第一行 第二行"));
    }
}
