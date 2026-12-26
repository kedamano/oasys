package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.ai.llm.LlmClient;
import cn.gson.oasys.ai.llm.LlmResponse;
import cn.gson.oasys.ai.tool.OaToolSupport;
import cn.gson.oasys.model.dao.processdao.BursementDao;
import cn.gson.oasys.model.dao.processdao.HolidayDao;
import cn.gson.oasys.model.dao.processdao.ProcessListDao;
import cn.gson.oasys.model.dao.processdao.ReviewedDao;
import cn.gson.oasys.model.entity.process.Bursement;
import cn.gson.oasys.model.entity.process.ProcessList;
import cn.gson.oasys.model.entity.process.Reviewed;
import cn.gson.oasys.model.entity.user.User;

class ApprovalCopilotServiceTest {

    private ProcessListDao processListDao;
    private ReviewedDao reviewedDao;
    private BursementDao bursementDao;
    private HolidayDao holidayDao;
    private KnowledgeService knowledgeService;
    private ExpenseControlService expenseControlService;
    private LlmClient llmClient;
    private OaToolSupport support;
    private ApprovalCopilotService service;

    private User approver;
    private User applicant;
    private ProcessList process;
    private Bursement bursement;

    @BeforeEach
    void setUp() {
        processListDao = mock(ProcessListDao.class);
        reviewedDao = mock(ReviewedDao.class);
        bursementDao = mock(BursementDao.class);
        holidayDao = mock(HolidayDao.class);
        knowledgeService = mock(KnowledgeService.class);
        expenseControlService = mock(ExpenseControlService.class);
        when(expenseControlService.checkProcessExpense(any(), any(), any())).thenReturn(Collections.emptyMap());
        llmClient = mock(LlmClient.class);
        support = mock(OaToolSupport.class);

        service = new ApprovalCopilotService();
        ReflectionTestUtils.setField(service, "processListDao", processListDao);
        ReflectionTestUtils.setField(service, "reviewedDao", reviewedDao);
        ReflectionTestUtils.setField(service, "bursementDao", bursementDao);
        ReflectionTestUtils.setField(service, "holidayDao", holidayDao);
        ReflectionTestUtils.setField(service, "knowledgeService", knowledgeService);
        ReflectionTestUtils.setField(service, "expenseControlService", expenseControlService);
        ReflectionTestUtils.setField(service, "llmClient", llmClient);
        ReflectionTestUtils.setField(service, "support", support);

        approver = new User();
        approver.setUserId(5L);
        approver.setRealName("小罗");
        applicant = new User();
        applicant.setUserId(2L);
        applicant.setRealName("盛如思");

        process = new ProcessList();
        process.setProcessId(3L);
        process.setTypeNmae("费用报销");
        process.setProcessName("车费");
        process.setProcessDescribe("打车");
        process.setStatusId(23L);
        process.setUserId(applicant);
        process.setApplyTime(new Date());

        bursement = new Bursement();
        bursement.setAllMoney(33.0);
        bursement.setAllinvoices(1);
        bursement.setTypeId(26L);

        when(support.user(5L)).thenReturn(approver);
        when(support.typeName(26L)).thenReturn("现金");
        when(processListDao.findById(3L)).thenReturn(Optional.of(process));
        when(reviewedDao.findByProIdAndUserId(3L, approver)).thenReturn(new Reviewed());
        when(bursementDao.findByProId(process)).thenReturn(bursement);
        when(processListDao.findByuserId(2L, PageRequest.of(0, 100))).thenReturn(new PageImpl<>(List.of(process)));
        when(knowledgeService.search(eq(5L), anyString(), eq(3)))
                .thenReturn(List.of(Map.of("title", "费用报销制度", "category", "财务制度", "snippet", "5000 元以上需总经理审批")));
    }

    @Test
    void ruleBasedAnalysisForSmallExpense() {
        when(llmClient.isConfigured()).thenReturn(false);

        Map<String, Object> result = service.analyze(5L, 3L);

        assertEquals(true, result.get("success"));
        assertEquals("rule", result.get("generatedBy"));
        @SuppressWarnings("unchecked")
        Map<String, Object> analysis = (Map<String, Object>) result.get("analysis");
        assertEquals("低", analysis.get("riskLevel"));
        assertEquals("建议批准", analysis.get("recommendation"));
        assertTrue(String.valueOf(analysis.get("summary")).contains("盛如思"));
        assertTrue(String.valueOf(analysis.get("policyBasis")).contains("费用报销制度"));
    }

    @Test
    void ruleBasedAnalysisFlagsHighAmount() {
        bursement.setAllMoney(6000.0);
        when(llmClient.isConfigured()).thenReturn(false);

        Map<String, Object> result = service.analyze(5L, 3L);

        @SuppressWarnings("unchecked")
        Map<String, Object> analysis = (Map<String, Object>) result.get("analysis");
        assertEquals("高", analysis.get("riskLevel"));
        assertEquals("建议补充材料", analysis.get("recommendation"));
    }

    @Test
    void usesLlmJsonAnalysisWhenAvailable() {
        when(llmClient.isConfigured()).thenReturn(true);
        String json = "{\"summary\":\"金额较小，材料齐全。\",\"riskLevel\":\"中\",\"risks\":[\"需核对票据\"],"
                + "\"policyBasis\":[\"费用报销制度\"],\"recommendation\":\"建议批准（关注风险点）\",\"adviceDraft\":\"同意，请附票据。\"}";
        when(llmClient.chat(anyList(), any(), any())).thenReturn(new LlmResponse(json, Collections.emptyList(), "stop"));

        Map<String, Object> result = service.analyze(5L, 3L);

        assertEquals("ai", result.get("generatedBy"));
        @SuppressWarnings("unchecked")
        Map<String, Object> analysis = (Map<String, Object>) result.get("analysis");
        assertEquals("中", analysis.get("riskLevel"));
        assertEquals("同意，请附票据。", analysis.get("adviceDraft"));
        assertTrue(String.valueOf(analysis.get("risks")).contains("需核对票据"));
    }

    @Test
    void rejectsUnrelatedUser() {
        when(reviewedDao.findByProIdAndUserId(3L, approver)).thenReturn(null);

        Map<String, Object> result = service.analyze(5L, 3L);

        assertFalse((Boolean) result.get("success"));
        assertEquals("无权查看该申请", result.get("message"));
    }
}
