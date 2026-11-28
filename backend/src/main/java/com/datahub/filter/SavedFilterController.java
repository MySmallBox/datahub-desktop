package com.datahub.filter;

import com.datahub.common.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/data/{tableCode}/filters")
public class SavedFilterController {

    private final SavedFilterService service;

    public SavedFilterController(SavedFilterService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list(@PathVariable String tableCode,
                                                       @RequestParam(defaultValue = "DEFAULT") String listCode) {
        return ApiResponse.ok(service.list(tableCode, listCode));
    }

    @PostMapping
    public ApiResponse<Void> save(@PathVariable String tableCode,
                                  @RequestParam(defaultValue = "DEFAULT") String listCode,
                                  @RequestBody Map<String, Object> body) {
        Object name = body.get("name");
        service.save(tableCode, listCode, name instanceof String text ? text : null, body);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String tableCode, @PathVariable String id) {
        service.delete(tableCode, id);
        return ApiResponse.ok();
    }
}
