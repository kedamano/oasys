package cn.gson.oasys.controller.ai;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import cn.gson.oasys.ai.service.NotificationStreamService;

/**
 * Server-Sent Events endpoint used by the workspace shell to refresh counters
 * and surface new notices without polling.
 */
@RestController
@RequestMapping("/api/workspace")
public class NotificationStreamController {

    @Autowired
    private NotificationStreamService streamService;

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@SessionAttribute("userId") Long userId) {
        return streamService.subscribe(userId);
    }
}
