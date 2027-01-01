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

import cn.gson.oasys.ai.service.ProcessCommentService;

/**
 * Approval discussion: comments under an approval process for the applicant,
 * reviewers and administrators.
 */
@RestController
@RequestMapping("/api/workspace/processes/{processId}/comments")
public class ProcessCommentController {

    @Autowired
    private ProcessCommentService processCommentService;

    @GetMapping
    public Map<String, Object> list(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId) {
        return processCommentService.list(userId, processId);
    }

    @PostMapping
    public Map<String, Object> add(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId,
            @RequestBody(required = false) Map<String, Object> body) {
        String content = body == null || body.get("content") == null ? null : String.valueOf(body.get("content"));
        return processCommentService.add(userId, processId, content);
    }

    @DeleteMapping("/{commentId}")
    public Map<String, Object> delete(@SessionAttribute("userId") Long userId, @PathVariable("processId") Long processId,
            @PathVariable("commentId") Long commentId) {
        return processCommentService.delete(userId, processId, commentId);
    }
}
