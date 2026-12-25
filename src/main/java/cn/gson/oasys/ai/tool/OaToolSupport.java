package cn.gson.oasys.ai.tool;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.model.dao.system.StatusDao;
import cn.gson.oasys.model.dao.system.TypeDao;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.User;

/**
 * Shared helpers for OA agent tools: date handling, schema building and lookups.
 */
@Component
public class OaToolSupport {

    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    @Autowired
    private UserDao userDao;

    @Autowired
    private StatusDao statusDao;

    @Autowired
    private TypeDao typeDao;

    public User user(Long userId) {
        return userDao.findById(userId).orElseThrow(() -> new IllegalArgumentException("用户不存在: " + userId));
    }

    public String statusName(Long statusId) {
        if (statusId == null) {
            return "";
        }
        try {
            String name = statusDao.findname(statusId);
            return name == null ? String.valueOf(statusId) : name;
        } catch (Exception e) {
            return String.valueOf(statusId);
        }
    }

    public String typeName(Long typeId) {
        if (typeId == null) {
            return "";
        }
        try {
            String name = typeDao.findname(typeId);
            return name == null ? String.valueOf(typeId) : name;
        } catch (Exception e) {
            return String.valueOf(typeId);
        }
    }

    public String userName(Long userId) {
        if (userId == null) {
            return "";
        }
        return userDao.findById(userId).map(User::getRealName).orElse("用户" + userId);
    }

    public static Date parseDateTime(String text, boolean endOfDay) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        String value = text.trim().replace('T', ' ');
        try {
            LocalDateTime ldt;
            if (value.length() <= 10) {
                LocalDate date = LocalDate.parse(value, D);
                ldt = endOfDay ? date.atTime(23, 59, 59) : date.atStartOfDay();
            } else if (value.length() == 16) {
                ldt = LocalDateTime.parse(value, DT);
            } else {
                ldt = LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            }
            return Date.from(ldt.atZone(ZONE).toInstant());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("时间格式不正确，请使用 yyyy-MM-dd HH:mm 或 yyyy-MM-dd: " + text);
        }
    }

    public static String formatDateTime(Date date) {
        if (date == null) {
            return "";
        }
        return DT.format(Instant.ofEpochMilli(date.getTime()).atZone(ZONE));
    }

    public static String formatDate(Date date) {
        if (date == null) {
            return "";
        }
        return D.format(Instant.ofEpochMilli(date.getTime()).atZone(ZONE));
    }

    public static Date startOfToday() {
        return Date.from(LocalDate.now(ZONE).atStartOfDay(ZONE).toInstant());
    }

    public static Date endOfToday() {
        return Date.from(LocalDate.now(ZONE).atTime(23, 59, 59).atZone(ZONE).toInstant());
    }

    public static Date plusDays(Date base, int days) {
        LocalDate date = Instant.ofEpochMilli(base.getTime()).atZone(ZONE).toLocalDate().plusDays(days);
        return Date.from(date.atStartOfDay(ZONE).toInstant());
    }

    public static String requireString(JSONObject args, String key) {
        String value = args.getString(key);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少必填参数: " + key);
        }
        return value.trim();
    }

    public static String optString(JSONObject args, String key, String defaultValue) {
        String value = args.getString(key);
        return value == null || value.trim().isEmpty() ? defaultValue : value.trim();
    }

    public static int optInt(JSONObject args, String key, int defaultValue) {
        Integer value = args.getInteger(key);
        return value == null ? defaultValue : value;
    }

    public static Double optDouble(JSONObject args, String key) {
        return args.getDouble(key);
    }

    public static JSONObject schema(String... requiredAndProps) {
        JSONObject schema = new JSONObject(true);
        schema.put("type", "object");
        JSONObject props = new JSONObject(true);
        JSONArray required = new JSONArray();
        for (int i = 0; i + 1 < requiredAndProps.length; i += 2) {
            String name = requiredAndProps[i];
            String spec = requiredAndProps[i + 1];
            boolean req = spec.startsWith("!");
            String type = req ? spec.substring(1) : spec;
            JSONObject prop = new JSONObject(true);
            prop.put("type", type);
            props.put(name, prop);
            if (req) {
                required.add(name);
            }
        }
        schema.put("properties", props);
        if (!required.isEmpty()) {
            schema.put("required", required);
        }
        return schema;
    }

    public static JSONObject prop(JSONObject schema, String name, String type, String description) {
        JSONObject props = schema.getJSONObject("properties");
        JSONObject prop = props.getJSONObject(name);
        if (prop == null) {
            prop = new JSONObject(true);
            props.put(name, prop);
        }
        prop.put("type", type);
        prop.put("description", description);
        return schema;
    }

    public static JSONObject enumProp(JSONObject schema, String name, String type, String description, String... values) {
        prop(schema, name, type, description);
        JSONArray arr = new JSONArray();
        for (String v : values) {
            arr.add(v);
        }
        schema.getJSONObject("properties").getJSONObject(name).put("enum", arr);
        return schema;
    }

    public static JSONObject arrayProp(JSONObject schema, String name, String description) {
        prop(schema, name, "array", description);
        JSONObject item = new JSONObject(true);
        item.put("type", "string");
        schema.getJSONObject("properties").getJSONObject(name).put("items", item);
        return schema;
    }

    public static Map<String, Object> map(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return map;
    }

    public static List<Map<String, Object>> list() {
        return new ArrayList<>();
    }
}
