package cn.gson.oasys.controller.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.service.ApiTokenService;
import cn.gson.oasys.ai.tool.AiToolRegistry;
import cn.gson.oasys.ai.tool.ToolContext;
import cn.gson.oasys.ai.tool.ToolResult;
import cn.gson.oasys.model.dao.user.UserDao;
import cn.gson.oasys.model.entity.user.User;

/**
 * Open REST API for third-party integrations. Authenticated with personal
 * access tokens (Authorization: Bearer oasys_pat_...) created in the profile
 * page; each endpoint delegates to the same domain tools used by the AI agent
 * and the workspace SPA so business rules stay consistent.
 */
@RestController
@RequestMapping("/api/open/v1")
public class OpenApiController {

    @Autowired
    private ApiTokenService tokenService;

    @Autowired
    private AiToolRegistry toolRegistry;

    @Autowired
    private UserDao userDao;

    @GetMapping("/openapi.json")
    public Map<String, Object> openapi() {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("openapi", "3.0.3");
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("title", "OASYS Open API");
        info.put("version", "1.0.0");
        info.put("description", "OASYS 开放接口：使用个人访问令牌（Authorization: Bearer oasys_pat_...）调用任务、审批、通知、日程与通讯录能力。令牌在「个人中心 → 个人访问令牌」创建，支持 read / write / approve 权限范围与有效期。");
        doc.put("info", info);
        List<Map<String, Object>> servers = new ArrayList<>();
        Map<String, Object> server = new LinkedHashMap<>();
        server.put("url", "/api/open/v1");
        server.put("description", "当前站点");
        servers.add(server);
        doc.put("servers", servers);
        Map<String, Object> components = new LinkedHashMap<>();
        Map<String, Object> schemes = new LinkedHashMap<>();
        Map<String, Object> bearer = new LinkedHashMap<>();
        bearer.put("type", "http");
        bearer.put("scheme", "bearer");
        bearer.put("bearerFormat", "oasys_pat");
        schemes.put("bearerAuth", bearer);
        components.put("securitySchemes", schemes);
        doc.put("components", components);
        List<Map<String, Object>> security = new ArrayList<>();
        Map<String, Object> requirement = new LinkedHashMap<>();
        requirement.put("bearerAuth", new ArrayList<>());
        security.add(requirement);
        doc.put("security", security);

        Map<String, Object> paths = new LinkedHashMap<>();
        paths.put("/me", path("get", "当前用户档案", "read", null, null));
        paths.put("/tasks", path("get", "我的任务列表", "read",
                params(param("status", "query", "任务状态：全部/未完成/新任务/已接收/进行中/已提交/已完成", false),
                        param("limit", "query", "最多返回条数，默认 10", false)),
                null));
        paths.put("/tasks", path("post", "创建任务", "write", null,
                body("任务信息", props(prop("title", "string", "任务标题", true), prop("assignees", "array", "接收人账号或姓名列表，例如 [\"soli\"]", true),
                        prop("description", "string", "任务描述", false), prop("due_date", "string", "截止日期 yyyy-MM-dd", false),
                        prop("type", "string", "任务类型：公事/私事", false)))));
        paths.put("/approvals/pending", path("get", "待我审批列表", "read", null, null));
        paths.put("/approvals/mine", path("get", "我发起的申请", "read",
                params(param("status", "query", "审批状态：全部/未处理/处理中/已批准/未通过/已撤回", false),
                        param("limit", "query", "最多返回条数，默认 10", false)),
                null));
        paths.put("/approvals/{id}/approve", path("post", "审批流程（批准/驳回）", "approve",
                params(param("id", "path", "流程申请 ID", true)),
                body("审批决定", props(prop("decision", "string", "批准 或 驳回", true), prop("advice", "string", "审批意见", false)))));
        paths.put("/notices", path("get", "通知公告", "read",
                params(param("keyword", "query", "关键词", false), param("limit", "query", "最多返回条数，默认 5", false)),
                null));
        paths.put("/schedules", path("get", "我的日程", "read",
                params(param("start_date", "query", "开始日期 yyyy-MM-dd", false), param("end_date", "query", "结束日期 yyyy-MM-dd", false),
                        param("limit", "query", "最多返回条数，默认 20", false)),
                null));
        paths.put("/schedules", path("post", "创建日程", "write", null,
                body("日程信息", props(prop("title", "string", "日程标题", true), prop("start_time", "string", "开始时间 yyyy-MM-dd HH:mm", true),
                        prop("end_time", "string", "结束时间 yyyy-MM-dd HH:mm", true), prop("description", "string", "日程描述", false),
                        prop("priority", "string", "优先级：一般/重要/紧急", false)))));
        paths.put("/contacts", path("get", "搜索通讯录", "read",
                params(param("keyword", "query", "姓名、部门或电话关键词", true), param("limit", "query", "最多返回条数，默认 8", false)),
                null));
        doc.put("paths", paths);
        return doc;
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> me(@RequestHeader(value = "Authorization", required = false) String auth) {
        return withAuth(auth, "read", userId -> toolResponse(invoke("get_my_profile", userId, new LinkedHashMap<>())));
    }

    @GetMapping("/tasks")
    public ResponseEntity<Map<String, Object>> tasks(@RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer limit) {
        return withAuth(auth, "read", userId -> {
            Map<String, Object> args = new LinkedHashMap<>();
            if (status != null && !status.trim().isEmpty()) {
                args.put("status", status.trim());
            }
            if (limit != null) {
                args.put("limit", limit);
            }
            return toolResponse(invoke("get_my_tasks", userId, args));
        });
    }

    @PostMapping("/tasks")
    public ResponseEntity<Map<String, Object>> createTask(@RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody(required = false) Map<String, Object> body) {
        return withAuth(auth, "write", userId -> {
            Map<String, Object> args = new LinkedHashMap<>();
            if (body != null) {
                args.putAll(body);
            }
            return toolResponse(invoke("create_task", userId, args));
        });
    }

    @GetMapping("/approvals/pending")
    public ResponseEntity<Map<String, Object>> pendingApprovals(@RequestHeader(value = "Authorization", required = false) String auth) {
        return withAuth(auth, "read", userId -> toolResponse(invoke("get_pending_approvals", userId, new LinkedHashMap<>())));
    }

    @GetMapping("/approvals/mine")
    public ResponseEntity<Map<String, Object>> myApprovals(@RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer limit) {
        return withAuth(auth, "read", userId -> {
            Map<String, Object> args = new LinkedHashMap<>();
            if (status != null && !status.trim().isEmpty()) {
                args.put("status", status.trim());
            }
            if (limit != null) {
                args.put("limit", limit);
            }
            return toolResponse(invoke("get_my_processes", userId, args));
        });
    }

    @PostMapping("/approvals/{id}/approve")
    public ResponseEntity<Map<String, Object>> approve(@RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable("id") Long id, @RequestBody(required = false) Map<String, Object> body) {
        return withAuth(auth, "approve", userId -> {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("process_id", id);
            if (body != null) {
                if (body.get("decision") != null) {
                    args.put("decision", body.get("decision"));
                }
                if (body.get("advice") != null) {
                    args.put("advice", body.get("advice"));
                }
            }
            return toolResponse(invoke("approve_process", userId, args));
        });
    }

    @GetMapping("/notices")
    public ResponseEntity<Map<String, Object>> notices(@RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer limit) {
        return withAuth(auth, "read", userId -> {
            Map<String, Object> args = new LinkedHashMap<>();
            if (keyword != null && !keyword.trim().isEmpty()) {
                args.put("keyword", keyword.trim());
            }
            if (limit != null) {
                args.put("limit", limit);
            }
            return toolResponse(invoke("search_notices", userId, args));
        });
    }

    @GetMapping("/schedules")
    public ResponseEntity<Map<String, Object>> schedules(@RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(value = "start_date", required = false) String startDate,
            @RequestParam(value = "end_date", required = false) String endDate,
            @RequestParam(required = false) Integer limit) {
        return withAuth(auth, "read", userId -> {
            Map<String, Object> args = new LinkedHashMap<>();
            if (startDate != null && !startDate.trim().isEmpty()) {
                args.put("start_date", startDate.trim());
            }
            if (endDate != null && !endDate.trim().isEmpty()) {
                args.put("end_date", endDate.trim());
            }
            if (limit != null) {
                args.put("limit", limit);
            }
            return toolResponse(invoke("get_my_schedule", userId, args));
        });
    }

    @PostMapping("/schedules")
    public ResponseEntity<Map<String, Object>> createSchedule(@RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody(required = false) Map<String, Object> body) {
        return withAuth(auth, "write", userId -> {
            Map<String, Object> args = new LinkedHashMap<>();
            if (body != null) {
                args.putAll(body);
            }
            return toolResponse(invoke("create_schedule", userId, args));
        });
    }

    @GetMapping("/contacts")
    public ResponseEntity<Map<String, Object>> contacts(@RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer limit) {
        return withAuth(auth, "read", userId -> {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("keyword", keyword == null ? "" : keyword.trim());
            if (limit != null) {
                args.put("limit", limit);
            }
            return toolResponse(invoke("search_contacts", userId, args));
        });
    }

    private ResponseEntity<Map<String, Object>> withAuth(String authHeader, String scope, Function<Long, Map<String, Object>> handler) {
        ApiTokenService.AuthResult auth = tokenService.authenticate(authHeader);
        if (auth.getError() != null) {
            return error(auth.getStatus(), auth.getError());
        }
        if (!auth.hasScope(scope)) {
            return error(403, "令牌缺少 " + scope + " 权限");
        }
        return ResponseEntity.ok(handler.apply(auth.getUserId()));
    }

    private ResponseEntity<Map<String, Object>> error(int status, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("message", message);
        body.put("status", status);
        return ResponseEntity.status(HttpStatus.valueOf(status)).body(body);
    }

    private ToolResult invoke(String toolName, Long userId, Map<String, Object> args) {
        User user = userDao.findById(userId).orElse(null);
        ToolContext context = new ToolContext(userId, null, user == null ? "" : user.getRealName());
        return toolRegistry.invoke(toolName, context, new JSONObject(args));
    }

    private Map<String, Object> toolResponse(ToolResult result) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", result.isSuccess());
        response.put("summary", result.getSummary());
        response.put("data", result.getData());
        response.put("error", result.getError());
        return response;
    }

    private Map<String, Object> path(String method, String summary, String scope, List<Map<String, Object>> parameters,
            Map<String, Object> requestBody) {
        Map<String, Object> operation = new LinkedHashMap<>();
        operation.put("summary", summary);
        operation.put("description", "所需令牌权限：" + scope);
        if (parameters != null && !parameters.isEmpty()) {
            operation.put("parameters", parameters);
        }
        if (requestBody != null) {
            operation.put("requestBody", requestBody);
        }
        Map<String, Object> responses = new LinkedHashMap<>();
        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("description", "成功");
        responses.put("200", ok);
        Map<String, Object> unauthorized = new LinkedHashMap<>();
        unauthorized.put("description", "令牌缺失、无效、过期或缺少权限");
        responses.put("401", unauthorized);
        operation.put("responses", responses);
        Map<String, Object> pathItem = new LinkedHashMap<>();
        pathItem.put(method, operation);
        return pathItem;
    }

    private List<Map<String, Object>> params(Map<String, Object>... items) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> item : items) {
            list.add(item);
        }
        return list;
    }

    private Map<String, Object> param(String name, String in, String description, boolean required) {
        Map<String, Object> param = new LinkedHashMap<>();
        param.put("name", name);
        param.put("in", in);
        param.put("description", description);
        param.put("required", required);
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "string");
        param.put("schema", schema);
        return param;
    }

    private Map<String, Object> body(String description, Map<String, Object> properties) {
        Map<String, Object> content = new LinkedHashMap<>();
        Map<String, Object> media = new LinkedHashMap<>();
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        media.put("schema", schema);
        content.put("application/json", media);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("description", description);
        body.put("required", true);
        body.put("content", content);
        return body;
    }

    private Map<String, Object> props(Map<String, Object>... items) {
        Map<String, Object> properties = new LinkedHashMap<>();
        for (Map<String, Object> item : items) {
            properties.putAll(item);
        }
        return properties;
    }

    private Map<String, Object> prop(String name, String type, String description, boolean required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", type);
        schema.put("description", description + (required ? "（必填）" : ""));
        Map<String, Object> wrapper = new LinkedHashMap<>();
        wrapper.put(name, schema);
        return wrapper;
    }
}
