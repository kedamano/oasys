package cn.gson.oasys.controller.ai;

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
import org.springframework.web.bind.annotation.SessionAttribute;

import cn.gson.oasys.ai.service.AnnouncementService;

/**
 * Announcement center: managers publish company notices to everyone, a
 * department or selected colleagues; everyone reads announcements and the
 * publisher reviews read statistics.
 */
@RestController
@RequestMapping("/api/workspace/announcements")
public class AnnouncementController {

    @Autowired
    private AnnouncementService announcementService;

    @GetMapping
    public Map<String, Object> list(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String keyword) {
        return announcementService.list(userId, keyword);
    }

    @GetMapping("/targets")
    public Map<String, Object> targets(@SessionAttribute("userId") Long userId) {
        return announcementService.targets(userId);
    }

    @PostMapping
    public Map<String, Object> publish(@SessionAttribute("userId") Long userId,
            @RequestBody(required = false) Map<String, Object> body) {
        return announcementService.publish(userId, body);
    }

    @GetMapping("/{id}")
    public Map<String, Object> detail(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return announcementService.detail(userId, id);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return announcementService.delete(userId, id);
    }
}
