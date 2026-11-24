package com.datahub.excel;

import com.alibaba.excel.EasyExcel;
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

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class ExcelServiceTests {

    @TempDir(cleanup = org.junit.jupiter.api.io.CleanupMode.NEVER)
    static Path tempDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) throws Exception {
        Files.createDirectories(tempDir.resolve("database"));
        Files.createDirectories(tempDir.resolve("logs"));
        registry.add("datahub.data-dir", tempDir::toString);
    }

    @Autowired
    ExcelService excelService;
    @Autowired
    DataTableService tableService;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setup() {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM sys_data_table WHERE table_code='EXCELTEST'", Integer.class) > 0) {
            return;
        }
        CreateTableRequest req = new CreateTableRequest();
        req.tableName = "导入测试";
        req.tableCode = "EXCELTEST";
        FieldRequest code = new FieldRequest();
        code.fieldName = "编码";
        code.fieldCode = "code";
        code.fieldType = "TEXT";
        code.required = true;
        code.unique = true;
        FieldRequest name = new FieldRequest();
        name.fieldName = "名称";
        name.fieldCode = "name";
        name.fieldType = "TEXT";
        name.required = true;
        FieldRequest amount = new FieldRequest();
        amount.fieldName = "金额";
        amount.fieldCode = "amount";
        amount.fieldType = "NUMBER";
        amount.config = Map.of("scale", 2);
        req.fields = List.of(code, name, amount);
        tableService.create(req);
    }

    private byte[] xlsx(List<List<String>> head, List<List<Object>> rows) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        EasyExcel.write(out).head(head).sheet("数据").doWrite(rows);
        return out.toByteArray();
    }

    @Test
    void partialImportSucceedsAndReportsErrors() {
        byte[] file = xlsx(
                List.of(List.of("编码"), List.of("名称"), List.of("金额")),
                List.of(
                        List.of("E001", "有效行", 10.5),
                        java.util.Arrays.asList("E002", null, 5),
                        List.of("E003", "非法金额", "abc")
                ));
        Map<String, Object> result = excelService.importData("EXCELTEST",
                new MockMultipartFile("file", "test.xlsx", null, file), "PARTIAL");
        assertEquals(3, result.get("total"));
        assertEquals(1, result.get("success"));
        assertEquals(2, result.get("failed"));
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM data_exceltest WHERE is_deleted=0 AND code LIKE 'E%'", Long.class);
        assertEquals(1, n);
    }

    @Test
    void allOrNothingRollsBack() {
        byte[] file = xlsx(
                List.of(List.of("编码"), List.of("名称"), List.of("金额")),
                List.of(
                        List.of("A001", "好行", 1),
                        List.of("A002", "坏行", "xyz")
                ));
        Map<String, Object> result = excelService.importData("EXCELTEST",
                new MockMultipartFile("file", "test.xlsx", null, file), "ALL");
        assertEquals(0, result.get("success"));
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM data_exceltest WHERE code LIKE 'A%'", Long.class);
        assertEquals(0, n);
    }

    @Test
    void duplicateUniqueRejected() {
        byte[] file1 = xlsx(List.of(List.of("编码"), List.of("名称")), List.of(List.of("D001", "第一条")));
        excelService.importData("EXCELTEST", new MockMultipartFile("file", "a.xlsx", null, file1), "PARTIAL");
        byte[] file2 = xlsx(List.of(List.of("编码"), List.of("名称")), List.of(List.of("D001", "重复编码")));
        Map<String, Object> result = excelService.importData("EXCELTEST",
                new MockMultipartFile("file", "b.xlsx", null, file2), "PARTIAL");
        assertEquals(0, result.get("success"));
        assertEquals(1, result.get("failed"));
    }
}