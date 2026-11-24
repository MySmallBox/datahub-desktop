package com.datahub.dictionary;

import com.datahub.common.ApiResponse;
import com.datahub.dictionary.entity.SysDataDictionary;
import com.datahub.dictionary.entity.SysDataDictionaryItem;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/dictionaries")
public class DictionaryController {

    private final DictionaryService service;

    public DictionaryController(DictionaryService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<List<SysDataDictionary>> list() {
        return ApiResponse.ok(service.list());
    }

    @PostMapping
    public ApiResponse<SysDataDictionary> create(@RequestBody Map<String, String> body) {
        return ApiResponse.ok(service.create(body.get("dictName"), body.get("dictCode"), body.get("description")));
    }

    @PutMapping("/{code}")
    public ApiResponse<Void> update(@PathVariable String code, @RequestBody Map<String, Object> body) {
        Integer status = body.get("status") == null ? null : Integer.valueOf(body.get("status").toString());
        service.update(code, (String) body.get("dictName"), (String) body.get("description"), status);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{code}")
    public ApiResponse<Void> delete(@PathVariable String code) {
        service.delete(code);
        return ApiResponse.ok();
    }

    @GetMapping("/{code}/items")
    public ApiResponse<List<SysDataDictionaryItem>> items(@PathVariable String code) {
        return ApiResponse.ok(service.items(code));
    }

    @PostMapping("/{code}/items")
    public ApiResponse<SysDataDictionaryItem> addItem(@PathVariable String code, @RequestBody Map<String, String> body) {
        return ApiResponse.ok(service.addItem(code, body.get("itemName"), body.get("itemCode"), body.get("description")));
    }

    @PutMapping("/{code}/items/{itemId}")
    public ApiResponse<Void> updateItem(@PathVariable String code, @PathVariable String itemId,
                                        @RequestBody Map<String, Object> body) {
        Integer status = body.get("status") == null ? null : Integer.valueOf(body.get("status").toString());
        service.updateItem(code, itemId, (String) body.get("itemName"), (String) body.get("description"), status);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{code}/items/{itemId}")
    public ApiResponse<Void> deleteItem(@PathVariable String code, @PathVariable String itemId) {
        service.deleteItem(code, itemId);
        return ApiResponse.ok();
    }

    @PutMapping("/{code}/items-sort")
    public ApiResponse<Void> sort(@PathVariable String code, @RequestBody List<String> itemIds) {
        service.sortItems(code, itemIds);
        return ApiResponse.ok();
    }
}