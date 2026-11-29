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
    private final TableRelationDataService tableRelationDataService;
    private final com.datahub.excel.ExcelService excelService;

    public DataController(DynamicDataService service, TableRelationDataService tableRelationDataService,
                          com.datahub.excel.ExcelService excelService) {
        this.service = service;
        this.tableRelationDataService = tableRelationDataService;
        this.excelService = excelService;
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

    @GetMapping("/{id}/relations")
    public ApiResponse<Map<String, Object>> relations(@PathVariable String tableCode, @PathVariable String id,
                                                       @RequestParam(defaultValue = "DEFAULT") String detailCode) {
        return ApiResponse.ok(tableRelationDataService.detail(tableCode, id, detailCode));
    }

    @PostMapping("/{id}/relations/{relationId}/query")
    public ApiResponse<PageResult<Map<String, Object>>> queryRelation(@PathVariable String tableCode,
                                                                      @PathVariable String id,
                                                                      @PathVariable String relationId,
                                                                      @RequestBody QueryRequest req) {
        return ApiResponse.ok(tableRelationDataService.queryList(tableCode, id, relationId, req));
    }

    @GetMapping("/{id}/relations/{relationId}/create-context")
    public ApiResponse<Map<String, Object>> relationCreateContext(@PathVariable String tableCode,
                                                                   @PathVariable String id,
                                                                   @PathVariable String relationId) {
        return ApiResponse.ok(tableRelationDataService.createContext(tableCode, id, relationId));
    }

    @PostMapping("/{id}/relations/{relationId}/create")
    public ApiResponse<Map<String, Object>> createRelationRecord(@PathVariable String tableCode,
                                                                  @PathVariable String id,
                                                                  @PathVariable String relationId,
                                                                  @RequestBody Map<String, Object> values) {
        return ApiResponse.ok(tableRelationDataService.createRelated(tableCode, id, relationId, values));
    }

    @PostMapping("/{id}/relations/{relationId}/import")
    public ApiResponse<Map<String, Object>> importRelationRecord(@PathVariable String tableCode,
                                                                   @PathVariable String id,
                                                                   @PathVariable String relationId,
                                                                   @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
                                                                   @RequestParam(defaultValue = "ALL") String strategy,
                                                                   @RequestParam(required = false) String templateCode) {
        Map<String, Object> context = tableRelationDataService.createContext(tableCode, id, relationId);
        if (!Boolean.TRUE.equals(context.get("canCreate"))) {
            throw com.datahub.common.BizException.conflict(
                    java.util.Objects.toString(context.get("reason"), "当前关联上下文不允许新增"));
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> initial = (Map<String, Object>) context.get("initial");
        if (initial.isEmpty()) {
            throw com.datahub.common.BizException.badRequest("该关联方向不支持从当前记录直接导入");
        }
        return ApiResponse.ok(excelService.importData((String) context.get("tableCode"), file, strategy, templateCode, initial));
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
                                                                  @RequestParam(defaultValue = "20") int limit,
                                                                  @RequestParam(required = false) String valueFieldCode) {
        return ApiResponse.ok(service.relationOptions(tableCode, fieldCode, keyword, limit, valueFieldCode));
    }
}