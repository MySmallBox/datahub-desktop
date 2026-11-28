package com.datahub.layout;

import com.datahub.common.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/layouts/{tableCode}")
public class LayoutController {

    private final LayoutService service;
    private final ButtonService buttonService;

    public LayoutController(LayoutService service, ButtonService buttonService) {
        this.service = service;
        this.buttonService = buttonService;
    }

    @GetMapping("/forms")
    public ApiResponse<Object> listForms(@PathVariable String tableCode) {
        return ApiResponse.ok(service.listForms(tableCode));
    }

    @PostMapping("/forms")
    public ApiResponse<Void> createForm(@PathVariable String tableCode, @RequestBody Map<String, String> body) {
        service.createForm(tableCode, body.get("formCode"), body.get("formName"));
        return ApiResponse.ok();
    }

    @GetMapping("/forms/{formCode}")
    public ApiResponse<Map<String, Object>> getFormByCode(@PathVariable String tableCode, @PathVariable String formCode) {
        return ApiResponse.ok(service.getForm(tableCode, formCode));
    }

    @PutMapping("/forms/{formCode}")
    public ApiResponse<Void> saveFormByCode(@PathVariable String tableCode, @PathVariable String formCode,
                                            @RequestBody Map<String, Object> payload) {
        service.saveForm(tableCode, formCode, payload);
        return ApiResponse.ok();
    }

    @DeleteMapping("/forms/{formCode}")
    public ApiResponse<Void> deleteForm(@PathVariable String tableCode, @PathVariable String formCode) {
        service.deleteForm(tableCode, formCode);
        return ApiResponse.ok();
    }

    @GetMapping("/details")
    public ApiResponse<Object> listDetails(@PathVariable String tableCode) {
        return ApiResponse.ok(service.listDetails(tableCode));
    }

    @PostMapping("/details")
    public ApiResponse<Void> createDetail(@PathVariable String tableCode, @RequestBody Map<String, String> body) {
        service.createDetail(tableCode, body.get("detailCode"), body.get("detailName"));
        return ApiResponse.ok();
    }

    @GetMapping("/details/{detailCode}")
    public ApiResponse<Map<String, Object>> getDetailByCode(@PathVariable String tableCode,
                                                            @PathVariable String detailCode) {
        return ApiResponse.ok(service.getDetail(tableCode, detailCode));
    }

    @PutMapping("/details/{detailCode}")
    public ApiResponse<Void> saveDetailByCode(@PathVariable String tableCode, @PathVariable String detailCode,
                                              @RequestBody Map<String, Object> payload) {
        service.saveDetail(tableCode, detailCode, payload);
        return ApiResponse.ok();
    }

    @DeleteMapping("/details/{detailCode}")
    public ApiResponse<Void> deleteDetail(@PathVariable String tableCode, @PathVariable String detailCode) {
        service.deleteDetail(tableCode, detailCode);
        return ApiResponse.ok();
    }

    @GetMapping("/buttons")
    public ApiResponse<Object> buttons(@PathVariable String tableCode,
                                      @RequestParam(defaultValue = "DEFAULT") String listCode) {
        return ApiResponse.ok(buttonService.listConfig(tableCode, listCode));
    }

    @PutMapping("/buttons")
    public ApiResponse<Void> saveButtons(@PathVariable String tableCode,
                                         @RequestParam(defaultValue = "DEFAULT") String listCode,
                                         @RequestBody List<Map<String, Object>> buttons) {
        buttonService.saveAll(tableCode, listCode, buttons);
        return ApiResponse.ok();
    }

    @GetMapping("/form")
    public ApiResponse<Map<String, Object>> getForm(@PathVariable String tableCode) {
        return ApiResponse.ok(service.getForm(tableCode));
    }

    @PutMapping("/form")
    public ApiResponse<Void> saveForm(@PathVariable String tableCode, @RequestBody Map<String, Object> payload) {
        service.saveForm(tableCode, payload);
        return ApiResponse.ok();
    }

    @GetMapping("/lists")
    public ApiResponse<Object> listLists(@PathVariable String tableCode) {
        return ApiResponse.ok(service.listLists(tableCode));
    }

    @PostMapping("/lists")
    public ApiResponse<Void> createList(@PathVariable String tableCode, @RequestBody Map<String, String> body) {
        service.createList(tableCode, body.get("listCode"), body.get("listName"), body.get("sourceListCode"));
        return ApiResponse.ok();
    }

    @DeleteMapping("/lists/{listCode}")
    public ApiResponse<Void> deleteList(@PathVariable String tableCode, @PathVariable String listCode) {
        service.deleteList(tableCode, listCode);
        return ApiResponse.ok();
    }

    @GetMapping("/lists/{listCode}")
    public ApiResponse<Map<String, Object>> getListByCode(@PathVariable String tableCode, @PathVariable String listCode) {
        return ApiResponse.ok(service.getList(tableCode, listCode));
    }

    @PutMapping("/lists/{listCode}")
    public ApiResponse<Void> saveListByCode(@PathVariable String tableCode, @PathVariable String listCode,
                                            @RequestBody Map<String, Object> payload) {
        service.saveList(tableCode, listCode, payload);
        return ApiResponse.ok();
    }

    @GetMapping("/list")
    public ApiResponse<Map<String, Object>> getList(@PathVariable String tableCode) {
        return ApiResponse.ok(service.getList(tableCode));
    }

    @PutMapping("/list")
    public ApiResponse<Void> saveList(@PathVariable String tableCode, @RequestBody Map<String, Object> payload) {
        service.saveList(tableCode, payload);
        return ApiResponse.ok();
    }

    @GetMapping("/detail")
    public ApiResponse<Map<String, Object>> getDetail(@PathVariable String tableCode) {
        return ApiResponse.ok(service.getDetail(tableCode));
    }

    @PutMapping("/detail")
    public ApiResponse<Void> saveDetail(@PathVariable String tableCode, @RequestBody Map<String, Object> config) {
        service.saveDetail(tableCode, config);
        return ApiResponse.ok();
    }
}
