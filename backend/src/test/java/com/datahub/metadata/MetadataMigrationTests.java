package com.datahub.metadata;

import com.datahub.common.BizException;
import com.datahub.engine.DynamicDataService;
import com.datahub.engine.dto.QueryRequest;
import com.datahub.metadata.dto.TableDtos.*;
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
class MetadataMigrationTests {

    @TempDir(cleanup = org.junit.jupiter.api.io.CleanupMode.NEVER)
    static Path tempDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) throws Exception {
        Files.createDirectories(tempDir.resolve("database"));
        Files.createDirectories(tempDir.resolve("logs"));
        registry.add("datahub.data-dir", tempDir::toString);
    }

    @Autowired
    DataTableService tableService;
    @Autowired
    DataFieldService fieldService;
    @Autowired
    DynamicDataService dataService;
    @Autowired
    JdbcTemplate jdbc;

    private void createTable(String code) {
        CreateTableRequest req = new CreateTableRequest();
        req.tableName = "迁移测试" + code;
        req.tableCode = code;
        FieldRequest name = new FieldRequest();
        name.fieldName = "名称";
        name.fieldCode = "name";
        name.fieldType = "TEXT";
        FieldRequest qty = new FieldRequest();
        qty.fieldName = "数量";
        qty.fieldCode = "qty";
        qty.fieldType = "NUMBER";
        qty.config = Map.of("scale", 0);
        req.fields = List.of(name, qty);
        tableService.create(req);
        dataService.create(code, Map.of("name", "甲", "qty", 10));
        dataService.create(code, Map.of("name", "乙", "qty", 20));
    }

    private String firstId(String code) {
        return (String) dataService.query(code, new QueryRequest()).getRecords().get(0).get("id");
    }

    @Test
    void addFieldThenRenameThenChangeType() {
        createTable("MTADD");
        FieldRequest add = new FieldRequest();
        add.fieldName = "备注";
        add.fieldCode = "remark";
        add.fieldType = "TEXT";
        fieldService.addField("MTADD", add);
        Integer cols = jdbc.queryForObject("SELECT COUNT(*) FROM pragma_table_info('data_mtadd') WHERE name='remark'", Integer.class);
        assertEquals(1, cols);

        FieldUpdateRequest rename = new FieldUpdateRequest();
        rename.newFieldCode = "memo";
        rename.confirm = true;
        fieldService.update("MTADD", "remark", rename);
        Integer renamed = jdbc.queryForObject("SELECT COUNT(*) FROM pragma_table_info('data_mtadd') WHERE name='memo'", Integer.class);
        assertEquals(1, renamed);

        dataService.update("MTADD", firstId("MTADD"), Map.of("memo", "你好"));

        FieldUpdateRequest toReal = new FieldUpdateRequest();
        toReal.fieldType = "NUMBER";
        toReal.config = Map.of("scale", 2);
        Object report = fieldService.update("MTADD", "qty", toReal);
        assertTrue(report instanceof Map && Boolean.TRUE.equals(((Map<?, ?>) report).get("needConfirm")));
        toReal.confirm = true;
        fieldService.update("MTADD", "qty", toReal);
        String type = jdbc.queryForObject("SELECT type FROM pragma_table_info('data_mtadd') WHERE name='qty'", String.class);
        assertEquals("REAL", type);
        assertEquals(2, dataService.query("MTADD", new QueryRequest()).getTotal());
        assertEquals("你好", dataService.get("MTADD", firstId("MTADD")).get("memo"));
    }

    @Test
    void changeTypeBlockedByBadData() {
        createTable("MTBAD");
        jdbc.update("UPDATE data_mtbad SET name='不是数值' WHERE name='甲'");
        FieldUpdateRequest req = new FieldUpdateRequest();
        req.fieldType = "NUMBER";
        req.config = Map.of("scale", 0);
        req.confirm = true;
        assertThrows(BizException.class, () -> fieldService.update("MTBAD", "name", req));
    }

    @Test
    void deleteFieldKeepsBackup() {
        createTable("MTDEL");
        Object report = fieldService.delete("MTDEL", "qty", false);
        assertTrue(report instanceof Map && Boolean.TRUE.equals(((Map<?, ?>) report).get("needConfirm")));
        fieldService.delete("MTDEL", "qty", true);
        Integer cols = jdbc.queryForObject("SELECT COUNT(*) FROM pragma_table_info('data_mtdel') WHERE name='qty'", Integer.class);
        assertEquals(0, cols);
        Integer backups = jdbc.queryForObject("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name LIKE 'data_mtdel__bak_%'", Integer.class);
        assertTrue(backups >= 1);
        assertEquals(2, dataService.query("MTDEL", new QueryRequest()).getTotal());
    }

    @Test
    void uniqueAndRequiredPrechecks() {
        createTable("MTUNQ");
        dataService.create("MTUNQ", Map.of("name", "甲", "qty", 99));
        FieldUpdateRequest unique = new FieldUpdateRequest();
        unique.unique = true;
        unique.confirm = true;
        assertThrows(BizException.class, () -> fieldService.update("MTUNQ", "name", unique));

        jdbc.update("UPDATE data_mtunq SET qty=NULL WHERE name='乙'");
        FieldUpdateRequest required = new FieldUpdateRequest();
        required.required = true;
        required.confirm = true;
        assertThrows(BizException.class, () -> fieldService.update("MTUNQ", "qty", required));
    }

    @Test
    void systemFieldsProtected() {
        createTable("MTSYS");
        assertThrows(BizException.class, () -> fieldService.delete("MTSYS", "id", true));
        FieldUpdateRequest req = new FieldUpdateRequest();
        req.fieldName = "改主键";
        assertThrows(BizException.class, () -> fieldService.update("MTSYS", "create_time", req));
    }

    @Test
    void fieldCodeAutoTrimAndLowercase() {
        createTable("MTNORM");
        FieldRequest fr = new FieldRequest();
        fr.fieldName = "混写编码";
        fr.fieldCode = " MyCode ";
        fr.fieldType = "TEXT";
        fieldService.addField("MTNORM", fr);
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM pragma_table_info('data_mtnorm') WHERE name='mycode'", Integer.class);
        assertEquals(1, n);
    }

    @Test
    void lowercaseTableCodeAutoUppercased() {
        CreateTableRequest req = new CreateTableRequest();
        req.tableName = "小写编码";
        req.tableCode = " lower_case ";
        tableService.create(req);
        com.datahub.metadata.entity.SysDataTable t = tableService.requireTable("LOWER_CASE");
        assertEquals("data_lower_case", t.physicalName);
    }
}