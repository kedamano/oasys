package cn.gson.oasys.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.User;

class ApprovalActionServiceTest {

    static class FakeJdbc extends JdbcTemplate {
        final List<Map<String, Object>> processes = new ArrayList<>();
        final List<Map<String, Object>> reviews = new ArrayList<>();
        final List<Map<String, Object>> reviewers = new ArrayList<>();
        final List<Map<String, Object>> instances = new ArrayList<>();
        final List<Map<String, Object>> nodeTasks = new ArrayList<>();
        final List<Map<String, Object>> delegationsMine = new ArrayList<>();
        final List<Map<String, Object>> delegationsToMe = new ArrayList<>();
        final List<String> updates = new ArrayList<>();
        final List<Object[]> updateArgs = new ArrayList<>();
        int workflowRunning = 0;
        int urgeRecent = 0;
        int delegationOverlap = 0;
        int deleteRows = 1;
        long lastInsertId = 501L;

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            if (sql.contains("FROM aoa_process_list p WHERE p.process_user_id = ?")) {
                long userId = ((Number) args[0]).longValue();
                String keyword = String.valueOf(args[1]).replace("%", "");
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Map<String, Object> p : processes) {
                    if (toLong(p.get("process_user_id")) == userId
                            && isOpen(p.get("status_id"))
                            && String.valueOf(p.get("process_name")).contains(keyword)) {
                        rows.add(p);
                    }
                }
                return rows;
            }
            if (sql.contains("JOIN aoa_reviewed r ON r.pro_id = p.process_id")) {
                long userId = ((Number) args[0]).longValue();
                String keyword = String.valueOf(args[1]).replace("%", "");
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Map<String, Object> p : processes) {
                    if (!isOpen(p.get("status_id")) || !String.valueOf(p.get("process_name")).contains(keyword)) {
                        continue;
                    }
                    for (Map<String, Object> r : reviews) {
                        if (toLong(r.get("pro_id")) == toLong(p.get("process_id"))
                                && toLong(r.get("user_id")) == userId && toLong(r.get("status_id")) == 23L) {
                            rows.add(p);
                            break;
                        }
                    }
                }
                return rows;
            }
            if (sql.contains("FROM aoa_process_list WHERE process_id = ?")) {
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Map<String, Object> p : processes) {
                    if (toLong(p.get("process_id")) == ((Number) args[0]).longValue()) {
                        rows.add(p);
                    }
                }
                return rows;
            }
            if (sql.contains("FROM aoa_reviewed WHERE pro_id = ? AND user_id = ? AND status_id = 23")) {
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Map<String, Object> r : reviews) {
                    if (toLong(r.get("pro_id")) == ((Number) args[0]).longValue()
                            && toLong(r.get("user_id")) == ((Number) args[1]).longValue()
                            && toLong(r.get("status_id")) == 23L) {
                        rows.add(r);
                    }
                }
                return rows;
            }
            if (sql.contains("FROM aoa_reviewed r LEFT JOIN aoa_user")) {
                return reviewers;
            }
            if (sql.contains("FROM ai_workflow_instance")) {
                return instances;
            }
            if (sql.contains("FROM ai_workflow_task")) {
                return nodeTasks;
            }
            if (sql.contains("FROM ai_approval_delegation d")) {
                return sql.contains("WHERE d.user_id = ?") ? delegationsMine : delegationsToMe;
            }
            return new ArrayList<>();
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType) {
            return queryForObject(sql, requiredType, new Object[0]);
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (sql.contains("FROM ai_workflow_instance")) {
                return requiredType.cast(Integer.valueOf(workflowRunning));
            }
            if (sql.contains("FROM aoa_reviewed")) {
                int count = 0;
                for (Map<String, Object> r : reviews) {
                    if (toLong(r.get("pro_id")) == ((Number) args[0]).longValue()
                            && toLong(r.get("user_id")) == ((Number) args[1]).longValue()
                            && toLong(r.get("status_id")) == 23L) {
                        count++;
                    }
                }
                return requiredType.cast(Integer.valueOf(count));
            }
            if (sql.contains("FROM ai_approval_urge")) {
                return requiredType.cast(Integer.valueOf(urgeRecent));
            }
            if (sql.contains("FROM ai_approval_delegation")) {
                return requiredType.cast(Integer.valueOf(delegationOverlap));
            }
            if (sql.contains("LAST_INSERT_ID()")) {
                return requiredType.cast(Long.valueOf(lastInsertId));
            }
            return null;
        }

        @Override
        public int update(String sql, Object... args) {
            updates.add(sql);
            updateArgs.add(args);
            if (sql.startsWith("DELETE FROM ai_approval_delegation")) {
                return deleteRows;
            }
            return 1;
        }

        private boolean isOpen(Object status) {
            long value = toLong(status);
            return value == 23L || value == 24L;
        }

        private long toLong(Object value) {
            return value instanceof Number ? ((Number) value).longValue() : 0L;
        }
    }

    private FakeJdbc jdbc;
    private UserDao userDao;
    private EvidenceService evidenceService;
    private WorkflowService workflowService;
    private ApprovalActionService service;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        userDao = mock(UserDao.class);
        evidenceService = mock(EvidenceService.class);
        workflowService = mock(WorkflowService.class);
        service = new ApprovalActionService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        ReflectionTestUtils.setField(service, "userDao", userDao);
        ReflectionTestUtils.setField(service, "evidenceService", evidenceService);
        ReflectionTestUtils.setField(service, "workflowService", workflowService);

        when(userDao.findByUserName("李明")).thenReturn(user(4L, "李明", "liming"));
        when(userDao.findByUserName("小罗")).thenReturn(user(5L, "小罗", "soli"));
        when(userDao.findByUserName("不存在")).thenReturn(null);
        when(userDao.findbyUserNameLike(eq("不存在"), any())).thenReturn(new PageImpl<>(new ArrayList<>()));
        when(userDao.findById(4L)).thenReturn(Optional.of(user(4L, "李明", "liming")));
        when(userDao.findById(5L)).thenReturn(Optional.of(user(5L, "小罗", "soli")));
    }

    private User user(Long id, String realName, String userName) {
        User user = new User();
        user.setUserId(id);
        user.setRealName(realName);
        user.setUserName(userName);
        return user;
    }

    private Map<String, Object> process(long id, long owner, long status, String name, String type) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("process_id", id);
        row.put("process_name", name);
        row.put("type_name", type);
        row.put("status_id", status);
        row.put("process_user_id", owner);
        row.put("shenuser", "李明");
        row.put("apply_time", Timestamp.valueOf(LocalDateTime.now().minusHours(30)));
        return row;
    }

    private Map<String, Object> review(long id, long proId, long userId, long statusId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("reviewed_id", id);
        row.put("pro_id", proId);
        row.put("user_id", userId);
        row.put("status_id", statusId);
        return row;
    }

    private boolean hasUpdate(String fragment) {
        return jdbc.updates.stream().anyMatch(sql -> sql.contains(fragment));
    }

    private boolean hasUpdateArg(String fragment, Object expected) {
        for (int i = 0; i < jdbc.updates.size(); i++) {
            if (!jdbc.updates.get(i).contains(fragment)) {
                continue;
            }
            for (Object arg : jdbc.updateArgs.get(i)) {
                if (expected.equals(arg)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void withdrawOwnPendingProcess() {
        jdbc.processes.add(process(84, 5L, 23L, "年假申请", "请假申请"));
        Map<String, Object> result = service.withdraw(5L, 84L, null);
        assertEquals(true, result.get("success"));
        assertEquals(84L, result.get("processId"));
        assertEquals("年假申请", result.get("title"));
        assertTrue(String.valueOf(result.get("message")).contains("已撤回申请「年假申请」"));
        assertTrue(hasUpdate("UPDATE aoa_process_list SET status_id = 30"));
        assertTrue(hasUpdate("INSERT INTO aoa_reviewed"));
        assertTrue(hasUpdateArg("INSERT INTO aoa_reviewed", 84L));
        assertTrue(hasUpdateArg("INSERT INTO aoa_reviewed", 5L));
        verify(evidenceService).record(eq("process"), eq(84L), eq("年假申请"), anyString(), eq(5L));
    }

    @Test
    void withdrawRejectsOtherUsersAndProcessedApplications() {
        jdbc.processes.add(process(84, 4L, 23L, "年假申请", "请假申请"));
        Map<String, Object> others = service.withdraw(5L, 84L, null);
        assertEquals(false, others.get("success"));
        assertEquals("只能撤回自己发起的申请", others.get("message"));

        jdbc.processes.add(process(85, 5L, 25L, "已批准申请", "请假申请"));
        Map<String, Object> processed = service.withdraw(5L, 85L, null);
        assertEquals(false, processed.get("success"));
        assertEquals("当前状态不可撤回，仅未处理的申请可撤回", processed.get("message"));
    }

    @Test
    void withdrawAndUrgeResolveByTitleKeyword() {
        jdbc.processes.add(process(84, 5L, 23L, "年假申请", "请假申请"));
        Map<String, Object> byTitle = service.withdraw(5L, null, "年假");
        assertEquals(true, byTitle.get("success"));
        assertEquals(84L, byTitle.get("processId"));

        Map<String, Object> missing = service.withdraw(5L, null, "不存在的申请");
        assertEquals(false, missing.get("success"));
        assertTrue(String.valueOf(missing.get("message")).contains("没有找到匹配的待处理申请"));

        Map<String, Object> noArgs = service.withdraw(5L, null, "");
        assertEquals(false, noArgs.get("success"));
        assertTrue(String.valueOf(noArgs.get("message")).contains("请提供流程申请 ID 或标题关键词"));

        jdbc.processes.add(process(85, 5L, 23L, "年假申请（补）", "请假申请"));
        Map<String, Object> ambiguous = service.withdraw(5L, null, "年假");
        assertEquals(false, ambiguous.get("success"));
        assertTrue(String.valueOf(ambiguous.get("message")).contains("找到多个匹配的申请"));
        assertTrue(String.valueOf(ambiguous.get("message")).contains("年假申请"));
    }

    @Test
    void withdrawCancelsRunningWorkflow() {
        jdbc.processes.add(process(84, 5L, 24L, "年假申请", "请假申请"));
        jdbc.workflowRunning = 1;
        Map<String, Object> result = service.withdraw(5L, 84L, null);
        assertEquals(true, result.get("success"));
        verify(workflowService).cancel(84L, 5L);
    }

    @Test
    void transferPendingApprovalToColleague() {
        jdbc.processes.add(process(84, 5L, 23L, "年假申请", "请假申请"));
        jdbc.reviews.add(review(1, 84L, 4L, 23L));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("toUserName", "小罗");
        body.put("advice", "出差期间请代为处理");
        Map<String, Object> result = service.transfer(4L, 84L, null, body);
        assertEquals(true, result.get("success"));
        assertEquals(84L, result.get("processId"));
        assertEquals("小罗", result.get("targetName"));
        assertEquals("已转办给 小罗", result.get("message"));
        assertTrue(hasUpdate("UPDATE aoa_reviewed SET status_id = 31"));
        assertTrue(hasUpdateArg("UPDATE aoa_reviewed SET status_id = 31", "转办给 小罗：出差期间请代为处理"));
        assertTrue(hasUpdate("INSERT INTO aoa_reviewed"));
        assertTrue(hasUpdate("UPDATE ai_workflow_task SET assignee_id"));
        assertTrue(hasUpdateArg("UPDATE aoa_process_list SET shenuser = ?", "小罗"));
    }

    @Test
    void transferValidatesTargetAndPendingReview() {
        jdbc.processes.add(process(84, 5L, 23L, "年假申请", "请假申请"));
        jdbc.reviews.add(review(1, 84L, 4L, 23L));

        Map<String, Object> selfBody = new LinkedHashMap<>();
        selfBody.put("toUserName", "李明");
        assertEquals("不能转办给自己", service.transfer(4L, 84L, null, selfBody).get("message"));

        Map<String, Object> unknownBody = new LinkedHashMap<>();
        unknownBody.put("toUserName", "不存在");
        assertEquals("未找到转办对象，请填写正确的账号或姓名", service.transfer(4L, 84L, null, unknownBody).get("message"));

        Map<String, Object> noReview = new LinkedHashMap<>();
        noReview.put("toUserName", "小罗");
        assertEquals("该申请不在你的待审批列表中", service.transfer(5L, 84L, null, noReview).get("message"));

        jdbc.reviews.add(review(2, 84L, 5L, 23L));
        assertEquals("小罗 已经是该申请的待审批人", service.transfer(4L, 84L, null, noReview).get("message"));
    }

    @Test
    void addApproverCreatesWorkflowTask() {
        jdbc.processes.add(process(84, 5L, 23L, "年假申请", "请假申请"));
        jdbc.reviews.add(review(1, 84L, 4L, 23L));
        jdbc.workflowRunning = 1;
        Map<String, Object> instance = new LinkedHashMap<>();
        instance.put("id", 9L);
        instance.put("current_node_ids", "n1");
        jdbc.instances.add(instance);
        Map<String, Object> nodeTask = new LinkedHashMap<>();
        nodeTask.put("node_name", "经理审批");
        nodeTask.put("node_type", "approval");
        jdbc.nodeTasks.add(nodeTask);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("toUserName", "小罗");
        Map<String, Object> result = service.addApprover(4L, 84L, null, body);
        assertEquals(true, result.get("success"));
        assertEquals("已加签 小罗 协办审批", result.get("message"));
        assertTrue(hasUpdateArg("INSERT INTO aoa_reviewed", 5L));
        assertTrue(hasUpdateArg("INSERT INTO ai_workflow_task", 5L));
        assertTrue(hasUpdateArg("UPDATE aoa_process_list SET shenuser = ?", "李明;小罗"));
    }

    @Test
    void addApproverValidatesTarget() {
        jdbc.processes.add(process(84, 5L, 23L, "年假申请", "请假申请"));
        jdbc.reviews.add(review(1, 84L, 4L, 23L));
        Map<String, Object> selfBody = new LinkedHashMap<>();
        selfBody.put("toUserName", "李明");
        assertEquals("不能加签给自己", service.addApprover(4L, 84L, null, selfBody).get("message"));

        Map<String, Object> noReview = new LinkedHashMap<>();
        noReview.put("toUserName", "小罗");
        assertEquals("只有当前审批人可以加签", service.addApprover(5L, 84L, null, noReview).get("message"));

        jdbc.reviews.add(review(2, 84L, 5L, 23L));
        assertEquals("小罗 已经是该申请的待审批人", service.addApprover(4L, 84L, null, noReview).get("message"));
    }

    @Test
    void urgeNotifiesPendingReviewersWithHourlyLimit() {
        jdbc.processes.add(process(84, 5L, 23L, "年假申请", "请假申请"));
        Map<String, Object> reviewerA = new LinkedHashMap<>();
        reviewerA.put("user_id", 4L);
        reviewerA.put("real_name", "李明");
        Map<String, Object> reviewerB = new LinkedHashMap<>();
        reviewerB.put("user_id", 6L);
        reviewerB.put("real_name", "芳芳");
        jdbc.reviewers.addAll(Arrays.asList(reviewerA, reviewerB));

        Map<String, Object> result = service.urge(5L, 84L, null);
        assertEquals(true, result.get("success"));
        assertEquals(2, result.get("urged"));
        assertEquals("已催办 2 位审批人", result.get("message"));
        assertTrue(hasUpdateArg("INSERT INTO aoa_notice_list", "【催办】小罗 催办「年假申请」"));
        assertTrue(hasUpdateArg("INSERT INTO aoa_notice_user_relation", 4L));
        assertTrue(hasUpdateArg("INSERT INTO aoa_notice_user_relation", 6L));
        assertTrue(hasUpdate("INSERT INTO ai_approval_urge"));

        jdbc.urgeRecent = 1;
        Map<String, Object> throttled = service.urge(5L, 84L, null);
        assertEquals(false, throttled.get("success"));
        assertEquals("1 小时内已催办过该申请，请稍后再试", throttled.get("message"));
    }

    @Test
    void urgeValidatesOwnershipAndReviewers() {
        jdbc.processes.add(process(84, 5L, 23L, "年假申请", "请假申请"));
        assertEquals("只能催办自己发起的申请", service.urge(4L, 84L, null).get("message"));
        assertEquals("当前没有待处理的审批人", service.urge(5L, 84L, null).get("message"));

        jdbc.processes.add(process(85, 5L, 25L, "已批准申请", "请假申请"));
        assertEquals("该申请已处理或已撤回，无需催办", service.urge(5L, 85L, null).get("message"));
    }

    @Test
    void createDelegationAndValidateRules() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("delegateUserName", "小罗");
        body.put("startTime", "2027-01-03");
        body.put("endTime", "2027-01-05");
        body.put("typeName", "请假申请");
        Map<String, Object> result = service.createDelegation(4L, body);
        assertEquals(true, result.get("success"));
        assertEquals(501L, result.get("delegationId"));
        assertEquals("小罗", result.get("targetName"));
        assertEquals("已委托 小罗 在 2027-01-03 00:00 ~ 2027-01-05 23:59 代为审批", result.get("message"));
        assertTrue(hasUpdateArg("INSERT INTO ai_approval_delegation", "请假申请"));

        jdbc.delegationOverlap = 1;
        Map<String, Object> overlap = service.createDelegation(4L, body);
        assertEquals(false, overlap.get("success"));
        assertEquals("该时间段已有生效的审批委托，请先删除或调整时间", overlap.get("message"));
        jdbc.delegationOverlap = 0;

        Map<String, Object> selfBody = new LinkedHashMap<>();
        selfBody.put("delegateUserName", "李明");
        selfBody.put("startTime", "2027-01-03");
        selfBody.put("endTime", "2027-01-05");
        assertEquals("不能委托给自己", service.createDelegation(4L, selfBody).get("message"));

        Map<String, Object> unknownBody = new LinkedHashMap<>();
        unknownBody.put("delegateUserName", "不存在");
        unknownBody.put("startTime", "2027-01-03");
        unknownBody.put("endTime", "2027-01-05");
        assertEquals("请选择代理人", service.createDelegation(4L, unknownBody).get("message"));

        Map<String, Object> missingTime = new LinkedHashMap<>();
        missingTime.put("delegateUserName", "小罗");
        assertEquals("请填写委托开始和结束时间", service.createDelegation(4L, missingTime).get("message"));

        Map<String, Object> reversed = new LinkedHashMap<>();
        reversed.put("delegateUserName", "小罗");
        reversed.put("startTime", "2027-01-05");
        reversed.put("endTime", "2027-01-03");
        assertEquals("结束时间必须晚于开始时间", service.createDelegation(4L, reversed).get("message"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void delegationListAndCancel() {
        LocalDateTime now = LocalDateTime.now();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 501L);
        row.put("delegate_user_id", 5L);
        row.put("delegate_name", "小罗");
        row.put("delegate_username", "soli");
        row.put("start_time", Timestamp.valueOf(now.minusHours(1)));
        row.put("end_time", Timestamp.valueOf(now.plusHours(2)));
        row.put("type_name", "请假申请");
        row.put("enabled", 1);
        row.put("created_at", Timestamp.valueOf(now.minusHours(2)));
        jdbc.delegationsMine.add(row);

        Map<String, Object> toMeRow = new LinkedHashMap<>();
        toMeRow.put("id", 502L);
        toMeRow.put("delegator_id", 4L);
        toMeRow.put("delegator_name", "李明");
        toMeRow.put("delegator_username", "liming");
        toMeRow.put("start_time", Timestamp.valueOf(now.plusDays(1)));
        toMeRow.put("end_time", Timestamp.valueOf(now.plusDays(2)));
        toMeRow.put("enabled", 1);
        toMeRow.put("created_at", Timestamp.valueOf(now));
        jdbc.delegationsToMe.add(toMeRow);

        Map<String, Object> result = service.delegations(4L);
        assertEquals(true, result.get("success"));
        List<Map<String, Object>> mine = (List<Map<String, Object>>) result.get("delegations");
        List<Map<String, Object>> toMe = (List<Map<String, Object>>) result.get("toMe");
        assertEquals(1, mine.size());
        assertEquals(501L, mine.get(0).get("id"));
        assertEquals("小罗", mine.get(0).get("name"));
        assertEquals("请假申请", mine.get(0).get("typeName"));
        assertEquals(true, mine.get(0).get("enabled"));
        assertEquals(true, mine.get(0).get("active"));
        assertEquals(1, toMe.size());
        assertEquals(false, toMe.get(0).get("active"));
        assertEquals("", toMe.get(0).get("typeName"));

        Map<String, Object> deleted = service.deleteDelegation(4L, 501L);
        assertEquals(true, deleted.get("success"));
        assertEquals("已取消委托", deleted.get("message"));
        jdbc.deleteRows = 0;
        Map<String, Object> missing = service.deleteDelegation(5L, 501L);
        assertEquals(false, missing.get("success"));
        assertEquals("委托不存在", missing.get("message"));
        assertFalse((Boolean) service.deleteDelegation(4L, null).get("success"));
    }
}
