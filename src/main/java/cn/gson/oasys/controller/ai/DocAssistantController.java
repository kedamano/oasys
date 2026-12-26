package cn.gson.oasys.controller.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import cn.gson.oasys.ai.service.AiWritingService;

@RestController
@RequestMapping("/api/workspace")
public class DocAssistantController {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AiWritingService writingService;

    @GetMapping("/ai/sensitive-words")
    public Map<String, Object> words() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> words = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT id, word, category, created_at FROM ai_sensitive_word ORDER BY id")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", row.get("id"));
            item.put("word", row.get("word"));
            item.put("category", row.get("category") == null ? "其他" : row.get("category"));
            words.add(item);
        }
        result.put("success", true);
        result.put("words", words);
        return result;
    }

    @PostMapping("/ai/sensitive-words")
    public Map<String, Object> addWord(@RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        String word = optString(body, "word");
        if (word.isEmpty()) {
            result.put("success", false);
            result.put("message", "请填写敏感词");
            return result;
        }
        String category = optString(body, "category");
        jdbc.update("INSERT IGNORE INTO ai_sensitive_word (word, category, created_at) VALUES (?, ?, NOW())",
                word, category.isEmpty() ? "自定义" : category);
        result.put("success", true);
        result.put("message", "已添加敏感词「" + word + "」");
        return result;
    }

    @DeleteMapping("/ai/sensitive-words/{id}")
    public Map<String, Object> deleteWord(@PathVariable("id") Long id) {
        Map<String, Object> result = new LinkedHashMap<>();
        int deleted = jdbc.update("DELETE FROM ai_sensitive_word WHERE id = ?", id);
        result.put("success", deleted > 0);
        result.put("message", deleted > 0 ? "已删除敏感词" : "敏感词不存在");
        return result;
    }

    @PostMapping("/ai/sensitive-check")
    public Map<String, Object> sensitiveCheck(@RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        String text = optString(body, "text");
        if (text.isEmpty()) {
            result.put("success", false);
            result.put("message", "请粘贴需要检测的文本");
            return result;
        }
        List<Map<String, Object>> words = jdbc.queryForList("SELECT word, category FROM ai_sensitive_word ORDER BY id");
        return writingService.sensitiveCheck(text, words);
    }

    @PostMapping("/ai/contract-review")
    public Map<String, Object> contractReview(@RequestBody Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        String text = optString(body, "text");
        if (text.isEmpty()) {
            result.put("success", false);
            result.put("message", "请粘贴合同文本");
            return result;
        }
        if (text.length() < 20) {
            result.put("success", false);
            result.put("message", "合同文本过短，请粘贴完整合同内容");
            return result;
        }
        return writingService.reviewContract(text);
    }

    private String optString(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return "";
        }
        return String.valueOf(body.get(key)).trim();
    }
}
