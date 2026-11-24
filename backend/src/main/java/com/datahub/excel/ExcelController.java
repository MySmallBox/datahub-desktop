package com.datahub.excel;

import com.datahub.common.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/excel/{tableCode}")
public class ExcelController {

    private final ExcelService service;

    public ExcelController(ExcelService service) {
        this.service = service;
    }

    @GetMapping("/template")
    public void template(@PathVariable String tableCode, HttpServletResponse response) throws Exception {
        service.exportTemplate(tableCode, response);
    }

    @PostMapping("/export")
    public void export(@PathVariable String tableCode, @RequestBody Map<String, Object> body,
                       HttpServletResponse response) throws Exception {
        service.export(tableCode, body, response);
    }

    @PostMapping("/import")
    public ApiResponse<Map<String, Object>> importData(@PathVariable String tableCode,
                                                       @RequestParam("file") MultipartFile file,
                                                       @RequestParam(defaultValue = "ALL") String strategy) {
        return ApiResponse.ok(service.importData(tableCode, file, strategy));
    }

    @PostMapping("/error-file")
    public void errorFile(@RequestBody Map<String, Object> body, HttpServletResponse response) throws Exception {
        service.errorFile(body, response);
    }
}