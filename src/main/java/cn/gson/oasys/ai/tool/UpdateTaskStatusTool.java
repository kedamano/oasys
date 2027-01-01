package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.MessageCenterService;

@Component
public class UpdateTaskStatusTool implements AiTool {

    private static final Set<String> VALID_STATUS = new LinkedHashSet<>(
            Arrays.asList("新任务", "已接收", "进行中", "已提交", "已完成"));

    @Autowired
    private TaskQueryTool taskQueryTool;

    @Autowired
    private MessageCenterService messageCenterService;

    @Override
    public String name() {
        return "update_task_status";
    }

    @Override
    public String label() {
        return "更新任务状态";
    }

    @Override
    public String description() {
        return "修改当前用户相关任务（我负责的或我发布的）的状态：新任务 / 已接收 / 进行中 / 已提交 / 已完成。可用 task_id 指定任务，或用 title 提供任务标题关键词自动匹配唯一任务；已完成的任务不能重新打开。用户说「把任务 X 标记为进行中 / 完成了」时使用。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("status", "!string", "task_id", "integer", "title", "string");
        OaToolSupport.enumProp(schema, "status", "string", "目标状态", "新任务", "已接收", "进行中", "已提交", "已完成");
        OaToolSupport.prop(schema, "task_id", "integer", "任务 ID，已知任务 ID 时直接传");
        OaToolSupport.prop(schema, "title", "string", "任务标题关键词，未传 task_id 时按标题匹配唯一任务");
        return schema;
    }

    @Override
    public boolean requiresConfirmation() {
        return true;
    }

    @SuppressWarnings("unchecked")
    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        String status = OaToolSupport.optString(arguments, "status", "").trim();
        if (!VALID_STATUS.contains(status)) {
            return ToolResult.error("任务状态只能是：新任务 / 已接收 / 进行中 / 已提交 / 已完成");
        }
        Long taskId = null;
        Object rawId = arguments.get("task_id");
        if (rawId != null && !String.valueOf(rawId).trim().isEmpty()) {
            try {
                taskId = Long.parseLong(String.valueOf(rawId).trim());
            } catch (Exception e) {
                return ToolResult.error("任务 ID 格式不正确");
            }
        }
        String keyword = OaToolSupport.optString(arguments, "title", "").trim();
        String resolvedTitle = "";
        if (taskId == null) {
            if (keyword.isEmpty()) {
                return ToolResult.error("请提供任务 ID 或任务标题关键词");
            }
            JSONObject queryArgs = new JSONObject();
            queryArgs.put("status", "全部");
            queryArgs.put("limit", 50);
            List<Map<String, Object>> tasks = new ArrayList<>();
            try {
                ToolResult queryResult = taskQueryTool.execute(context, queryArgs);
                Object data = queryResult == null ? null : queryResult.getData();
                if (data instanceof Map) {
                    Object rows = ((Map<String, Object>) data).get("tasks");
                    if (rows instanceof List) {
                        for (Object row : (List<?>) rows) {
                            if (row instanceof Map) {
                                tasks.add((Map<String, Object>) row);
                            }
                        }
                    }
                }
            } catch (Exception e) {
                return ToolResult.error("查询任务失败：" + e.getMessage());
            }
            String lower = keyword.toLowerCase();
            List<Map<String, Object>> matches = new ArrayList<>();
            for (Map<String, Object> task : tasks) {
                String title = task.get("title") == null ? "" : String.valueOf(task.get("title"));
                if (title.toLowerCase().contains(lower)) {
                    matches.add(task);
                }
            }
            if (matches.isEmpty()) {
                return ToolResult.error("没有找到匹配的任务，请提供任务标题或任务 ID");
            }
            if (matches.size() > 1) {
                StringBuilder titles = new StringBuilder();
                for (Map<String, Object> match : matches) {
                    if (titles.length() > 0) {
                        titles.append("、");
                    }
                    titles.append("「").append(match.get("title")).append("」");
                }
                return ToolResult.error("找到多个匹配的任务，请提供更精确的标题或任务 ID：" + titles);
            }
            Object matchedId = matches.get(0).get("taskId");
            if (matchedId == null) {
                return ToolResult.error("匹配的任务缺少 ID，请直接提供任务 ID");
            }
            taskId = Long.parseLong(String.valueOf(matchedId));
            resolvedTitle = matches.get(0).get("title") == null ? "" : String.valueOf(matches.get(0).get("title"));
        }
        Map<String, Object> result = messageCenterService.changeTaskStatus(context.getUserId(), taskId, status);
        if (!Boolean.TRUE.equals(result.get("success"))) {
            return ToolResult.error(String.valueOf(result.get("message")));
        }
        String label = resolvedTitle.isEmpty() ? "任务 #" + taskId : "「" + resolvedTitle + "」";
        return ToolResult.success(String.valueOf(result.get("message")) + "：" + label, result);
    }
}
