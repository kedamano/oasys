package cn.gson.oasys.controller.ai;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import cn.gson.oasys.ai.service.ApiTokenService;
import cn.gson.oasys.ai.service.ExportService;
import cn.gson.oasys.ai.service.OperationLogService;

/**
 * Workspace data exports (CSV) and the personal calendar feed. CSV files are
 * streamed as attachments with a UTF-8 BOM; the ICS feed is available both to
 * the signed-in browser and to external calendar clients via a read-only
 * personal access token generated on the schedule page.
 */
@RestController
@RequestMapping("/api/workspace")
public class ExportController {

    private static final String SUBSCRIPTION_TOKEN_NAME = "日历订阅";

    @Autowired
    private ExportService exportService;

    @Autowired
    private ApiTokenService tokenService;

    @Autowired
    private OperationLogService operationLogService;

    @GetMapping("/export/tasks")
    public ResponseEntity<byte[]> exportTasks(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false) String status) {
        return csv(exportService.tasksCsv(userId, status), "tasks.csv", "我的任务.csv");
    }

    @GetMapping("/export/approvals")
    public ResponseEntity<byte[]> exportApprovals(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false, defaultValue = "pending") String scope,
            @RequestParam(required = false) String status) {
        boolean mine = "mine".equalsIgnoreCase(scope);
        String ascii = mine ? "my-processes.csv" : "pending-approvals.csv";
        String utf8 = mine ? "我发起的申请.csv" : "待我审批.csv";
        return csv(exportService.approvalsCsv(userId, scope, status), ascii, utf8);
    }

    @GetMapping("/export/done")
    public ResponseEntity<byte[]> exportDone(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false, defaultValue = "all") String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return csv(exportService.doneCsv(userId, type, status, keyword, from, to), "done.csv", "已办事项.csv");
    }

    @GetMapping("/calendar.ics")
    public ResponseEntity<byte[]> calendar(@SessionAttribute("userId") Long userId,
            @RequestParam(required = false, defaultValue = "false") Boolean download) {
        byte[] body = exportService.calendarIcs(userId).getBytes(StandardCharsets.UTF_8);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "calendar", StandardCharsets.UTF_8));
        headers.set(HttpHeaders.CONTENT_DISPOSITION, Boolean.TRUE.equals(download)
                ? attachment("oasys.ics", "oasys-日程.ics")
                : "inline; filename=\"oasys.ics\"");
        headers.setCacheControl("no-store");
        return new ResponseEntity<>(body, headers, HttpStatus.OK);
    }

    @PostMapping("/calendar/subscription")
    @SuppressWarnings("unchecked")
    public Map<String, Object> subscription(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            Map<String, Object> existing = tokenService.list(userId);
            Object tokens = existing.get("tokens");
            if (tokens instanceof List) {
                for (Object raw : (List<?>) tokens) {
                    if (!(raw instanceof Map)) {
                        continue;
                    }
                    Map<String, Object> token = (Map<String, Object>) raw;
                    Long tokenId = toLong(token.get("id"));
                    if (tokenId != null && SUBSCRIPTION_TOKEN_NAME.equals(token.get("name"))
                            && Boolean.TRUE.equals(token.get("active"))) {
                        tokenService.revoke(userId, tokenId);
                    }
                }
            }
            Map<String, Object> created = tokenService.create(userId, SUBSCRIPTION_TOKEN_NAME, "read", 365);
            String url = "/api/calendar/feed.ics?token=" + created.get("token");
            operationLogService.record(userId, "日程", "生成日历订阅地址", "个人访问令牌", "日历订阅（只读，365 天有效）");
            result.put("success", true);
            result.put("url", url);
            result.put("expiresAt", created.get("expiresAt"));
            result.put("scopes", created.get("scopes"));
            result.put("message", "订阅地址已生成，请复制到日历客户端，旧的订阅地址已自动失效");
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "生成订阅地址失败，请稍后重试");
        }
        return result;
    }

    private ResponseEntity<byte[]> csv(String content, String asciiName, String utf8Name) {
        byte[] body = content.getBytes(StandardCharsets.UTF_8);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
        headers.set(HttpHeaders.CONTENT_DISPOSITION, attachment(asciiName, utf8Name));
        headers.setCacheControl("no-store");
        return new ResponseEntity<>(body, headers, HttpStatus.OK);
    }

    private String attachment(String asciiName, String utf8Name) {
        String encoded = URLEncoder.encode(utf8Name, StandardCharsets.UTF_8).replace("+", "%20");
        return "attachment; filename=\"" + asciiName + "\"; filename*=UTF-8''" + encoded;
    }

    private Long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return value == null ? null : Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
