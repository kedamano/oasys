package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.model.dao.processdao.ProcessListDao;
import cn.gson.oasys.model.dao.processdao.ReviewedDao;
import cn.gson.oasys.model.entity.process.AubUser;
import cn.gson.oasys.model.entity.process.ProcessList;
import cn.gson.oasys.model.entity.user.User;

@Component
public class PendingApprovalTool implements AiTool {

    @Autowired
    private ReviewedDao reviewedDao;

    @Autowired
    private ProcessListDao processListDao;

    @Autowired
    private OaToolSupport support;

    @Autowired
    private JdbcTemplate jdbc;

    @Override
    public String name() {
        return "get_pending_approvals";
    }

    @Override
    public String label() {
        return "查询待我审批";
    }

    @Override
    public String description() {
        return "查询当前用户作为审批人（含被委托代理）尚未处理的流程申请（待我审批的请假、报销、出差等），返回申请人、类型、事由、时间和紧急程度。";
    }

    @Override
    public JSONObject parameters() {
        return OaToolSupport.schema();
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        User user = support.user(context.getUserId());
        List<AubUser> page = reviewedDao.findByUserIdOrderByStatusId(user, false, PageRequest.of(0, 100)).getContent();
        List<Map<String, Object>> rows = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (AubUser item : page) {
            if (item.getStatusId() == null || item.getStatusId() != 23L) {
                continue;
            }
            ProcessList process = processListDao.findById(item.getProcessId()).orElse(null);
            if (process == null || !isOpen(process)) {
                continue;
            }
            Map<String, Object> row = OaToolSupport.map(
                    "processId", item.getProcessId(),
                    "type", item.getTypeNmae(),
                    "title", item.getProcessName(),
                    "applicant", item.getUserName(),
                    "applyTime", OaToolSupport.formatDateTime(item.getApplyTime()),
                    "urgency", support.typeName(item.getDeeply()));
            fillProcess(row, process);
            rows.add(row);
            seen.add(item.getProcessId());
        }

        List<Map<String, Object>> delegations = jdbc.queryForList(
                "SELECT d.user_id AS delegator_id, d.type_name, u.real_name AS delegator_name "
                        + "FROM ai_approval_delegation d LEFT JOIN aoa_user u ON u.user_id = d.user_id "
                        + "WHERE d.delegate_user_id = ? AND d.enabled = 1 AND d.start_time <= NOW() AND d.end_time >= NOW()",
                context.getUserId());
        for (Map<String, Object> delegation : delegations) {
            Long delegatorId = toLong(delegation.get("delegator_id"));
            if (delegatorId == null) {
                continue;
            }
            String delegatorName = delegation.get("delegator_name") == null ? "委托人" : String.valueOf(delegation.get("delegator_name"));
            String typeFilter = delegation.get("type_name") == null ? "" : String.valueOf(delegation.get("type_name")).trim();
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT r.pro_id AS process_id FROM aoa_reviewed r JOIN aoa_process_list p ON p.process_id = r.pro_id "
                            + "WHERE r.user_id = ? AND r.status_id = 23 AND p.status_id IN (23, 24)", delegatorId)) {
                Long processId = toLong(row.get("process_id"));
                if (processId == null || seen.contains(processId)) {
                    continue;
                }
                ProcessList process = processListDao.findById(processId).orElse(null);
                if (process == null || !isOpen(process)) {
                    continue;
                }
                String type = process.getTypeNmae() == null ? "" : process.getTypeNmae().trim();
                if (!typeFilter.isEmpty() && !typeFilter.equals(type)) {
                    continue;
                }
                User applicant = process.getUserId();
                Map<String, Object> item = OaToolSupport.map(
                        "processId", processId,
                        "type", type,
                        "title", process.getProcessName(),
                        "applicant", applicant == null ? "" : applicant.getRealName(),
                        "applyTime", OaToolSupport.formatDateTime(process.getApplyTime()),
                        "urgency", support.typeName(process.getDeeply()),
                        "delegatedFrom", delegatorName);
                fillProcess(item, process);
                rows.add(item);
                seen.add(processId);
            }
        }
        return ToolResult.success("共有 " + rows.size() + " 条待你审批的申请", rows);
    }

    private boolean isOpen(ProcessList process) {
        Long statusId = process.getStatusId();
        return statusId != null && (statusId == 23L || statusId == 24L);
    }

    private void fillProcess(Map<String, Object> row, ProcessList process) {
        row.put("reason", process.getProcessDescribe());
        row.put("startTime", OaToolSupport.formatDateTime(process.getStartTime()));
        row.put("endTime", OaToolSupport.formatDateTime(process.getEndTime()));
        row.put("days", process.getProcseeDays());
        row.put("approver", process.getShenuser());
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
