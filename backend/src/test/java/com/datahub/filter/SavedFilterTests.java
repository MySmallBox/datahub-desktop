package com.datahub.filter;

import com.datahub.common.BizException;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.dto.TableDtos.CreateTableRequest;
import com.datahub.metadata.dto.TableDtos.FieldRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class SavedFilterTests {

    @TempDir(cleanup = org.junit.jupiter.api.io.CleanupMode.NEVER)
    static Path tempDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) throws Exception {
        Files.createDirectories(tempDir.resolve("database"));
        Files.createDirectories(tempDir.resolve("logs"));
        registry.add("datahub.data-dir", tempDir::toString);
    }

    @Autowired
    SavedFilterService service;
    @Autowired
    DataTableService tableService;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setup() {
        createTable("FILTERTEST");
        createTable("FILTEROTHER");
        jdbc.update("DELETE FROM sys_saved_filter");
    }

    @Test
    void savesUpdatesListsAndDeletesPerTableAndList() {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("name", "我的筛选");
        query.put("keyword", "张三");
        query.put("conditions", List.of(Map.of("fieldCode", "name", "op", "LIKE", "value", "张")));
        query.put("sorts", List.of(Map.of("fieldCode", "update_time", "dir", "DESC")));
        query.put("page", 3);
        query.put("size", 50);
        service.save("FILTERTEST", "DEFAULT", " 我的筛选 ", query);
        List<Map<String, Object>> saved = service.list("FILTERTEST", "DEFAULT");
        assertEquals(1, saved.size());
        String id = (String) saved.get(0).get("id");
        Map<String, Object> stored = (Map<String, Object>) saved.get(0).get("query");
        assertEquals(Set.of("keyword", "conditions", "sorts"), stored.keySet());
        assertEquals("张三", stored.get("keyword"));
        assertFalse(stored.containsKey("page"));
        assertFalse(stored.containsKey("size"));

        Map<String, Object> update = Map.of("keyword", "李四", "conditions", List.of(), "sorts", List.of());
        service.save("FILTERTEST", "DEFAULT", "我的筛选", update);
        saved = service.list("FILTERTEST", "DEFAULT");
        assertEquals(1, saved.size());
        assertEquals(id, saved.get(0).get("id"));
        assertEquals("李四", ((Map<?, ?>) saved.get(0).get("query")).get("keyword"));

        service.save("FILTERTEST", "compact", "紧凑列表筛选", update);
        service.save("FILTEROTHER", "DEFAULT", "我的筛选", update);
        assertEquals(1, service.list("FILTERTEST", "compact").size());
        assertEquals(1, service.list("FILTEROTHER", "DEFAULT").size());
        assertThrows(BizException.class, () -> service.delete("FILTEROTHER", id));
        assertEquals(1, service.list("FILTERTEST", "DEFAULT").size());
        service.delete("FILTERTEST", id);
        assertTrue(service.list("FILTERTEST", "DEFAULT").isEmpty());
    }

    @Test
    void validatesNameAndQueryLimits() {
        assertThrows(BizException.class, () -> service.save("FILTERTEST", "DEFAULT", " ", Map.of()));
        assertThrows(BizException.class, () -> service.save("FILTERTEST", "DEFAULT", null, Map.of()));
        assertThrows(BizException.class, () -> service.save("FILTERTEST", "DEFAULT", "x".repeat(51), Map.of()));
        assertThrows(BizException.class, () -> service.save("FILTERTEST", "DEFAULT", "空条件", null));
        assertThrows(BizException.class, () -> service.save("FILTERTEST", "DEFAULT", "条件过多",
                Map.of("conditions", Collections.nCopies(51, Map.of()))));
        assertThrows(BizException.class, () -> service.save("FILTERTEST", "DEFAULT", "关键词过长",
                Map.of("keyword", "x".repeat(201))));
        assertThrows(BizException.class, () -> service.save("FILTERTEST", "DEFAULT", "排序过多",
                Map.of("sorts", Collections.nCopies(6, Map.of()))));
        assertTrue(service.list("FILTERTEST", "DEFAULT").isEmpty());
    }

    private void createTable(String code) {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM sys_data_table WHERE table_code=?", Integer.class, code) > 0) return;
        CreateTableRequest request = new CreateTableRequest();
        request.tableName = code;
        request.tableCode = code;
        FieldRequest name = new FieldRequest();
        name.fieldName = "名称";
        name.fieldCode = "name";
        name.fieldType = "TEXT";
        request.fields = List.of(name);
        tableService.create(request);
    }
}
