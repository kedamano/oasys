package cn.gson.oasys.ai.tool;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.model.entity.user.User;

@Component
public class GetMyProfileTool implements AiTool {

    @Autowired
    private OaToolSupport support;

    @Override
    public String name() {
        return "get_my_profile";
    }

    @Override
    public String label() {
        return "读取个人档案";
    }

    @Override
    public String description() {
        return "获取当前登录用户的个人档案：姓名、账号、部门、职位、角色、直属上级、联系方式、入职日期和剩余假期。";
    }

    @Override
    public JSONObject parameters() {
        return OaToolSupport.schema();
    }

    @Override
    public ToolResult execute(ToolContext context, JSONObject arguments) {
        User user = support.user(context.getUserId());
        Map<String, Object> data = OaToolSupport.map(
                "name", user.getRealName(),
                "username", user.getUserName(),
                "dept", user.getDept() == null ? "" : user.getDept().getDeptName(),
                "position", user.getPosition() == null ? "" : user.getPosition().getName(),
                "role", user.getRole() == null ? "" : user.getRole().getRoleName(),
                "leader", user.getFatherId() == null ? "" : support.userName(user.getFatherId()),
                "phone", SensitiveMasker.maskPhone(user.getUserTel()),
                "email", user.getEamil(),
                "hireDate", OaToolSupport.formatDate(user.getHireTime()),
                "holidayBalance", user.getHoliday());
        return ToolResult.success("已读取 " + user.getRealName() + " 的个人档案", data);
    }
}
