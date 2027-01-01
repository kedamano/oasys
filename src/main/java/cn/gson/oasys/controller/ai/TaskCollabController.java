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

import cn.gson.oasys.ai.service.TaskCollabService;

/**
 * Task collaboration: detail drawer data (subtask checklist, comments,
 * activity log) and AI subtask breakdown.
 */
@RestController
@RequestMapping("/api/workspace/tasks")
public class TaskCollabController {

    @Autowired
    private TaskCollabService taskCollabService;

    @GetMapping("/{id}/detail")
    public Map<String, Object> detail(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return taskCollabService.detail(userId, id);
    }

    @PostMapping("/{id}/subtasks")
    public Map<String, Object> addSubtask(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        String title = body == null || body.get("title") == null ? null : String.valueOf(body.get("title"));
        return taskCollabService.addSubtask(userId, id, title);
    }

    @PostMapping("/{id}/subtasks/ai")
    public Map<String, Object> breakdown(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return taskCollabService.breakdown(userId, id);
    }

    @PostMapping("/{id}/subtasks/{subtaskId}/toggle")
    public Map<String, Object> toggleSubtask(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @PathVariable("subtaskId") Long subtaskId, @RequestBody(required = false) Map<String, Object> body) {
        Boolean done = null;
        if (body != null && body.get("done") != null) {
            done = Boolean.parseBoolean(String.valueOf(body.get("done")));
        }
        return taskCollabService.toggleSubtask(userId, id, subtaskId, done);
    }

    @DeleteMapping("/{id}/subtasks/{subtaskId}")
    public Map<String, Object> deleteSubtask(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @PathVariable("subtaskId") Long subtaskId) {
        return taskCollabService.deleteSubtask(userId, id, subtaskId);
    }

    @PostMapping("/{id}/comments")
    public Map<String, Object> addComment(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        String content = body == null || body.get("content") == null ? null : String.valueOf(body.get("content"));
        return taskCollabService.addComment(userId, id, content);
    }

    @DeleteMapping("/{id}/comments/{commentId}")
    public Map<String, Object> deleteComment(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @PathVariable("commentId") Long commentId) {
        return taskCollabService.deleteComment(userId, id, commentId);
    }
}
