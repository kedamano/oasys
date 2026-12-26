package cn.gson.oasys.controller.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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

import cn.gson.oasys.ai.service.ExpenseControlService;

@RestController
@RequestMapping("/api/workspace")
public class ExpenseControlController {

    @Autowired
    private ExpenseControlService expenseControlService;

    @PostMapping("/expense/ocr")
    public Map<String, Object> ocr(@RequestBody Map<String, Object> body) {
        return expenseControlService.parseInvoiceText(str(body.get("text")));
    }

    @GetMapping("/expense/policies")
    public Map<String, Object> policies() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("policies", expenseControlService.policies());
        return result;
    }

    @PostMapping("/expense/policies")
    public Map<String, Object> savePolicy(@RequestBody Map<String, Object> body) {
        return expenseControlService.savePolicy(str(body.get("name")), str(body.get("category")),
                toDouble(body.get("limitAmount")), str(body.get("period")));
    }

    @DeleteMapping("/expense/policies/{id}")
    public Map<String, Object> deletePolicy(@PathVariable("id") Long id) {
        return expenseControlService.deletePolicy(id);
    }

    @GetMapping("/expense/invoices")
    public Map<String, Object> invoices(@RequestParam(required = false) String keyword) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("invoices", expenseControlService.invoices(keyword));
        return result;
    }

    @PostMapping("/expense/invoices")
    public Map<String, Object> recordInvoices(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        List<Map<String, Object>> invoices = new ArrayList<>();
        Object raw = body.get("invoices");
        if (raw instanceof List) {
            for (Object o : (List<?>) raw) {
                if (o instanceof Map) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) {
                        m.put(String.valueOf(e.getKey()), e.getValue());
                    }
                    invoices.add(m);
                }
            }
        } else if (body.get("invoiceNo") != null) {
            invoices.add(body);
        }
        Long processId = toLong(body.get("processId"));
        return expenseControlService.recordInvoices(userId, processId, invoices, str(body.get("source")));
    }

    @PostMapping("/expense/check")
    public Map<String, Object> check(@SessionAttribute("userId") Long userId, @RequestBody Map<String, Object> body) {
        List<String> nos = new ArrayList<>();
        Object raw = body.get("invoiceNos");
        if (raw instanceof List) {
            for (Object o : (List<?>) raw) {
                if (o != null) {
                    nos.add(String.valueOf(o));
                }
            }
        } else if (raw != null) {
            for (String part : String.valueOf(raw).split("[,，\\s]+")) {
                if (!part.trim().isEmpty()) {
                    nos.add(part.trim());
                }
            }
        }
        return expenseControlService.checkExpense(userId, toDouble(body.get("amount")), str(body.get("category")),
                nos, toLong(body.get("processId")));
    }

    @GetMapping("/expense/stats")
    public Map<String, Object> stats(@SessionAttribute("userId") Long userId) {
        return expenseControlService.stats(userId);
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

    private static Double toDouble(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }
}
