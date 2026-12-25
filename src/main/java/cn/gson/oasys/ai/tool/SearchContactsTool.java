package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.User;

@Component
public class SearchContactsTool implements AiTool {

    @Autowired
    private UserDao userDao;

    @Override
    public String name() {
        return "search_contacts";
    }

    @Override
    public String label() {
        return "查询通讯录";
    }

    @Override
    public String description() {
        return "按姓名、账号、部门、职位或电话搜索公司通讯录，返回匹配同事的姓名、部门、职位、电话和邮箱。";
    }

    @Override
    public JSONObject parameters() {
        JSONObject schema = OaToolSupport.schema("keyword", "!string", "limit", "integer");
        OaToolSupport.prop(schema, "keyword", "string", "搜索关键词，例如姓名、部门或电话");
        OaToolSupport.prop(schema, "limit", "integer", "最多返回条数，默认 8");
        return schema;
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        String keyword = OaToolSupport.optString(arguments, "keyword", "");
        int limit = Math.max(1, Math.min(50, OaToolSupport.optInt(arguments, "limit", 8)));
        String like = "%" + keyword + "%";
        List<User> users = userDao.findUsers(like, like, PageRequest.of(0, limit)).getContent();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (User u : users) {
            rows.add(OaToolSupport.map(
                    "name", u.getRealName(),
                    "username", u.getUserName(),
                    "dept", u.getDept() == null ? "" : u.getDept().getDeptName(),
                    "position", u.getPosition() == null ? "" : u.getPosition().getName(),
                    "phone", u.getUserTel(),
                    "email", u.getEamil()));
        }
        String summary = keyword.isEmpty()
                ? "返回 " + rows.size() + " 位同事"
                : "找到 " + rows.size() + " 位与「" + keyword + "」相关的同事";
        return ToolResult.success(summary, rows);
    }
}
