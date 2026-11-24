package com.datahub.metadata;

import com.datahub.common.ApiResponse;
import com.datahub.metadata.dto.TableDtos.*;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/tables")
public class TableController {

    private final DataTableService tableService;
    private final DataFieldService fieldService;
    private final DataIndexService indexService;

    public TableController(DataTableService tableService, DataFieldService fieldService, DataIndexService indexService) {
        this.tableService = tableService;
        this.fieldService = fieldService;
        this.indexService = indexService;
    }

    @GetMapping
    public ApiResponse<Object> list() {
        return ApiResponse.ok(tableService.list());
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody CreateTableRequest req) {
        return ApiResponse.ok(tableService.create(req));
    }

    @GetMapping("/{code}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable String code) {
        return ApiResponse.ok(tableService.detail(code));
    }

    @PutMapping("/{code}")
    public ApiResponse<Void> update(@PathVariable String code, @RequestBody UpdateTableRequest req) {
        tableService.update(code, req);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{code}")
    public ApiResponse<Object> delete(@PathVariable String code,
                                      @RequestParam(defaultValue = "false") boolean confirm) {
        return ApiResponse.ok(tableService.delete(code, confirm));
    }

    @GetMapping("/{code}/fields")
    public ApiResponse<Object> fields(@PathVariable String code) {
        return ApiResponse.ok(tableService.detail(code).get("fields"));
    }

    @PostMapping("/{code}/fields")
    public ApiResponse<Object> addField(@PathVariable String code, @RequestBody FieldRequest req) {
        return ApiResponse.ok(fieldService.addField(code, req));
    }

    @PutMapping("/{code}/fields/{fieldCode}")
    public ApiResponse<Object> updateField(@PathVariable String code, @PathVariable String fieldCode,
                                           @RequestBody FieldUpdateRequest req) {
        return ApiResponse.ok(fieldService.update(code, fieldCode, req));
    }

    @DeleteMapping("/{code}/fields/{fieldCode}")
    public ApiResponse<Object> deleteField(@PathVariable String code, @PathVariable String fieldCode,
                                           @RequestParam(defaultValue = "false") boolean confirm) {
        return ApiResponse.ok(fieldService.delete(code, fieldCode, confirm));
    }

    @GetMapping("/{code}/indexes")
    public ApiResponse<Object> indexes(@PathVariable String code) {
        return ApiResponse.ok(indexService.list(code));
    }

    @PostMapping("/{code}/indexes")
    public ApiResponse<Object> createIndex(@PathVariable String code, @RequestBody IndexRequest req) {
        return ApiResponse.ok(indexService.create(code, req));
    }

    @DeleteMapping("/{code}/indexes/{indexId}")
    public ApiResponse<Void> deleteIndex(@PathVariable String code, @PathVariable String indexId) {
        indexService.delete(code, indexId);
        return ApiResponse.ok();
    }
}