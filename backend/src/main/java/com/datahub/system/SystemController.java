package com.datahub.system;

import com.datahub.common.ApiResponse;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api/system")
public class SystemController {

    private final ApplicationContext context;
    private final SystemConfigService configService;
    private final BackupService backupService;

    public SystemController(ApplicationContext context, SystemConfigService configService, BackupService backupService) {
        this.context = context;
        this.configService = configService;
        this.backupService = backupService;
    }

    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        return ApiResponse.ok(Map.of("status", "UP", "app", "DataHub Desktop", "version", "1.0.0"));
    }

    @GetMapping("/config")
    public ApiResponse<Map<String, String>> config() {
        return ApiResponse.ok(configService.getAll());
    }

    @PutMapping("/config")
    public ApiResponse<Void> setConfig(@RequestBody Map<String, String> body) {
        body.forEach(configService::set);
        return ApiResponse.ok();
    }

    @GetMapping("/backups")
    public ApiResponse<List<Map<String, Object>>> backups() {
        return ApiResponse.ok(backupService.list());
    }

    @PostMapping("/backup")
    public ApiResponse<Map<String, Object>> backup() {
        return ApiResponse.ok(backupService.createBackup());
    }

    @PostMapping("/restore")
    public ApiResponse<Map<String, Object>> restore(@RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(backupService.restore(file));
    }

    @GetMapping("/logs")
    public ApiResponse<Map<String, Object>> logs(@RequestParam(required = false) String operType,
                                                 @RequestParam(required = false) String targetCode,
                                                 @RequestParam(defaultValue = "1") long page,
                                                 @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(configService.logs(operType, targetCode, page, size));
    }

    @PostMapping("/shutdown")
    public ApiResponse<Void> shutdown() {
        CompletableFuture.runAsync(() -> {
            try {
                Thread.sleep(200);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            int code = SpringApplication.exit(context, () -> 0);
            System.exit(code);
        });
        return ApiResponse.ok();
    }
}