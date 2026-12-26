package cn.gson.oasys.controller.ai;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import cn.gson.oasys.ai.service.CollectService;

@RestController
@RequestMapping("/api/workspace")
public class CollectController {

    @Autowired
    private CollectService collectService;

    @GetMapping("/collect/sources")
    public Map<String, Object> sources() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("sources", collectService.sources());
        return result;
    }

    @PostMapping("/collect/sources")
    public Map<String, Object> createSource(@RequestBody Map<String, Object> body) {
        return collectService.createSource(str(body.get("name")), str(body.get("url")), str(body.get("category")));
    }

    @DeleteMapping("/collect/sources/{id}")
    public Map<String, Object> deleteSource(@PathVariable("id") Long id) {
        return collectService.deleteSource(id);
    }

    @PostMapping("/collect/fetch")
    public Map<String, Object> fetch(@RequestBody(required = false) Map<String, Object> body) {
        Long sourceId = body == null ? null : toLong(body.get("sourceId"));
        if (sourceId != null) {
            return collectService.fetchSource(sourceId);
        }
        return collectService.fetchAll();
    }

    @GetMapping("/collect/items")
    public Map<String, Object> items(@RequestParam(required = false) String keyword, @RequestParam(required = false) Long sourceId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("items", collectService.items(keyword, sourceId));
        return result;
    }

    @PostMapping("/collect/items/{id}/push")
    public Map<String, Object> push(@PathVariable("id") Long id) {
        return collectService.pushItem(id);
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }
}
