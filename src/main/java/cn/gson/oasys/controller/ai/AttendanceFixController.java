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

import cn.gson.oasys.ai.service.AttendanceFixService;

/**
 * Attendance fix requests: submit, list my requests, admin approvals and
 * withdrawal of pending requests.
 */
@RestController
@RequestMapping("/api/workspace/attendance-fixes")
public class AttendanceFixController {

    @Autowired
    private AttendanceFixService attendanceFixService;

    @GetMapping
    public Map<String, Object> list(@SessionAttribute("userId") Long userId) {
        return attendanceFixService.list(userId);
    }

    @PostMapping
    public Map<String, Object> submit(@SessionAttribute("userId") Long userId,
            @RequestBody(required = false) Map<String, Object> body) {
        return attendanceFixService.submit(userId, body);
    }

    @PostMapping("/{id}/approve")
    public Map<String, Object> approve(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        Boolean approve = null;
        String comment = null;
        if (body != null) {
            if (body.get("approve") != null) {
                approve = Boolean.parseBoolean(String.valueOf(body.get("approve")));
            }
            if (body.get("comment") != null) {
                comment = String.valueOf(body.get("comment"));
            }
        }
        return attendanceFixService.approve(userId, id, approve, comment);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> cancel(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return attendanceFixService.cancel(userId, id);
    }
}
