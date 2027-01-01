package cn.gson.oasys.controller.ai;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import cn.gson.oasys.ai.service.ScheduleService;

/**
 * Calendar month view and schedule editing/deleting for the current user.
 */
@RestController
@RequestMapping("/api/workspace/schedules")
public class ScheduleController {

    @Autowired
    private ScheduleService scheduleService;

    @GetMapping("/month")
    public Map<String, Object> month(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String month) {
        return scheduleService.month(userId, month);
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        return scheduleService.update(userId, id, body);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return scheduleService.delete(userId, id);
    }
}
