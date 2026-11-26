package com.datahub.file;

import com.datahub.common.ApiResponse;
import com.datahub.common.PageResult;
import com.datahub.file.entity.SysFile;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/files")
public class FileController {

    private final FileService service;

    public FileController(FileService service) {
        this.service = service;
    }

    @PostMapping("/upload")
    public ApiResponse<SysFile> upload(@RequestParam("file") MultipartFile file,
                                       @RequestParam(defaultValue = "attachment") String kind) {
        return ApiResponse.ok(service.upload(file, kind));
    }

    @GetMapping("/{id}/info")
    public ApiResponse<SysFile> info(@PathVariable String id) {
        return ApiResponse.ok(service.require(id));
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable String id) {
        SysFile f = service.require(id);
        Resource resource = new FileSystemResource(service.resolve(f));
        String encoded = URLEncoder.encode(f.fileName, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(f.fileSize)
                .body(resource);
    }

    @GetMapping("/{id}/preview")
    public ResponseEntity<Resource> preview(@PathVariable String id) {
        SysFile f = service.require(id);
        Resource resource = new FileSystemResource(service.resolve(f));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.mimeType == null ? "application/octet-stream" : f.mimeType))
                .body(resource);
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        service.delete(id);
        return ApiResponse.ok();
    }

    @GetMapping("/by-table/{tableCode}")
    public ApiResponse<List<SysFile>> byTable(@PathVariable String tableCode) {
        return ApiResponse.ok(service.listByTable(tableCode));
    }

    @GetMapping
    public ApiResponse<PageResult<SysFile>> list(@RequestParam(required = false) String keyword,
                                                 @RequestParam(defaultValue = "1") long page,
                                                 @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(service.list(keyword, page, size));
    }
}