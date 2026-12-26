package cn.gson.oasys.controller.ai;

import java.util.LinkedHashMap;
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

import cn.gson.oasys.ai.service.EsignService;

@RestController
@RequestMapping("/api/workspace")
public class EsignController {

    @Autowired
    private EsignService esignService;

    @GetMapping("/esign/seals")
    public Map<String, Object> seals(@SessionAttribute("userId") Long userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("seals", esignService.seals(userId));
        return result;
    }

    @PostMapping("/esign/seals")
    public Map<String, Object> createSeal(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        boolean personal = Boolean.TRUE.equals(body.get("personal")) || "true".equals(String.valueOf(body.get("personal")));
        return esignService.createSeal(userId, str(body.get("name")), str(body.get("type")), str(body.get("color")), personal);
    }

    @DeleteMapping("/esign/seals/{id}")
    public Map<String, Object> deleteSeal(@SessionAttribute("userId") Long userId, @PathVariable("id") Long id) {
        return esignService.deleteSeal(userId, id);
    }

    @PostMapping("/esign/sign")
    public Map<String, Object> sign(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        Long bizId = toLong(body.get("bizId"));
        Long sealId = toLong(body.get("sealId"));
        return esignService.sign(userId, str(body.get("title")), str(body.get("docType")), bizId, str(body.get("content")), sealId);
    }

    @GetMapping("/esign/records")
    public Map<String, Object> records(@SessionAttribute("userId") Long userId, @RequestParam(required = false) String keyword) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("records", esignService.records(userId, keyword));
        return result;
    }

    @GetMapping("/esign/records/{id}")
    public Map<String, Object> record(@PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> rec = esignService.record(id);
        result.put("success", rec != null);
        result.put("record", rec);
        return result;
    }

    @PostMapping("/esign/verify")
    public Map<String, Object> verify(@RequestBody Map<String, Object> body) {
        return esignService.verify(toLong(body.get("recordId")), str(body.get("verifyCode")));
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }
}
