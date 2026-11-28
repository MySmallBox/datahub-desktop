package com.datahub.apppackage;

import com.datahub.common.ApiResponse;
import com.datahub.common.Ids;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/app-packages")
public class AppPackageController {

    private final AppPackageService appPackages;
    private final BuiltinTemplateService templates;

    public AppPackageController(AppPackageService appPackages, BuiltinTemplateService templates) {
        this.appPackages = appPackages;
        this.templates = templates;
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export() {
        byte[] content = appPackages.export();
        String filename = "DataHub-Application-" + Ids.now().replace("-", "").replace(":", "").replace(" ", "-") + ".dhapp";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build());
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.setContentLength(content.length);
        return ResponseEntity.ok().headers(headers).body(content);
    }

    @PostMapping("/preview")
    public ApiResponse<Map<String, Object>> preview(@RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(appPackages.preview(file));
    }

    @PostMapping("/import")
    public ApiResponse<Map<String, Object>> importPackage(@RequestParam("file") MultipartFile file,
                                                         @RequestParam(defaultValue = "FAIL") String conflict) {
        return ApiResponse.ok(appPackages.importPackage(file, conflict));
    }

    @GetMapping("/templates")
    public ApiResponse<List<Map<String, Object>>> templates() {
        return ApiResponse.ok(templates.list());
    }

    @PostMapping("/templates/{code}/install")
    public ApiResponse<Map<String, Object>> install(@PathVariable String code,
                                                     @RequestParam(defaultValue = "FAIL") String conflict) {
        return ApiResponse.ok(templates.install(code, conflict));
    }
}
