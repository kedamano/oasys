package cn.gson.oasys.controller.ai;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import cn.gson.oasys.ai.service.OperationLogService;
import cn.gson.oasys.ai.service.PromptService;

@RestController
@RequestMapping("/api/workspace")
public class PromptController {

    @Autowired
    private PromptService promptService;

    @Autowired
    private OperationLogService operationLogService;

    @GetMapping("/prompts")
    public Map<String, Object> list() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("prompts", promptService.list());
        return result;
    }

    @PostMapping("/prompts")
    public Map<String, Object> create(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = promptService.create(str(body.get("key")), str(body.get("name")), str(body.get("content")),
                toInt(body.get("weight")), toBool(body.get("enabled")));
        if (Boolean.TRUE.equals(result.get("success"))) {
            operationLogService.record(userId, "提示词", "创建版本", str(body.get("key")), str(body.get("name")));
        }
        return result;
    }

    @PutMapping("/prompts/{id}")
    public Map<String, Object> update(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> result = promptService.update(id, str(body.get("name")), str(body.get("content")),
                toInt(body.get("weight")), toBool(body.get("enabled")));
        if (Boolean.TRUE.equals(result.get("success"))) {
            operationLogService.record(userId, "提示词", "更新版本", "#" + id, str(body.get("name")));
        }
        return result;
    }

    @DeleteMapping("/prompts/{id}")
    public Map<String, Object> delete(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        Map<String, Object> result = promptService.delete(id);
        if (Boolean.TRUE.equals(result.get("success"))) {
            operationLogService.record(userId, "提示词", "删除版本", "#" + id, "");
        }
        return result;
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static Integer toInt(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }

    private static Boolean toBool(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        return "true".equalsIgnoreCase(String.valueOf(value)) || "1".equals(String.valueOf(value));
    }
}
