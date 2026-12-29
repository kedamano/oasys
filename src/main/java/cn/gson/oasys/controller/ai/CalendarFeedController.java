package cn.gson.oasys.controller.ai;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.alibaba.fastjson.JSON;

import cn.gson.oasys.ai.service.ApiTokenService;
import cn.gson.oasys.ai.service.ExportService;

/**
 * Public iCalendar feed for external calendar clients (Outlook, Apple
 * Calendar, Google Calendar). Authenticated by a read-only personal access
 * token in the query string because calendar clients cannot send cookies.
 */
@RestController
@RequestMapping("/api/calendar")
public class CalendarFeedController {

    @Autowired
    private ApiTokenService tokenService;

    @Autowired
    private ExportService exportService;

    @GetMapping("/feed.ics")
    public ResponseEntity<byte[]> feed(@RequestParam(value = "token", required = false) String token) {
        String raw = token == null ? "" : token.trim();
        ApiTokenService.AuthResult auth = raw.isEmpty()
                ? ApiTokenService.AuthResult.fail(401, "缺少订阅令牌")
                : tokenService.authenticate("Bearer " + raw);
        if (auth.getUserId() == null || !auth.hasScope("read")) {
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("success", false);
            error.put("message", "日历订阅令牌无效或已失效，请在 OASYS 日程页重新生成订阅地址");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(new MediaType("application", "json", StandardCharsets.UTF_8));
            headers.setCacheControl("no-store");
            return new ResponseEntity<>(JSON.toJSONString(error).getBytes(StandardCharsets.UTF_8), headers, HttpStatus.UNAUTHORIZED);
        }
        byte[] body = exportService.calendarIcs(auth.getUserId()).getBytes(StandardCharsets.UTF_8);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "calendar", StandardCharsets.UTF_8));
        headers.set(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"oasys.ics\"");
        headers.setCacheControl("no-store");
        return new ResponseEntity<>(body, headers, HttpStatus.OK);
    }
}
