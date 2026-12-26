package cn.gson.oasys.controller.ai;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import cn.gson.oasys.ai.service.AiWritingService;

@RestController
@RequestMapping("/api/workspace")
public class AiWritingController {

    @Autowired
    private AiWritingService writingService;

    @PostMapping("/ai/write")
    public Map<String, Object> write(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        String scene = body == null || body.get("scene") == null ? "notice" : String.valueOf(body.get("scene"));
        String prompt = body == null || body.get("prompt") == null ? "" : String.valueOf(body.get("prompt"));
        String tone = body == null || body.get("tone") == null ? "" : String.valueOf(body.get("tone"));
        String context = body == null || body.get("context") == null ? "" : String.valueOf(body.get("context"));
        if (prompt.trim().isEmpty() && context.trim().isEmpty()) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", false);
            result.put("message", "请填写写作要点");
            return result;
        }
        return writingService.write(scene, prompt, tone, context);
    }
}
