package com.datahub.layout;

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
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class LayoutServiceTests {

    @TempDir(cleanup = org.junit.jupiter.api.io.CleanupMode.NEVER)
    static Path tempDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) throws Exception {
        Files.createDirectories(tempDir.resolve("database"));
        Files.createDirectories(tempDir.resolve("logs"));
        registry.add("datahub.data-dir", tempDir::toString);
    }

    @Autowired
    LayoutService layoutService;
    @Autowired
    DataTableService tableService;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setup() {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM sys_data_table WHERE table_code='LAYTEST'", Integer.class) > 0) {
            return;
        }
        CreateTableRequest req = new CreateTableRequest();
        req.tableName = "布局测试";
        req.tableCode = "LAYTEST";
        FieldRequest name = new FieldRequest();
        name.fieldName = "名称";
        name.fieldCode = "name";
        name.fieldType = "TEXT";
        FieldRequest memo = new FieldRequest();
        memo.fieldName = "备注";
        memo.fieldCode = "memo";
        memo.fieldType = "TEXTAREA";
        req.fields = List.of(name, memo);
        tableService.create(req);
    }

    @Test
    void defaultLayoutsGenerated() {
        Map<String, Object> form = layoutService.getForm("LAYTEST");
        assertEquals(2, form.get("columns"));
        List<?> items = (List<?>) form.get("items");
        assertEquals(2, items.size());
        Map<String, Object> list = layoutService.getList("LAYTEST");
        assertEquals(20, list.get("pageSize"));
        Map<?, ?> btn = (Map<?, ?>) list.get("buttonConfig");
        assertTrue(((List<?>) btn.get("top")).isEmpty(), "默认顶部按钮应为空");
        assertTrue(((List<?>) btn.get("row")).isEmpty(), "默认行按钮应为空");
        assertNotNull(layoutService.getDetail("LAYTEST").get("groups"));
    }

    @Test
    void createModeRoundTrip() {
        layoutService.saveForm("LAYTEST", Map.of("columns", 2, "createMode", "BATCH", "items", List.of()));
        assertEquals("BATCH", layoutService.getForm("LAYTEST").get("createMode"));
        layoutService.saveForm("LAYTEST", Map.of("columns", 2, "createMode", "SINGLE", "items", List.of()));
        assertEquals("SINGLE", layoutService.getForm("LAYTEST").get("createMode"));
    }

    @Test
    void saveFormListDetailRoundTrip() {
        layoutService.saveForm("LAYTEST", Map.of(
                "columns", 3,
                "items", List.of(
                        Map.of("fieldCode", "name", "label", "名称", "span", 2, "visible", true, "required", true),
                        Map.of("fieldCode", "memo", "span", 3, "visible", false))));
        Map<String, Object> form = layoutService.getForm("LAYTEST");
        assertEquals(3, form.get("columns"));
        List<?> items = (List<?>) form.get("items");
        Map<?, ?> first = (Map<?, ?>) items.get(0);
        assertEquals("名称", first.get("label"));
        assertEquals(2, first.get("span"));

        layoutService.saveList("LAYTEST", Map.of(
                "pageSize", 50,
                "keywordFields", List.of("name"),
                "defaultSort", List.of(Map.of("fieldCode", "name", "dir", "ASC")),
                "items", List.of(Map.of("fieldCode", "name", "visible", true, "isQuery", true, "queryOperator", "LIKE"))));
        Map<String, Object> list = layoutService.getList("LAYTEST");
        assertEquals(50, list.get("pageSize"));
        assertEquals(List.of("name"), list.get("keywordFields"));

        layoutService.saveDetail("LAYTEST", Map.of("columns", 1,
                "groups", List.of(Map.of("title", "全部", "fields", List.of("name", "memo")))));
        assertEquals(1, layoutService.getDetail("LAYTEST").get("columns"));
    }
}