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

import cn.gson.oasys.ai.service.PromptService;

@RestController
@RequestMapping("/api/workspace")
public class PromptController {

    @Autowired
    private PromptService promptService;

    @GetMapping("/prompts")
    public Map<String, Object> list() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("prompts", promptService.list());
        return result;
    }

    @PostMapping("/prompts")
    public Map<String, Object> create(@RequestBody Map<String, Object> body) {
        return promptService.create(str(body.get("key")), str(body.get("name")), str(body.get("content")),
                toInt(body.get("weight")), toBool(body.get("enabled")));
    }

    @PutMapping("/prompts/{id}")
    public Map<String, Object> update(@PathVariable("id") Long id, @RequestBody Map<String, Object> body) {
        return promptService.update(id, str(body.get("name")), str(body.get("content")),
                toInt(body.get("weight")), toBool(body.get("enabled")));
    }

    @DeleteMapping("/prompts/{id}")
    public Map<String, Object> delete(@PathVariable("id") Long id) {
        return promptService.delete(id);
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
