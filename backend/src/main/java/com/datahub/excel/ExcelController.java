package com.datahub.excel;

import com.datahub.common.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/excel/{tableCode}")
public class ExcelController {

    private final ExcelService service;
    private final ExcelTemplateService templateService;

    public ExcelController(ExcelService service, ExcelTemplateService templateService) {
        this.service = service;
        this.templateService = templateService;
    }

    @GetMapping("/templates")
    public ApiResponse<List<Map<String, Object>>> templates(@PathVariable String tableCode) {
        return ApiResponse.ok(templateService.listTemplates(tableCode));
    }

    @GetMapping("/templates/{type}/{templateCode}")
    public ApiResponse<Map<String, Object>> template(@PathVariable String tableCode,
                                                     @PathVariable String type,
                                                     @PathVariable String templateCode) {
        return ApiResponse.ok(templateService.getTemplate(tableCode, type, templateCode));
    }

    @PostMapping("/templates/{type}")
    public ApiResponse<Void> createTemplate(@PathVariable String tableCode,
                                            @PathVariable String type,
                                            @RequestBody Map<String, String> body) {
        templateService.createTemplate(tableCode, type, body.get("templateCode"),
                body.get("templateName"), body.get("sourceTemplateCode"));
        return ApiResponse.ok();
    }

    @PutMapping("/templates/{type}/{templateCode}")
    public ApiResponse<Void> saveTemplate(@PathVariable String tableCode,
                                          @PathVariable String type,
                                          @PathVariable String templateCode,
                                          @RequestBody Map<String, Object> body) {
        templateService.saveTemplate(tableCode, type, templateCode, body);
        return ApiResponse.ok();
    }

    @PutMapping("/templates/{type}/{templateCode}/default")
    public ApiResponse<Void> setDefault(@PathVariable String tableCode,
                                        @PathVariable String type,
                                        @PathVariable String templateCode) {
        templateService.setDefault(tableCode, type, templateCode);
        return ApiResponse.ok();
    }

    @DeleteMapping("/templates/{type}/{templateCode}")
    public ApiResponse<Void> deleteTemplate(@PathVariable String tableCode,
                                            @PathVariable String type,
                                            @PathVariable String templateCode) {
        templateService.deleteTemplate(tableCode, type, templateCode);
        return ApiResponse.ok();
    }

    @GetMapping("/template")
    public void template(@PathVariable String tableCode,
                         @RequestParam(required = false) String templateCode,
                         HttpServletResponse response) throws Exception {
        service.exportTemplate(tableCode, templateCode, response);
    }

    @PostMapping("/export")
    public void export(@PathVariable String tableCode, @RequestBody Map<String, Object> body,
                       HttpServletResponse response) throws Exception {
        service.export(tableCode, body, response);
    }

    @PostMapping("/import")
    public ApiResponse<Map<String, Object>> importData(@PathVariable String tableCode,
                                                       @RequestParam("file") MultipartFile file,
                                                       @RequestParam(defaultValue = "ALL") String strategy,
                                                       @RequestParam(required = false) String templateCode) {
        return ApiResponse.ok(service.importData(tableCode, file, strategy, templateCode, Map.of()));
    }

    @PostMapping("/error-file")
    public void errorFile(@RequestBody Map<String, Object> body, HttpServletResponse response) throws Exception {
        service.errorFile(body, response);
    }
}
