package com.datahub.report;

import com.datahub.common.ApiResponse;
import com.datahub.report.entity.SysReport;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<List<SysReport>> list() {
        return ApiResponse.ok(service.list());
    }

    @PostMapping
    public ApiResponse<SysReport> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.create(body));
    }

    @GetMapping("/{code}")
    public ApiResponse<SysReport> detail(@PathVariable String code) {
        return ApiResponse.ok(service.require(code));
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

    @GetMapping("/{code}/data")
    public ApiResponse<Map<String, Object>> data(@PathVariable String code) {
        return ApiResponse.ok(service.data(code));
    }
}