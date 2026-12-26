package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.model.dao.processdao.ProcessListDao;
import cn.gson.oasys.model.entity.process.ProcessList;

@Component
public class ProcessQueryTool implements AiTool {

    @Autowired
    private ProcessListDao processListDao;

    @Autowired
    private OaToolSupport support;

    @Override
    public String name() {
        return "get_my_processes";
    }

    @Override
    public String label() {
        return "查询我的审批申请";
    }

    @Override
    public String description() {
        return "查询当前用户发起的流程申请（请假、费用报销、出差、加班、转正、离职等）及其审批状态，可按状态筛选。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("status", "string", "limit", "integer");
        OaToolSupport.enumProp(schema, "status", "string", "审批状态筛选，不传表示全部", "全部", "未处理", "处理中", "已批准", "未通过", "已撤回");
        OaToolSupport.prop(schema, "limit", "integer", "最多返回条数，默认 10");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        String statusFilter = OaToolSupport.optString(arguments, "status", "全部");
        int limit = Math.max(1, Math.min(50, OaToolSupport.optInt(arguments, "limit", 10)));
        List<ProcessList> all = processListDao.findByuserId(context.getUserId(), PageRequest.of(0, 100)).getContent();

        Map<String, Integer> counts = new LinkedHashMap<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ProcessList p : all) {
            String status = support.statusName(p.getStatusId());
            counts.merge(status, 1, Integer::sum);
            if (!"全部".equals(statusFilter) && !statusFilter.isEmpty() && !statusFilter.equals(status)) {
                continue;
            }
            if (rows.size() >= limit) {
                continue;
            }
            rows.add(OaToolSupport.map(
                    "processId", p.getProcessId(),
                    "type", p.getTypeNmae(),
                    "title", p.getProcessName(),
                    "status", status,
                    "applyTime", OaToolSupport.formatDateTime(p.getApplyTime()),
                    "startTime", OaToolSupport.formatDateTime(p.getStartTime()),
                    "endTime", OaToolSupport.formatDateTime(p.getEndTime()),
                    "days", p.getProcseeDays(),
                    "approver", p.getShenuser(),
                    "reason", p.getProcessDescribe()));
        }
        Map<String, Object> data = OaToolSupport.map("total", all.size(), "counts", counts, "processes", rows);
        return ToolResult.success("共 " + all.size() + " 条申请，返回 " + rows.size() + " 条", data);
    }
}
