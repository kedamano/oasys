package cn.gson.oasys.controller.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import cn.gson.oasys.ai.service.MessageCenterService;

@RestController
@RequestMapping("/api/workspace")
public class MessageCenterController {

    @Autowired
    private MessageCenterService messageCenterService;

    @GetMapping("/message-center/summary")
    public Map<String, Object> summary(@SessionAttribute("userId") Long userId) {
        return messageCenterService.summary(userId);
    }

    @GetMapping("/message-center/messages")
    public Map<String, Object> messages(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false, defaultValue = "inbox") String folder,
            @RequestParam(required = false, defaultValue = "all") String type,
            @RequestParam(required = false, defaultValue = "all") String read,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false, defaultValue = "1") Integer page,
            @RequestParam(required = false, defaultValue = "20") Integer size) {
        return messageCenterService.messages(userId, folder, type, read, keyword, from, to, page, size);
    }

    @GetMapping("/message-center/messages/{id}")
    public Map<String, Object> messageDetail(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return messageCenterService.messageDetail(userId, id);
    }

    @PostMapping("/message-center/messages/read")
    public Map<String, Object> markRead(@SessionAttribute("userId") Long userId,
            @RequestBody(required = false) Map<String, Object> body) {
        return messageCenterService.markRead(userId, ids(body));
    }

    @PostMapping("/message-center/messages/read-all")
    public Map<String, Object> markAllRead(@SessionAttribute("userId") Long userId,
            @RequestBody(required = false) Map<String, Object> body) {
        return messageCenterService.markAllRead(userId, body == null ? null : str(body.get("type")));
    }

    @PostMapping("/message-center/messages/batch")
    public Map<String, Object> batch(@SessionAttribute("userId") Long userId,
            @RequestBody(required = false) Map<String, Object> body) {
        return messageCenterService.batch(userId, ids(body), body == null ? null : str(body.get("action")));
    }

    @PostMapping("/message-center/messages/{id}/star")
    public Map<String, Object> star(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        boolean value = body == null || body.get("starred") == null ? true : bool(body.get("starred"));
        return messageCenterService.setFlag(userId, id, "starred", value);
    }

    @PostMapping("/message-center/messages/{id}/archive")
    public Map<String, Object> archive(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        boolean value = body == null || body.get("archived") == null ? true : bool(body.get("archived"));
        return messageCenterService.setFlag(userId, id, "archived", value);
    }

    @PostMapping("/message-center/messages/{id}/delete")
    public Map<String, Object> delete(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return messageCenterService.setFlag(userId, id, "deleted", true);
    }

    @PostMapping("/message-center/messages/{id}/restore")
    public Map<String, Object> restore(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return messageCenterService.setFlag(userId, id, "deleted", false);
    }

    @GetMapping("/message-center/todo")
    public Map<String, Object> todo(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false, defaultValue = "all") String type,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false, defaultValue = "false") Boolean overdue,
            @RequestParam(required = false, defaultValue = "due") String sort,
            @RequestParam(required = false, defaultValue = "1") Integer page,
            @RequestParam(required = false, defaultValue = "20") Integer size) {
        return messageCenterService.todo(userId, type, keyword, Boolean.TRUE.equals(overdue), sort, page, size);
    }

    @GetMapping("/message-center/done")
    public Map<String, Object> done(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false, defaultValue = "all") String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false, defaultValue = "1") Integer page,
            @RequestParam(required = false, defaultValue = "20") Integer size) {
        return messageCenterService.done(userId, type, status, keyword, from, to, page, size);
    }

    @PostMapping("/tasks/{id}/accept")
    public Map<String, Object> acceptTask(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return messageCenterService.acceptTask(userId, id);
    }

    @PostMapping("/tasks/{id}/complete")
    public Map<String, Object> completeTask(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return messageCenterService.completeTask(userId, id);
    }

    @PostMapping("/tasks/{id}/status")
    public Map<String, Object> changeTaskStatus(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        Object status = body == null ? null : (body.get("status") != null ? body.get("status") : body.get("statusId"));
        return messageCenterService.changeTaskStatus(userId, id, status);
    }

    private List<Long> ids(Map<String, Object> body) {
        List<Long> list = new ArrayList<>();
        if (body == null || !(body.get("ids") instanceof List)) {
            return list;
        }
        for (Object raw : (List<?>) body.get("ids")) {
            if (raw instanceof Number) {
                list.add(((Number) raw).longValue());
            } else if (raw != null) {
                try {
                    list.add(Long.parseLong(String.valueOf(raw).trim()));
                } catch (NumberFormatException ignored) {
                    // skip invalid id
                }
            }
        }
        return list;
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private boolean bool(Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        return "true".equalsIgnoreCase(String.valueOf(value));
    }
}
