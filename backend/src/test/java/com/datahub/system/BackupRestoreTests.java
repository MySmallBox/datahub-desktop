package com.datahub.system;

import com.datahub.engine.DynamicDataService;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.dto.TableDtos.CreateTableRequest;
import com.datahub.metadata.dto.TableDtos.FieldRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class BackupRestoreTests {

    @TempDir(cleanup = org.junit.jupiter.api.io.CleanupMode.NEVER)
    static Path tempDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) throws Exception {
        Files.createDirectories(tempDir.resolve("database"));
        Files.createDirectories(tempDir.resolve("logs"));
        Files.createDirectories(tempDir.resolve("temp"));
        registry.add("datahub.data-dir", tempDir::toString);
    }

    @Autowired
    BackupService backupService;
    @Autowired
    DataTableService tableService;
    @Autowired
    DynamicDataService dataService;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setup() {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM sys_data_table WHERE table_code='BKTEST'", Integer.class) > 0) {
            return;
        }
        CreateTableRequest req = new CreateTableRequest();
        req.tableName = "备份测试";
        req.tableCode = "BKTEST";
        FieldRequest name = new FieldRequest();
        name.fieldName = "名称";
        name.fieldCode = "name";
        name.fieldType = "TEXT";
        req.fields = List.of(name);
        tableService.create(req);
        dataService.create("BKTEST", Map.of("name", "备份前数据"));
    }

    @Test
    void backupAndRestoreRoundTrip() throws Exception {
        Map<String, Object> backup = backupService.createBackup();
        String name = (String) backup.get("name");
        Path zip = tempDir.resolve("backup").resolve(name);
        assertTrue(Files.exists(zip));
        assertTrue(Files.size(zip) > 0);

        dataService.create("BKTEST", Map.of("name", "备份后新增"));
        Long before = jdbc.queryForObject("SELECT COUNT(*) FROM data_bktest WHERE is_deleted=0", Long.class);
        assertEquals(2, before);

        byte[] zipBytes = Files.readAllBytes(zip);
        Map<String, Object> result = backupService.restore(
                new MockMultipartFile("file", name, "application/zip", zipBytes));
        assertEquals(true, result.get("restored"));
        assertEquals("ok", result.get("integrity"));

        Long after = jdbc.queryForObject("SELECT COUNT(*) FROM data_bktest WHERE is_deleted=0", Long.class);
        assertEquals(1, after);
        String remaining = jdbc.queryForObject("SELECT name FROM data_bktest WHERE is_deleted=0", String.class);
        assertEquals("备份前数据", remaining);

        List<Map<String, Object>> list = backupService.list();
        assertTrue(list.size() >= 2, "恢复前应自动生成备份");
    }
}