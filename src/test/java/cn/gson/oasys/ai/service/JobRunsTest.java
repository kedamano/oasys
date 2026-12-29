package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JobRunsTest {

    @BeforeEach
    void setUp() {
        JobRuns.reset();
    }

    @AfterEach
    void tearDown() {
        JobRuns.reset();
    }

    @Test
    void markStoresLatestRunAndSnapshotReturnsNullForUnknownJob() {
        assertNull(JobRuns.snapshot("不存在的任务"));
        JobRuns.mark("智能采集", true, "抓取 3 条，新增 1 条", 120);
        Map<String, Object> run = JobRuns.snapshot("智能采集");
        assertNotNull(run);
        assertEquals(true, run.get("ok"));
        assertEquals("抓取 3 条，新增 1 条", run.get("detail"));
        assertEquals(120L, run.get("durationMs"));
        assertFalse(String.valueOf(run.get("lastRunAt")).isEmpty());
    }

    @Test
    void markOverwritesPreviousRunAndTruncatesDetail() {
        JobRuns.mark("待办提醒推送", true, "已处理 3 人", 50);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 300; i++) {
            sb.append('错');
        }
        JobRuns.mark("待办提醒推送", false, sb.toString(), -5);
        Map<String, Object> run = JobRuns.snapshot("待办提醒推送");
        assertEquals(false, run.get("ok"));
        assertEquals(0L, run.get("durationMs"));
        assertEquals(200, String.valueOf(run.get("detail")).length());
        assertTrue(JobRuns.snapshot("待办提醒推送").get("detail").toString().startsWith("错错错"));
    }

    @Test
    void blankNameIsIgnored() {
        JobRuns.mark("", true, "ignored");
        JobRuns.mark(null, true, "ignored");
        assertNull(JobRuns.snapshot(""));
    }
}
