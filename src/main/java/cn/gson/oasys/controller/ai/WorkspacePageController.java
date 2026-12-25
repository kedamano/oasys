package cn.gson.oasys.controller.ai;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the AI-native workspace SPA for /workspace and its client-side routes.
 */
@Controller
public class WorkspacePageController {

    @GetMapping({"/workspace", "/workspace/**"})
    public String workspace() {
        return "forward:/app/index.html";
    }
}
