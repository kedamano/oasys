package cn.gson.oasys.ai.tool;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

import cn.gson.oasys.ai.dao.AiToolAuditRepository;
import cn.gson.oasys.ai.entity.AiToolAudit;
import cn.gson.oasys.ai.service.ToolPermissionService;

@Component
public class AiToolRegistry {

    private static final Logger logger = LoggerFactory.getLogger(AiToolRegistry.class);

    private final Map<String, AiTool> tools;
    private final AiToolAuditRepository auditRepository;

    @Autowired(required = false)
    private ToolPermissionService permissionService;

    public AiToolRegistry(List<AiTool> toolList, AiToolAuditRepository auditRepository) {
        Map<String, AiTool> map = new LinkedHashMap<>();
        for (AiTool tool : toolList) {
            map.put(tool.name(), tool);
        }
        this.tools = Collections.unmodifiableMap(map);
        this.auditRepository = auditRepository;
        logger.info("AI agent tool registry initialized with {} tools: {}", tools.size(), tools.keySet());
    }

    public AiTool get(String name) {
        return tools.get(name);
    }

    public List<AiTool> all() {
        return new ArrayList<>(tools.values());
    }

    /** OpenAI-compatible tool definitions. */
    public List<Map<String, Object>> definitions() {
        return definitions(null);
    }

    /** OpenAI-compatible tool definitions filtered by the role's tool permissions. */
    public List<Map<String, Object>> definitions(Long roleId) {
        List<Map<String, Object>> defs = new ArrayList<>();
        for (AiTool tool : tools.values()) {
            if (permissionService != null && !permissionService.isAllowed(roleId, tool.name())) {
                continue;
            }
            Map<String, Object> fn = new LinkedHashMap<>();
            fn.put("name", tool.name());
            fn.put("description", tool.description());
            fn.put("parameters", tool.parameters());
            Map<String, Object> def = new LinkedHashMap<>();
            def.put("type", "function");
            def.put("function", fn);
            defs.add(def);
        }
        return defs;
    }

    public ToolResult execute(String name, ToolContext context, JSONObject arguments) {
        long start = System.currentTimeMillis();
        ToolResult result;
        if (permissionService != null && context != null && !permissionService.isAllowed(context.getRoleId(), name)) {
            result = ToolResult.error("当前角色无权使用该工具: " + name);
        } else {
            result = invoke(name, context, arguments);
        }
        audit(context, name, arguments, result, System.currentTimeMillis() - start);
        return result;
    }

    /** Executes a tool without writing an AI audit record (used by the workspace UI). */
    public ToolResult invoke(String name, ToolContext context, JSONObject arguments) {
        AiTool tool = tools.get(name);
        if (tool == null) {
            return ToolResult.error("未知工具: " + name);
        }
        try {
            ToolResult result = tool.execute(context, arguments == null ? new JSONObject() : arguments);
            return result == null ? ToolResult.error("工具没有返回结果") : result;
        } catch (Exception e) {
            logger.error("AI tool {} failed for user {}", name, context.getUserId(), e);
            return ToolResult.error("工具执行失败: " + e.getMessage());
        }
    }

    private void audit(ToolContext context, String name, JSONObject arguments, ToolResult result, long durationMs) {
        try {
            AiToolAudit audit = new AiToolAudit();
            audit.setUserId(context.getUserId());
            audit.setConversationId(context.getConversationId());
            audit.setToolName(name);
            audit.setArgumentsJson(arguments == null ? "{}" : SensitiveMasker.maskText(JSON.toJSONString(arguments)));
            audit.setResultSummary(SensitiveMasker.maskText(result.getSummary()));
            audit.setSuccess(result.isSuccess());
            audit.setDurationMs((int) durationMs);
            audit.setCreatedAt(new Date());
            auditRepository.save(audit);
        } catch (Exception e) {
            logger.warn("Failed to persist AI tool audit for {}", name, e);
        }
    }
}
