package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.ApprovalActionService;

@Component
public class GetMyDelegationsTool implements AiTool {

    @Autowired
    private ApprovalActionService approvalActionService;

    @Override
    public String name() {
        return "get_my_delegations";
    }

    @Override
    public String label() {
        return "查询我的审批委托";
    }

    @Override
    public String description() {
        return "查询当前用户设置的审批委托（我委托别人的）以及委托给当前用户的审批代理（别人委托我的），返回委托 ID、代理人、起止时间、限定流程类型与是否生效中。";
    }

    @Override
    public JSONObject parameters() {
        return OaToolSupport.schema();
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        Map<String, Object> result = approvalActionService.delegations(context.getUserId());
        List<Map<String, Object>> mine = rows(result.get("delegations"));
        List<Map<String, Object>> toMe = rows(result.get("toMe"));
        return ToolResult.success("我设置的审批委托 " + mine.size() + " 条，委托给我的 " + toMe.size() + " 条", result);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rows(Object value) {
        List<Map<String, Object>> list = new ArrayList<>();
        if (value instanceof List) {
            for (Object item : (List<?>) value) {
                if (item instanceof Map) {
                    list.add((Map<String, Object>) item);
                }
            }
        }
        return list;
    }
}
