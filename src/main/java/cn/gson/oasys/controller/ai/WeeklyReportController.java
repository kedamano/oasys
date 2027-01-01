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

import cn.gson.oasys.ai.service.WeeklyReportService;

/**
 * Weekly review: previews a week's real work data, generates and stores an AI
 * weekly report, lists history and removes old reports.
 */
@RestController
@RequestMapping("/api/workspace/weekly-reports")
public class WeeklyReportController {

    @Autowired
    private WeeklyReportService weeklyReportService;

    @GetMapping
    public Map<String, Object> list(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false, defaultValue = "20") int limit) {
        return weeklyReportService.list(userId, limit);
    }

    @GetMapping("/preview")
    public Map<String, Object> preview(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String weekStart) {
        return weeklyReportService.preview(userId, weekStart);
    }

    @PostMapping
    public Map<String, Object> generate(@SessionAttribute("userId") Long userId,
            @RequestBody(required = false) Map<String, Object> body) {
        String weekStart = body == null || body.get("weekStart") == null ? null : String.valueOf(body.get("weekStart"));
        return weeklyReportService.generate(userId, weekStart);
    }

    @GetMapping("/{id}")
    public Map<String, Object> detail(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return weeklyReportService.detail(userId, id);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return weeklyReportService.delete(userId, id);
    }
}
