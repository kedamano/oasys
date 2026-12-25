package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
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
        return "查询当前用户作为审批人、尚未处理的流程申请（待我审批的请假、报销、出差等），返回申请人、类型、事由、时间和紧急程度。";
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
        for (AubUser item : page) {
            if (item.getStatusId() == null || item.getStatusId() != 23L) {
                continue;
            }
            ProcessList process = processListDao.findById(item.getProcessId()).orElse(null);
            Map<String, Object> row = OaToolSupport.map(
                    "processId", item.getProcessId(),
                    "type", item.getTypeNmae(),
                    "title", item.getProcessName(),
                    "applicant", item.getUserName(),
                    "applyTime", OaToolSupport.formatDateTime(item.getApplyTime()),
                    "urgency", support.typeName(item.getDeeply()));
            if (process != null) {
                row.put("reason", process.getProcessDescribe());
                row.put("startTime", OaToolSupport.formatDateTime(process.getStartTime()));
                row.put("endTime", OaToolSupport.formatDateTime(process.getEndTime()));
                row.put("days", process.getProcseeDays());
            }
            rows.add(row);
        }
        return ToolResult.success("共有 " + rows.size() + " 条待你审批的申请", rows);
    }
}
