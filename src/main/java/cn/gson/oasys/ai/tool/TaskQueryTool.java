package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.model.dao.taskdao.TaskDao;
import cn.gson.oasys.model.dao.taskdao.TaskuserDao;
import cn.gson.oasys.model.entity.task.Tasklist;
import cn.gson.oasys.model.entity.user.User;

@Component
public class TaskQueryTool implements AiTool {

    @Autowired
    private TaskDao taskDao;

    @Autowired
    private TaskuserDao taskuserDao;

    @Autowired
    private OaToolSupport support;

    @Override
    public String name() {
        return "get_my_tasks";
    }

    @Override
    public String label() {
        return "查询我的任务";
    }

    @Override
    public String description() {
        return "查询与当前用户相关的任务（我负责的以及我发布的），可按状态筛选，返回标题、状态、截止时间、负责人和是否逾期。用户问「待办/未完成任务」时请传 status=未完成。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("status", "string", "limit", "integer");
        OaToolSupport.enumProp(schema, "status", "string", "任务状态筛选，不传表示全部", "全部", "未完成", "新任务", "已接收", "进行中", "已提交", "已完成");
        OaToolSupport.prop(schema, "limit", "integer", "最多返回条数，默认 10");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        User user = support.user(context.getUserId());
        String statusFilter = OaToolSupport.optString(arguments, "status", "全部");
        int limit = Math.max(1, Math.min(50, OaToolSupport.optInt(arguments, "limit", 10)));

        Map<Long, Tasklist> merged = new LinkedHashMap<>();
        for (Long taskId : taskuserDao.findByUserId(context.getUserId())) {
            taskDao.findById(taskId).ifPresent(t -> merged.put(t.getTaskId(), t));
        }
        for (Tasklist t : taskDao.findByUsersId(user, PageRequest.of(0, 50)).getContent()) {
            merged.putIfAbsent(t.getTaskId(), t);
        }

        Date now = new Date();
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Tasklist task : merged.values()) {
            String status = support.statusName(task.getStatusId() == null ? null : task.getStatusId().longValue());
            counts.merge(status, 1, Integer::sum);
            if (!matches(status, statusFilter)) {
                continue;
            }
            boolean overdue = task.getEndTime() != null && task.getEndTime().before(now)
                    && !"已完成".equals(status) && !"已取消".equals(status);
            rows.add(OaToolSupport.map(
                    "taskId", task.getTaskId(),
                    "title", task.getTitle(),
                    "status", status,
                    "type", support.typeName(task.getTypeId()),
                    "publisher", task.getUsersId() == null ? "" : task.getUsersId().getRealName(),
                    "assignees", task.getReciverlist(),
                    "startTime", OaToolSupport.formatDateTime(task.getStarTime()),
                    "endTime", OaToolSupport.formatDateTime(task.getEndTime()),
                    "overdue", overdue,
                    "description", task.getTaskDescribe()));
        }
        rows.sort(Comparator.comparing(r -> String.valueOf(r.get("endTime"))));
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
        }
        Map<String, Object> data = OaToolSupport.map("total", merged.size(), "counts", counts, "tasks", rows);
        return ToolResult.success("共 " + merged.size() + " 条相关任务，返回 " + rows.size() + " 条", data);
    }

    private boolean matches(String status, String filter) {
        if (filter == null || filter.isEmpty() || "全部".equals(filter)) {
            return true;
        }
        if ("未完成".equals(filter)) {
            return !"已完成".equals(status) && !"已取消".equals(status);
        }
        return filter.equals(status);
    }
}
