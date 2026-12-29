package cn.gson.oasys.controller.ai;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import cn.gson.oasys.ai.service.MemoryService;

/**
 * Personal AI memory management: users review, add and delete the long-term
 * facts and preferences the assistant references in every conversation.
 */
@RestController
@RequestMapping("/api/workspace/memories")
public class MemoryController {

    @Autowired
    private MemoryService memoryService;

    @GetMapping
    public Map<String, Object> list(@SessionAttribute("userId") Long userId) {
        return memoryService.list(userId);
    }

    @PostMapping
    public Map<String, Object> add(@SessionAttribute("userId") Long userId, @RequestBody(required = false) Map<String, Object> body) {
        String content = body == null || body.get("content") == null ? "" : String.valueOf(body.get("content"));
        return memoryService.add(userId, content, "manual");
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> remove(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return memoryService.remove(userId, id);
    }

    @DeleteMapping
    public Map<String, Object> clear(@SessionAttribute("userId") Long userId) {
        return memoryService.clear(userId);
    }
}
