package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.model.dao.system.TypeDao;
import cn.gson.oasys.model.dao.taskdao.TaskDao;
import cn.gson.oasys.model.dao.taskdao.TaskuserDao;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.system.SystemTypeList;
import cn.gson.oasys.model.entity.task.Tasklist;
import cn.gson.oasys.model.entity.task.Taskuser;
import cn.gson.oasys.model.entity.user.User;

@Component
public class CreateTaskTool implements AiTool {

    @Autowired
    private OaToolSupport support;

    @Autowired
    private UserDao userDao;

    @Autowired
    private TypeDao typeDao;

    @Autowired
    private TaskDao taskDao;

    @Autowired
    private TaskuserDao taskuserDao;

    @Override
    public String name() {
        return "create_task";
    }

    @Override
    public String label() {
        return "创建任务";
    }

    @Override
    public String description() {
        return "为当前用户创建并派发任务。需要任务标题和接收人（账号或姓名列表）；可选描述、截止日期（yyyy-MM-dd，默认 3 天后）和任务类型（公事/私事）。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema(
                "title", "!string", "assignees", "!array", "description", "string", "due_date", "string", "type", "string");
        OaToolSupport.prop(schema, "title", "string", "任务标题");
        OaToolSupport.arrayProp(schema, "assignees", "接收人账号或姓名列表，例如 [\"soli\"]");
        OaToolSupport.prop(schema, "description", "string", "任务描述");
        OaToolSupport.prop(schema, "due_date", "string", "截止日期，格式 yyyy-MM-dd，默认 3 天后");
        OaToolSupport.enumProp(schema, "type", "string", "任务类型，默认公事", "公事", "私事");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        User publisher = support.user(context.getUserId());
        String title = OaToolSupport.requireString(arguments, "title");
        JSONArray assigneeNames = arguments.getJSONArray("assignees");
        if (assigneeNames == null || assigneeNames.isEmpty()) {
            return ToolResult.error("至少需要指定一位任务接收人");
        }
        List<User> assignees = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < assigneeNames.size(); i++) {
            String name = assigneeNames.getString(i);
            User user = resolveUser(name);
            if (user == null) {
                missing.add(name);
            } else if (!assignees.contains(user)) {
                assignees.add(user);
            }
        }
        if (!missing.isEmpty()) {
            return ToolResult.error("找不到以下接收人: " + String.join("、", missing));
        }

        String taskType = OaToolSupport.optString(arguments, "type", "公事");
        SystemTypeList type = typeDao.findByTypeModelAndTypeName("aoa_task_list", taskType);
        if (type == null) {
            return ToolResult.error("不支持的任务类型: " + taskType);
        }
        Date due = OaToolSupport.parseDateTime(OaToolSupport.optString(arguments, "due_date", null), true);
        if (due == null) {
            due = new Date(OaToolSupport.plusDays(new Date(), 3).getTime() + 24L * 3600 * 1000 - 1000);
        }
        Date now = new Date();

        StringBuilder reciverlist = new StringBuilder();
        for (User assignee : assignees) {
            if (reciverlist.length() > 0) {
                reciverlist.append(";");
            }
            reciverlist.append(assignee.getUserName());
        }

        Tasklist task = new Tasklist();
        task.setTypeId(type.getTypeId());
        task.setPublishTime(now);
        task.setStarTime(now);
        task.setEndTime(due);
        task.setModifyTime(now);
        task.setTitle(title);
        task.setReciverlist(reciverlist.toString());
        task.setUsersId(publisher);
        task.setTaskDescribe(OaToolSupport.optString(arguments, "description", ""));
        task.setStatusId(3);
        task.setTop(false);
        task.setCancel(false);
        task = taskDao.save(task);

        List<String> assigneeNamesOut = new ArrayList<>();
        for (User assignee : assignees) {
            Taskuser taskuser = new Taskuser();
            taskuser.setTaskId(task);
            taskuser.setUserId(assignee);
            taskuser.setStatusId(3);
            taskuserDao.save(taskuser);
            assigneeNamesOut.add(assignee.getRealName());
        }

        String summary = "已创建任务 #" + task.getTaskId() + "：「" + title + "」，接收人：" + String.join("、", assigneeNamesOut)
                + "，截止：" + OaToolSupport.formatDate(due);
        Map<String, Object> data = OaToolSupport.map(
                "taskId", task.getTaskId(),
                "title", title,
                "assignees", assigneeNamesOut,
                "dueDate", OaToolSupport.formatDate(due),
                "type", taskType,
                "status", "新任务");
        return ToolResult.success(summary, data);
    }

    private User resolveUser(String name) {
        if (name == null || name.trim().isEmpty()) {
            return null;
        }
        String key = name.trim();
        User user = userDao.findByUserName(key);
        if (user != null) {
            return user;
        }
        return userDao.findbyUserNameLike(key, PageRequest.of(0, 1)).getContent().stream().findFirst().orElse(null);
    }
}
