package com.datahub.menu;

import com.datahub.common.ApiResponse;
import com.datahub.menu.entity.SysMenu;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/menus")
public class MenuController {

    private final MenuService service;

    public MenuController(MenuService service) {
        this.service = service;
    }

    @GetMapping("/tree")
    public ApiResponse<List<Map<String, Object>>> tree(@RequestParam(defaultValue = "false") boolean enabledOnly) {
        return ApiResponse.ok(service.tree(enabledOnly));
    }

    @PostMapping
    public ApiResponse<SysMenu> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.create(body));
    }

    @PutMapping("/{id}")
    public ApiResponse<Void> update(@PathVariable String id, @RequestBody Map<String, Object> body) {
        service.update(id, body);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        service.delete(id);
        return ApiResponse.ok();
    }

    @PutMapping("/sort")
    public ApiResponse<Void> sort(@RequestBody List<Map<String, Object>> moves) {
        service.sort(moves);
        return ApiResponse.ok();
    }
}