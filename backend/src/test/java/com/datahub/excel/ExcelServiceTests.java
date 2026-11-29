package com.datahub.excel;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
    ExcelTemplateService templateService;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setup() {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM sys_data_table WHERE table_code='EXCELTEST'", Integer.class) == 0) {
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
        jdbc.update("DELETE FROM sys_import_export_template WHERE table_id="
                + "(SELECT id FROM sys_data_table WHERE table_code='EXCELTEST')");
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

    @Test
    void defaultsAreGeneratedAndCanCloneAndSwitch() throws Exception {
        List<Map<String, Object>> templates = templateService.listTemplates("EXCELTEST");
        assertEquals(2, templates.size());
        assertEquals(1, templates.stream().filter(item -> "IMPORT".equals(item.get("templateType"))
                && Boolean.TRUE.equals(item.get("isDefault"))).count());
        assertEquals(1, templates.stream().filter(item -> "EXPORT".equals(item.get("templateType"))
                && Boolean.TRUE.equals(item.get("isDefault"))).count());

        Map<String, Object> importDefault = templateService.getTemplate("EXCELTEST", "IMPORT", "DEFAULT");
        assertEquals(3, ((List<?>) importDefault.get("fields")).size());
        Map<String, Object> exportDefault = templateService.getTemplate("EXCELTEST", "EXPORT", "DEFAULT");
        assertEquals(3, ((List<?>) exportDefault.get("fields")).size());

        templateService.createTemplate("EXCELTEST", "IMPORT", "short", "简称导入", "DEFAULT");
        Map<String, Object> cloned = templateService.getTemplate("EXCELTEST", "IMPORT", "short");
        assertEquals(3, ((List<?>) cloned.get("fields")).size());
        templateService.saveTemplate("EXCELTEST", "IMPORT", "short", Map.of(
                "templateName", "简称导入",
                "fields", List.of(
                        Map.of("fieldCode", "code", "header", "默认编码"),
                        Map.of("fieldCode", "name", "header", "默认名称")
                )));
        templateService.setDefault("EXCELTEST", "IMPORT", "short");
        assertEquals(2, templateService.resolveFields("EXCELTEST", "IMPORT", null).size());
        assertEquals(1, templateService.listTemplates("EXCELTEST").stream()
                .filter(item -> "IMPORT".equals(item.get("templateType"))
                        && Boolean.TRUE.equals(item.get("isDefault"))).count());

        templateService.createTemplate("EXCELTEST", "EXPORT", "short_export", "默认导出", "DEFAULT");
        templateService.saveTemplate("EXCELTEST", "EXPORT", "short_export", Map.of(
                "templateName", "默认导出",
                "fields", List.of(Map.of("fieldCode", "code", "header", "默认导出编码"))
        ));
        templateService.setDefault("EXCELTEST", "EXPORT", "short_export");
        MockHttpServletResponse response = new MockHttpServletResponse();
        excelService.export("EXCELTEST", Map.of("scope", "all"), response);
        assertEquals(Map.of(0, "默认导出编码"), readXlsx(response.getContentAsByteArray()).head());

        assertThrows(BizException.class,
                () -> templateService.deleteTemplate("EXCELTEST", "IMPORT", "short"));
        assertThrows(BizException.class,
                () -> templateService.deleteTemplate("EXCELTEST", "IMPORT", "DEFAULT"));
    }

    @Test
    void templateCodesAreUniquePerTypeAndSameCodeResolvesIndependently() {
        templateService.createTemplate("EXCELTEST", "IMPORT", "code02", "简要导入", "DEFAULT");
        assertThrows(BizException.class, () -> templateService.createTemplate(
                "EXCELTEST", "IMPORT", "code02", "重复导入", "DEFAULT"));
        templateService.createTemplate("EXCELTEST", "EXPORT", "code02", "简要导出", "DEFAULT");
        templateService.saveTemplate("EXCELTEST", "IMPORT", "code02", Map.of(
                "templateName", "简要导入",
                "fields", List.of(Map.of("fieldCode", "code", "header", "导入编码"))));
        templateService.saveTemplate("EXCELTEST", "EXPORT", "code02", Map.of(
                "templateName", "简要导出",
                "fields", List.of(
                        Map.of("fieldCode", "name", "header", "导出名称"),
                        Map.of("fieldCode", "code", "header", "导出编码"))));

        List<ExcelTemplateService.ResolvedField> imported = templateService.resolveFields("EXCELTEST", "IMPORT", "code02");
        List<ExcelTemplateService.ResolvedField> exported = templateService.resolveFields("EXCELTEST", "EXPORT", "code02");
        assertEquals(List.of("导入编码"), imported.stream().map(ExcelTemplateService.ResolvedField::header).toList());
        assertEquals(List.of("导出名称", "导出编码"), exported.stream().map(ExcelTemplateService.ResolvedField::header).toList());
        assertEquals(2, jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_import_export_template WHERE template_code='code02'", Integer.class));
    }

    @Test
    void customHeadersAndOrderDriveTemplateDownloadImportAndExport() throws Exception {
        templateService.createTemplate("EXCELTEST", "IMPORT", "custom_import", "自定义导入", "DEFAULT");
        templateService.createTemplate("EXCELTEST", "EXPORT", "custom_export", "自定义导出", "DEFAULT");
        templateService.saveTemplate("EXCELTEST", "IMPORT", "custom_import", Map.of(
                "templateName", "自定义导入",
                "fields", List.of(
                        Map.of("fieldCode", "amount", "header", "金额（元）"),
                        Map.of("fieldCode", "code", "header", "员工编码"),
                        Map.of("fieldCode", "name", "header", "员工姓名")
                )));
        templateService.saveTemplate("EXCELTEST", "EXPORT", "custom_export", Map.of(
                "templateName", "自定义导出",
                "fields", List.of(
                        Map.of("fieldCode", "name", "header", "姓名"),
                        Map.of("fieldCode", "amount", "header", "金额（元）"),
                        Map.of("fieldCode", "code", "header", "编码")
                )));

        MockHttpServletResponse templateResponse = new MockHttpServletResponse();
        excelService.exportTemplate("EXCELTEST", "custom_import", templateResponse);
        ReadXlsx templateFile = readXlsx(templateResponse.getContentAsByteArray());
        assertEquals(Map.of(0, "金额（元）", 1, "员工编码", 2, "员工姓名"), templateFile.head());
        assertTrue(templateFile.rows().isEmpty());

        byte[] importFile = xlsx(
                List.of(List.of("金额（元）"), List.of("员工编码"), List.of("员工姓名")),
                List.of(List.of(12.5, "CUSTOM01", "自定义行")));
        Map<String, Object> imported = excelService.importData("EXCELTEST",
                new MockMultipartFile("file", "custom.xlsx", null, importFile), "ALL",
                "custom_import", Map.of());
        assertEquals(1, imported.get("success"));
        assertEquals("自定义行", jdbc.queryForObject(
                "SELECT name FROM data_exceltest WHERE is_deleted=0 AND code='CUSTOM01'", String.class));

        MockHttpServletResponse exportResponse = new MockHttpServletResponse();
        excelService.export("EXCELTEST", Map.of(
                "scope", "all",
                "templateCode", "custom_export",
                "fieldCodes", List.of("amount")
        ), exportResponse);
        ReadXlsx exported = readXlsx(exportResponse.getContentAsByteArray());
        assertEquals(Map.of(0, "姓名", 1, "金额（元）", 2, "编码"), exported.head());
        assertTrue(exported.rows().stream().anyMatch(row -> "CUSTOM01".equals(row.get(2))
                && "自定义行".equals(row.get(0))));
    }

    @Test
    void templateStillValidatesRequiredFieldsItDoesNotContain() {
        templateService.createTemplate("EXCELTEST", "IMPORT", "amount_only", "仅金额", "DEFAULT");
        templateService.saveTemplate("EXCELTEST", "IMPORT", "amount_only", Map.of(
                "templateName", "仅金额",
                "fields", List.of(Map.of("fieldCode", "amount", "header", "金额"))
        ));
        byte[] file = xlsx(List.of(List.of("金额")), List.of(List.of(99)));
        Map<String, Object> result = excelService.importData("EXCELTEST",
                new MockMultipartFile("file", "amount.xlsx", null, file), "ALL",
                "amount_only", Map.of());
        assertEquals(0, result.get("success"));
        assertEquals(1, result.get("failed"));
        assertTrue(result.get("errors").toString().contains("名称"));
    }

    @Test
    void templateFieldValidationRejectsEmptyDuplicateAndInvalidFields() {
        templateService.createTemplate("EXCELTEST", "IMPORT", "invalid", "校验模板", "DEFAULT");
        assertThrows(BizException.class, () -> templateService.saveTemplate(
                "EXCELTEST", "IMPORT", "invalid", Map.of("templateName", "空模板", "fields", List.of())));
        assertThrows(BizException.class, () -> templateService.saveTemplate(
                "EXCELTEST", "IMPORT", "invalid", Map.of("templateName", "重复字段", "fields", List.of(
                        Map.of("fieldCode", "code", "header", "编码"),
                        Map.of("fieldCode", "code", "header", "另一个编码")
                ))));
        assertThrows(BizException.class, () -> templateService.saveTemplate(
                "EXCELTEST", "IMPORT", "invalid", Map.of("templateName", "重复表头", "fields", List.of(
                        Map.of("fieldCode", "code", "header", "重复"),
                        Map.of("fieldCode", "name", "header", "重复")
                ))));
        assertThrows(BizException.class, () -> templateService.saveTemplate(
                "EXCELTEST", "IMPORT", "invalid", Map.of("templateName", "无效字段", "fields", List.of(
                        Map.of("fieldCode", "not_exists", "header", "不存在")
                ))));
    }

    private ReadXlsx readXlsx(byte[] bytes) {
        Map<Integer, Object> head = new LinkedHashMap<>();
        List<Map<Integer, Object>> rows = new ArrayList<>();
        EasyExcel.read(new ByteArrayInputStream(bytes), new AnalysisEventListener<Map<Integer, Object>>() {
            @Override
            public void invokeHeadMap(Map<Integer, String> headMap, AnalysisContext context) {
                headMap.forEach((index, value) -> head.put(index, value));
            }

            @Override
            public void invoke(Map<Integer, Object> data, AnalysisContext context) {
                rows.add(new LinkedHashMap<>(data));
            }

            @Override
            public void doAfterAllAnalysed(AnalysisContext context) {
            }
        }).sheet().doRead();
        return new ReadXlsx(head, rows);
    }

    private record ReadXlsx(Map<Integer, Object> head, List<Map<Integer, Object>> rows) {
    }
}