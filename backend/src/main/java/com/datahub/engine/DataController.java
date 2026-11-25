package com.datahub.engine;

import com.datahub.common.ApiResponse;
import com.datahub.common.PageResult;
import com.datahub.engine.dto.QueryRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/data/{tableCode}")
public class DataController {

    private final DynamicDataService service;

    public DataController(DynamicDataService service) {
        this.service = service;
    }

    @PostMapping("/query")
    public ApiResponse<PageResult<Map<String, Object>>> query(@PathVariable String tableCode,
                                                              @RequestBody QueryRequest req) {
        return ApiResponse.ok(service.query(tableCode, req));
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> querySimple(@PathVariable String tableCode,
                                                                    @RequestParam(defaultValue = "1") long page,
                                                                    @RequestParam(defaultValue = "20") long size,
                                                                    @RequestParam(required = false) String keyword) {
        QueryRequest req = new QueryRequest();
        req.page = (int) page;
        req.size = (int) size;
        req.keyword = keyword;
        return ApiResponse.ok(service.query(tableCode, req));
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> get(@PathVariable String tableCode, @PathVariable String id) {
        return ApiResponse.ok(service.get(tableCode, id));
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(@PathVariable String tableCode,
                                                   @RequestBody Map<String, Object> values) {
        return ApiResponse.ok(service.create(tableCode, values));
    }

    @PutMapping("/{id}")
    public ApiResponse<Void> update(@PathVariable String tableCode, @PathVariable String id,
                                    @RequestBody Map<String, Object> values) {
        service.update(tableCode, id, values);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String tableCode, @PathVariable String id) {
        service.delete(tableCode, id);
        return ApiResponse.ok();
    }

    @PostMapping("/batch-create")
    public ApiResponse<Map<String, Object>> batchCreate(@PathVariable String tableCode,
                                                        @RequestBody Map<String, List<Map<String, Object>>> body) {
        return ApiResponse.ok(service.batchCreate(tableCode, body.get("rows")));
    }

    @PostMapping("/batch-delete")
    public ApiResponse<Map<String, Object>> batchDelete(@PathVariable String tableCode,
                                                        @RequestBody Map<String, List<String>> body) {
        return ApiResponse.ok(service.batchDelete(tableCode, body.get("ids")));
    }

    @GetMapping("/recycle")
    public ApiResponse<PageResult<Map<String, Object>>> recycle(@PathVariable String tableCode,
                                                                @RequestParam(defaultValue = "1") long page,
                                                                @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(service.recycleList(tableCode, page, size));
    }

    @PostMapping("/recycle/{id}/restore")
    public ApiResponse<Void> restore(@PathVariable String tableCode, @PathVariable String id) {
        service.restore(tableCode, id);
        return ApiResponse.ok();
    }

    @DeleteMapping("/recycle/{id}")
    public ApiResponse<Void> purge(@PathVariable String tableCode, @PathVariable String id) {
        service.purge(tableCode, id);
        return ApiResponse.ok();
    }

    @GetMapping("/relation-options/{fieldCode}")
    public ApiResponse<List<Map<String, Object>>> relationOptions(@PathVariable String tableCode,
                                                                  @PathVariable String fieldCode,
                                                                  @RequestParam(required = false) String keyword,
                                                                  @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.ok(service.relationOptions(tableCode, fieldCode, keyword, limit));
    }
}