package com.datahub.layout;

import com.datahub.common.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/layouts/{tableCode}")
public class LayoutController {

    private final LayoutService service;

    public LayoutController(LayoutService service) {
        this.service = service;
    }

    @GetMapping("/form")
    public ApiResponse<Map<String, Object>> getForm(@PathVariable String tableCode) {
        return ApiResponse.ok(service.getForm(tableCode));
    }

    @PutMapping("/form")
    public ApiResponse<Void> saveForm(@PathVariable String tableCode, @RequestBody Map<String, Object> payload) {
        service.saveForm(tableCode, payload);
        return ApiResponse.ok();
    }

    @GetMapping("/list")
    public ApiResponse<Map<String, Object>> getList(@PathVariable String tableCode) {
        return ApiResponse.ok(service.getList(tableCode));
    }

    @PutMapping("/list")
    public ApiResponse<Void> saveList(@PathVariable String tableCode, @RequestBody Map<String, Object> payload) {
        service.saveList(tableCode, payload);
        return ApiResponse.ok();
    }

    @GetMapping("/detail")
    public ApiResponse<Map<String, Object>> getDetail(@PathVariable String tableCode) {
        return ApiResponse.ok(service.getDetail(tableCode));
    }

    @PutMapping("/detail")
    public ApiResponse<Void> saveDetail(@PathVariable String tableCode, @RequestBody Map<String, Object> config) {
        service.saveDetail(tableCode, config);
        return ApiResponse.ok();
    }
}