package com.datahub.view;

import com.datahub.common.ApiResponse;
import com.datahub.common.PageResult;
import com.datahub.engine.dto.QueryRequest;
import com.datahub.view.entity.SysView;
import com.datahub.view.entity.SysViewField;
import com.datahub.view.entity.SysViewWriteMapping;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/views")
public class ViewController {

    private final ViewService service;

    public ViewController(ViewService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<List<SysView>> list() {
        return ApiResponse.ok(service.list());
    }

    @PostMapping
    public ApiResponse<SysView> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.create(body));
    }

    @GetMapping("/{code}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable String code) {
        SysView v = service.require(code);
        return ApiResponse.ok(Map.of("view", v, "fields", service.fields(v.id),
                "mapping", service.getMapping(code) == null ? Map.of() : service.getMapping(code)));
    }

    @PutMapping("/{code}")
    public ApiResponse<Void> update(@PathVariable String code, @RequestBody Map<String, Object> body) {
        service.update(code, body);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{code}")
    public ApiResponse<Void> delete(@PathVariable String code) {
        service.delete(code);
        return ApiResponse.ok();
    }

    @PostMapping("/execute")
    public ApiResponse<Map<String, Object>> execute(@RequestBody Map<String, Object> body) {
        String sql = (String) body.get("sql");
        int limit = body.get("limit") instanceof Number n ? n.intValue() : 1000;
        return ApiResponse.ok(service.execute(sql, limit));
    }

    @PostMapping("/{code}/detect-fields")
    public ApiResponse<List<SysViewField>> detectFields(@PathVariable String code) {
        return ApiResponse.ok(service.detectFields(code));
    }

    @PutMapping("/{code}/fields")
    public ApiResponse<Void> saveFields(@PathVariable String code, @RequestBody List<Map<String, Object>> items) {
        service.saveFields(code, items);
        return ApiResponse.ok();
    }

    @PostMapping("/{code}/query")
    public ApiResponse<PageResult<Map<String, Object>>> query(@PathVariable String code, @RequestBody QueryRequest req) {
        return ApiResponse.ok(service.queryData(code, req));
    }

    @PutMapping("/{code}/mapping")
    public ApiResponse<Void> saveMapping(@PathVariable String code, @RequestBody Map<String, Object> body) {
        service.saveMapping(code, body);
        return ApiResponse.ok();
    }

    @PutMapping("/{code}/data/{pkValue}")
    public ApiResponse<Void> writeUpdate(@PathVariable String code, @PathVariable String pkValue,
                                         @RequestBody Map<String, Object> values) {
        service.writeUpdate(code, pkValue, values);
        return ApiResponse.ok();
    }

    @PostMapping("/{code}/data")
    public ApiResponse<Void> writeCreate(@PathVariable String code, @RequestBody Map<String, Object> values) {
        service.writeCreate(code, values);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{code}/data/{pkValue}")
    public ApiResponse<Void> writeDelete(@PathVariable String code, @PathVariable String pkValue) {
        service.writeDelete(code, pkValue);
        return ApiResponse.ok();
    }
}