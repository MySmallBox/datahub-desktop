package com.datahub.apppackage;

import com.datahub.common.BizException;
import com.datahub.common.JsonUtil;
import com.datahub.dictionary.DictionaryService;
import com.datahub.excel.ExcelTemplateService;
import com.datahub.filter.SavedFilterService;
import com.datahub.layout.ButtonService;
import com.datahub.layout.LayoutService;
import com.datahub.menu.MenuService;
import com.datahub.metadata.DataIndexService;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.TableRelationService;
import com.datahub.metadata.dto.TableDtos.CreateTableRequest;
import com.datahub.metadata.dto.TableDtos.FieldRequest;
import com.datahub.report.ReportService;
import com.datahub.view.ViewService;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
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
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AppPackageTests {

    @TempDir(cleanup = org.junit.jupiter.api.io.CleanupMode.NEVER)
    static Path tempDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) throws Exception {
        Files.createDirectories(tempDir.resolve("database"));
        Files.createDirectories(tempDir.resolve("logs"));
        registry.add("datahub.data-dir", tempDir::toString);
    }

    @Autowired
    AppPackageService appPackages;
    @Autowired
    BuiltinTemplateService templates;
    @Autowired
    DataTableService tableService;
    @Autowired
    TableRelationService relationService;
    @Autowired
    DataIndexService dataIndexService;
    @Autowired
    LayoutService layoutService;
    @Autowired
    ButtonService buttonService;
    @Autowired
    DictionaryService dictionaryService;
    @Autowired
    ViewService viewService;
    @Autowired
    ReportService reportService;
    @Autowired
    MenuService menuService;
    @Autowired
    SavedFilterService savedFilterService;
    @Autowired
    ExcelTemplateService templateService;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    @Order(1)
    void templatesInstallExportAndRenameImportWithoutBusinessRows() {
        assertEquals(3, templates.list().size());
        assertTrue(templates.list().stream().noneMatch(item -> Boolean.TRUE.equals(item.get("installed"))));

        Map<String, Object> installed = templates.install("CUSTOMER_CONTRACT", "FAIL");
        assertEquals(2, installed.get("tableCount"));
        assertEquals(1, count("sys_data_table", "table_code='CUSTOMER'"));
        assertEquals(1, count("sys_data_table", "table_code='CONTRACT'"));
        assertEquals(2, count("sys_table_button", "action='DETAIL' AND detail_code='DEFAULT' AND button_key LIKE 'c:%'"));
        assertEquals(4, count("sys_import_export_template", "template_type IN ('IMPORT','EXPORT') AND is_default=1"));
        assertEquals(4, count("sys_menu", "menu_code LIKE 'TPL_CUSTOMER_CONTRACT%'"));
        assertEquals("[\"customer_name\",\"phone\"]", jdbc.queryForObject(
                "SELECT display_field_ids FROM sys_data_relation r JOIN sys_data_field f ON f.id=r.field_id "
                        + "WHERE f.table_id=(SELECT id FROM sys_data_table WHERE table_code='CONTRACT')", String.class));
        assertEquals("[]", jdbc.queryForObject(
                "SELECT search_field_ids FROM sys_data_relation r JOIN sys_data_field f ON f.id=r.field_id "
                        + "WHERE f.table_id=(SELECT id FROM sys_data_table WHERE table_code='CONTRACT')", String.class));
        Map<String, Object> installedDetail = layoutService.getDetail("CUSTOMER", "DEFAULT");
        assertEquals(1, ((Map<?, ?>) installedDetail.get("relations")).size());
        assertEquals("TABS", ((Map<?, ?>) ((List<?>) ((Map<?, ?>) ((List<?>) installedDetail.get("structure")).get(0)).get("children")).get(1)).get("type"));
        assertEquals(0, count("data_customer", "1=1"));
        assertTrue(jdbc.queryForList("PRAGMA foreign_key_check").isEmpty());
        assertTrue(Boolean.TRUE.equals(templates.list().stream()
                .filter(item -> "CUSTOMER_CONTRACT".equals(item.get("code"))).findFirst().orElseThrow().get("installed")));

        jdbc.update("INSERT INTO data_customer (id, customer_name, create_time, update_time, is_deleted) VALUES (?,?,?,?,0)",
                "business-customer", "不进入应用包的客户", "2026-01-01", "2026-01-01");
        String oldRelationId = jdbc.queryForObject("SELECT id FROM sys_table_relation WHERE source_table_id="
                + "(SELECT id FROM sys_data_table WHERE table_code='CUSTOMER')", String.class);
        byte[] exported = appPackages.export();
        AppPackageCodec.PackageData data = AppPackageCodec.read(new MockMultipartFile("file", "test.dhapp", null, exported));
        assertEquals(1, data.tables().get("sys_data_table").stream()
                .filter(row -> "CUSTOMER".equals(row.get("table_code"))).count());
        assertFalse(data.tables().containsKey("data_customer"));

        MockMultipartFile file = new MockMultipartFile("file", "test.dhapp", null, exported);
        Map<String, Object> preview = appPackages.preview(file);
        assertEquals(2, ((List<?>) preview.get("tables")).size());
        assertFalse(((List<?>) preview.get("conflicts")).isEmpty());
        assertTrue(((List<?>) preview.get("conflicts")).stream()
                .map(item -> (Map<?, ?>) item)
                .anyMatch(item -> "数据表".equals(item.get("type")) && "CUSTOMER".equals(item.get("code"))));

        assertThrows(BizException.class, () -> appPackages.importPackage(file, "FAIL"));
        assertEquals(0, count("sys_data_table", "table_code='CUSTOMER_2'"));
        Map<String, Object> renamed = appPackages.importPackage(file, "RENAME");
        assertFalse(((Map<?, ?>) renamed.get("renames")).isEmpty());
        assertEquals(1, count("sys_data_table", "table_code='CUSTOMER_2'"));
        assertEquals(1, count("sys_data_table", "table_code='CONTRACT_2'"));
        assertEquals(0, count("data_customer_2", "1=1"));
        assertEquals(0, count("data_contract_2", "1=1"));
        assertTrue(jdbc.queryForList("PRAGMA foreign_key_check").isEmpty());

        String customerId = jdbc.queryForObject("SELECT id FROM sys_data_table WHERE table_code='CUSTOMER_2'", String.class);
        String contractId = jdbc.queryForObject("SELECT id FROM sys_data_table WHERE table_code='CONTRACT_2'", String.class);
        String relationId = jdbc.queryForObject("SELECT id FROM sys_table_relation WHERE source_table_id=? AND target_table_id=?",
                String.class, customerId, contractId);
        String detailConfig = jdbc.queryForObject("SELECT config FROM sys_detail_layout WHERE table_id=? AND detail_code='DEFAULT'",
                String.class, customerId);
        Map<String, Object> detail = JsonUtil.toMap(detailConfig);
        assertTrue(((Map<?, ?>) detail.get("relations")).containsKey(relationId), detail.toString());
        assertTrue(JsonUtil.toJson(detail).contains("\"relationId\":\"" + relationId + "\""));
        assertTrue(JsonUtil.toJson(detail).contains("CONTRACT_2"));
        assertFalse(((Map<?, ?>) detail.get("relations")).containsKey(oldRelationId));
        assertFalse(JsonUtil.toJson(detail).contains("\"relationId\":\"" + oldRelationId + "\""));

        String reportId = jdbc.queryForObject("SELECT id FROM sys_report WHERE report_code='REPORT_CONTRACT_2'", String.class);
        assertEquals(1, count("sys_menu", "menu_type='REPORT' AND target_id='" + reportId + "'"));
        assertEquals(1, count("sys_menu", "menu_type='DATA' AND target_id='" + contractId + "'"));
        assertEquals(1, count("sys_data_field f JOIN sys_data_relation r ON r.field_id=f.id",
                "f.table_id='" + contractId + "' AND f.field_code='customer_id' AND r.target_table_id='" + customerId + "'"));
        assertEquals(1, count("sys_data_field f JOIN sys_data_relation r ON r.field_id=f.id JOIN sys_data_field target ON r.target_field_id=target.id",
                "f.table_id='" + contractId + "' AND target.table_id='" + customerId + "'"));

        templates.install("ASSET_LEDGER", "FAIL");
        templates.install("PROJECT_TASK", "FAIL");
        assertEquals(8, count("sys_data_table", "table_code IN ('CUSTOMER','CONTRACT','CUSTOMER_2','CONTRACT_2','ASSET','ASSET_FLOW','PROJECT','TASK')"));
    }

    @Test
    @Order(2)
    void detailButtonsReferenceExistingLayoutsAndBlockDeletion() {
        createButtonTable();
        layoutService.createDetail("BTNTEST", "brief", "简要详情");
        templateService.listTemplates("BTNTEST");
        buttonService.saveAll("BTNTEST", List.of(
                Map.of("key", "c:brief", "label", "简要档案", "zone", "ROW", "style", "link", "color", "primary",
                        "action", "DETAIL", "detailCode", "brief"),
                Map.of("key", "c:default", "label", "完整档案", "zone", "ROW", "style", "link", "color", "info",
                        "action", "DETAIL", "detailCode", "DEFAULT"),
                Map.of("key", "c:import", "label", "模板导入", "zone", "TOP", "action", "IMPORT", "templateCode", "DEFAULT"),
                Map.of("key", "c:export", "label", "模板导出", "zone", "TOP", "action", "EXPORT", "templateCode", "DEFAULT")));
        Map<String, Object> config = buttonService.toConfig("BTNTEST");
        assertEquals("brief", ((Map<?, ?>) ((List<?>) config.get("row")).get(0)).get("detailCode"));
        assertEquals("DEFAULT", ((Map<?, ?>) ((List<?>) config.get("row")).get(1)).get("detailCode"));
        assertEquals("DEFAULT", ((Map<?, ?>) ((List<?>) config.get("top")).get(0)).get("templateCode"));
        assertEquals("DEFAULT", ((Map<?, ?>) ((List<?>) config.get("top")).get(1)).get("templateCode"));
        assertThrows(BizException.class, () -> layoutService.deleteDetail("BTNTEST", "brief"));
        buttonService.saveAll("BTNTEST", List.of());
        layoutService.deleteDetail("BTNTEST", "brief");
        assertThrows(BizException.class, () -> buttonService.saveAll("BTNTEST", List.of(
                Map.of("key", "c:missing", "label", "缺失详情", "zone", "ROW", "action", "DETAIL", "detailCode", "missing"))));
        assertThrows(BizException.class, () -> buttonService.saveAll("BTNTEST", List.of(
                Map.of("key", "c:empty", "label", "空详情", "zone", "ROW", "action", "DETAIL"))));
    }

    @Test
    @Order(3)
    void renameImportRemapsDictionariesViewsReportsMenusAndSavedFilters() {
        dictionaryService.create("应用包状态", "APPDICT", null);
        dictionaryService.addItem("APPDICT", "启用", "ACTIVE", null);

        CreateTableRequest request = new CreateTableRequest();
        request.tableName = "应用包元数据测试";
        request.tableCode = "APPMETA";
        FieldRequest name = new FieldRequest();
        name.fieldName = "名称";
        name.fieldCode = "name";
        name.fieldType = "TEXT";
        FieldRequest state = new FieldRequest();
        state.fieldName = "状态";
        state.fieldCode = "state";
        state.fieldType = "ENUM";
        state.config = Map.of("dictCode", "APPDICT");
        request.fields = List.of(name, state);
        tableService.create(request);

        CreateTableRequest relatedRequest = new CreateTableRequest();
        relatedRequest.tableName = "应用包关联测试";
        relatedRequest.tableCode = "APPMETA_2";
        FieldRequest relation = new FieldRequest();
        relation.fieldName = "关联元数据";
        relation.fieldCode = "meta_id";
        relation.fieldType = "RELATION";
        relation.relation = new com.datahub.metadata.dto.TableDtos.RelationRequest();
        relation.relation.targetTableCode = "APPMETA";
        relation.relation.displayFieldCodes = List.of("name");
        relation.relation.searchFieldCodes = List.of("state");
        relatedRequest.fields = List.of(relation);
        tableService.create(relatedRequest);

        var view = viewService.create(Map.of(
                "viewName", "应用包视图", "viewCode", "APPVIEW",
                "sqlText", "WITH data_appmeta AS ("
                        + "SELECT id, name, state FROM main.`data_appmeta` WHERE is_deleted=0"
                        + ") SELECT id AS row_id, name, state FROM data_appmeta WHERE name <> 'data_appmeta'"));
        viewService.detectFields("APPVIEW");
        viewService.saveMapping("APPVIEW", Map.of(
                "targetTableCode", "APPMETA", "pkFieldCode", "row_id",
                "fieldMapping", List.of(Map.of(
                        "viewFieldCode", "name", "targetFieldCode", "name", "writable", true))));
        var report = reportService.create(Map.of(
                "reportName", "应用包报表", "reportCode", "APPREPORT",
                "sourceType", "VIEW", "sourceId", view.id,
                "metricConfig", List.of(Map.of("agg", "COUNT"))));
        menuService.create(Map.of(
                "menuName", "应用包报表菜单", "menuCode", "APPMENU", "menuType", "REPORT",
                "targetType", "REPORT", "targetId", report.id));
        savedFilterService.save("APPMETA", "DEFAULT", "应用包筛选", Map.of("keyword", "测试"));

        byte[] exported = appPackages.export();
        appPackages.importPackage(new MockMultipartFile("file", "metadata.dhapp", null, exported), "RENAME");

        assertEquals(1, count("sys_data_table", "table_code='APPMETA_3'"));
        assertEquals(1, count("sys_data_dictionary", "dict_code='APPDICT_2'"));
        assertEquals(1, count("sys_view", "view_code='APPVIEW_2'"));
        assertEquals(1, count("sys_report", "report_code='APPREPORT_2'"));
        assertEquals(1, count("sys_menu", "menu_code='APPMENU_2'"));
        String importedTableId = jdbc.queryForObject(
                "SELECT id FROM sys_data_table WHERE table_code='APPMETA_3'", String.class);
        String importedViewId = jdbc.queryForObject(
                "SELECT id FROM sys_view WHERE view_code='APPVIEW_2'", String.class);
        String importedReportId = jdbc.queryForObject(
                "SELECT id FROM sys_report WHERE report_code='APPREPORT_2'", String.class);
        String fieldConfig = jdbc.queryForObject(
                "SELECT config FROM sys_data_field WHERE table_id=? AND field_code='state'", String.class, importedTableId);
        assertEquals("APPDICT_2", JsonUtil.toMap(fieldConfig).get("dictCode"));
        String viewSql = jdbc.queryForObject(
                "SELECT sql_text FROM sys_view WHERE id=?", String.class, importedViewId);
        assertTrue(viewSql.contains("WITH data_appmeta AS"), viewSql);
        assertFalse(viewSql.contains("WITH data_appmeta_3 AS"), viewSql);
        assertTrue(viewSql.contains("FROM main.data_appmeta_3"), viewSql);
        assertTrue(viewSql.contains("SELECT id AS row_id, name, state FROM data_appmeta WHERE"), viewSql);
        assertFalse(viewSql.contains("data_appmeta_3_3"), viewSql);
        assertTrue(viewSql.contains("'data_appmeta'"), viewSql);
        assertEquals(3, viewService.detectFields("APPVIEW_2").size());
        assertEquals(1, count("sys_data_table", "table_code='APPMETA_2_2'"));
        String importedRelationTableId = jdbc.queryForObject(
                "SELECT id FROM sys_data_table WHERE table_code='APPMETA_2_2'", String.class);
        Map<String, Object> relationConfig = jdbc.queryForMap(
                "SELECT r.display_field_ids, r.search_field_ids FROM sys_data_relation r "
                        + "JOIN sys_data_field f ON f.id=r.field_id WHERE f.table_id=? AND f.field_code='meta_id'",
                importedRelationTableId);
        assertEquals("[\"name\"]", relationConfig.get("display_field_ids"));
        assertEquals("[\"state\"]", relationConfig.get("search_field_ids"));
        assertEquals(importedViewId, jdbc.queryForObject(
                "SELECT source_id FROM sys_report WHERE id=?", String.class, importedReportId));
        assertEquals(importedTableId, jdbc.queryForObject(
                "SELECT target_table_id FROM sys_view_write_mapping WHERE view_id=?", String.class, importedViewId));
        assertEquals(importedReportId, jdbc.queryForObject(
                "SELECT target_id FROM sys_menu WHERE menu_code='APPMENU_2'", String.class));
        assertEquals(1, count("sys_saved_filter", "table_id='" + importedTableId + "'"));
        assertTrue(jdbc.queryForList("PRAGMA foreign_key_check").isEmpty());
    }

    @Test
    @Order(4)
    void indexNameConflictsAreCaseInsensitive() {
        var request = new com.datahub.metadata.dto.TableDtos.IndexRequest();
        request.fieldCodes = List.of("name");
        request.unique = false;
        request.confirm = true;
        dataIndexService.create("APPMETA_3", request);
        String tableId = jdbc.queryForObject(
                "SELECT id FROM sys_data_table WHERE table_code='APPMETA_3'", String.class);
        String indexName = jdbc.queryForObject(
                "SELECT index_name FROM sys_data_index WHERE table_id=? ORDER BY create_time DESC LIMIT 1",
                String.class, tableId);
        byte[] exported = appPackages.export();
        AppPackageCodec.PackageData data = AppPackageCodec.read(
                new MockMultipartFile("file", "index.dhapp", null, exported));
        String upperName = indexName.toUpperCase(Locale.ROOT);
        data.tables().get("sys_data_index").stream()
                .filter(row -> indexName.equals(row.get("index_name")))
                .findFirst().orElseThrow()
                .put("index_name", upperName);

        Map<String, Object> imported = appPackages.importData(data, "RENAME");

        assertTrue(((Map<?, ?>) imported.get("renames")).containsKey("索引:" + upperName));
        assertEquals(1, count("sys_data_index", "index_name='" + upperName + "_2'"));
    }

    @Test
    @Order(5)
    void detailButtonsMustReferenceLayoutsOnTheSameTable() {
        byte[] exported = appPackages.export();
        AppPackageCodec.PackageData data = AppPackageCodec.read(
                new MockMultipartFile("file", "button.dhapp", null, exported));
        String customerId = jdbc.queryForObject(
                "SELECT id FROM sys_data_table WHERE table_code='CUSTOMER'", String.class);
        data.tables().get("sys_table_button").stream()
                .filter(row -> "DETAIL".equals(row.get("action")) && customerId.equals(row.get("table_id")))
                .findFirst().orElseThrow()
                .put("detail_code", "brief");

        assertThrows(BizException.class, () -> appPackages.importData(data, "RENAME"));
    }

    @Test
    @Order(6)
    void templateButtonsMustReferenceSameTableTemplateOfMatchingType() {
        String customerId = jdbc.queryForObject(
                "SELECT id FROM sys_data_table WHERE table_code='CUSTOMER'", String.class);
        String contractId = jdbc.queryForObject(
                "SELECT id FROM sys_data_table WHERE table_code='CONTRACT'", String.class);

        AppPackageCodec.PackageData missing = packageWithTemplateButton("IMPORT", "missing", customerId);
        assertThrows(BizException.class, () -> appPackages.importData(missing, "RENAME"));

        AppPackageCodec.PackageData missingDefault = packageWithTemplateButton("IMPORT", "DEFAULT", customerId);
        missingDefault.tables().get("sys_import_export_template").removeIf(row ->
                customerId.equals(row.get("table_id")) && "IMPORT".equals(row.get("template_type"))
                        && "DEFAULT".equals(row.get("template_code")));
        assertThrows(BizException.class, () -> appPackages.importData(missingDefault, "RENAME"));

        AppPackageCodec.PackageData missingForm = packageWithTemplateButton("CREATE", "", customerId);
        missingForm.tables().get("sys_table_button").stream()
                .filter(row -> customerId.equals(row.get("table_id")))
                .findFirst().orElseThrow()
                .put("form_code", "missing");
        assertThrows(BizException.class, () -> appPackages.importData(missingForm, "RENAME"));

        AppPackageCodec.PackageData wrongType = packageWithTemplateButton("EXPORT", "DEFAULT", customerId);
        wrongType.tables().get("sys_table_button").stream()
                .filter(row -> customerId.equals(row.get("table_id")))
                .findFirst().orElseThrow()
                .put("action", "IMPORT");
        assertThrows(BizException.class, () -> appPackages.importData(wrongType, "RENAME"));

        templateService.createTemplate("CONTRACT", "IMPORT", "contract_only", "合同专用导入", "DEFAULT");
        AppPackageCodec.PackageData crossTable = packageWithTemplateButton("IMPORT", "contract_only", customerId);
        assertThrows(BizException.class, () -> appPackages.importData(crossTable, "RENAME"));
    }

    @Test
    @Order(7)
    void relationColumnsAreRemappedAndValidatedOnImport() {
        CreateTableRequest sourceRequest = new CreateTableRequest();
        sourceRequest.tableName = "应用包关联列源表";
        sourceRequest.tableCode = "APPRLC";
        FieldRequest sourceName = new FieldRequest();
        sourceName.fieldName = "源表名称";
        sourceName.fieldCode = "name";
        sourceName.fieldType = "TEXT";
        sourceRequest.fields = List.of(sourceName);
        tableService.create(sourceRequest);

        CreateTableRequest targetRequest = new CreateTableRequest();
        targetRequest.tableName = "应用包关联列目标表";
        targetRequest.tableCode = "APPRLCT";
        FieldRequest targetName = new FieldRequest();
        targetName.fieldName = "目标表名称";
        targetName.fieldCode = "name";
        targetName.fieldType = "TEXT";
        targetRequest.fields = List.of(targetName);
        tableService.create(targetRequest);

        Map<String, Object> relation = relationService.create("APPRLC", Map.of(
                "targetTableCode", "APPRLCT", "relationType", "ONE_TO_ONE"));
        String oldRelationId = (String) relation.get("id");
        String sourceFieldId = jdbc.queryForObject(
                "SELECT id FROM sys_data_field WHERE table_id=(SELECT id FROM sys_data_table WHERE table_code='APPRLC') AND field_code='name'",
                String.class);
        try {
            layoutService.saveList("APPRLC", "DEFAULT", Map.of("items", List.of(
                    Map.of("fieldCode", "name", "visible", true),
                    Map.of("fieldCode", "name", "relationId", oldRelationId, "visible", true))));
            layoutService.saveList("APPRLCT", "DEFAULT", Map.of("items", List.of(
                    Map.of("fieldCode", "name", "visible", true),
                    Map.of("fieldCode", "name", "relationId", oldRelationId, "visible", true))));
            String sourceLayoutId = jdbc.queryForObject(
                    "SELECT id FROM sys_list_layout WHERE table_id=(SELECT id FROM sys_data_table WHERE table_code='APPRLC')",
                    String.class);

            AppPackageCodec.PackageData missingRelation = exportedPackage();
            relationColumnItem(missingRelation, sourceLayoutId).put("relation_id", "missing");
            assertThrows(BizException.class, () -> appPackages.importData(missingRelation, "RENAME"));

            AppPackageCodec.PackageData wrongField = exportedPackage();
            relationColumnItem(wrongField, sourceLayoutId).put("field_id", sourceFieldId);
            assertThrows(BizException.class, () -> appPackages.importData(wrongField, "RENAME"));

            AppPackageCodec.PackageData searchable = exportedPackage();
            relationColumnItem(searchable, sourceLayoutId).put("is_query", 1);
            assertThrows(BizException.class, () -> appPackages.importData(searchable, "RENAME"));

            AppPackageCodec.PackageData sortable = exportedPackage();
            relationColumnItem(sortable, sourceLayoutId).put("sortable", 1);
            assertThrows(BizException.class, () -> appPackages.importData(sortable, "RENAME"));

            AppPackageCodec.PackageData childRelation = exportedPackage();
            String oneToManyId = childRelation.tables().get("sys_table_relation").stream()
                    .filter(row -> "ONE_TO_MANY".equals(row.get("relation_type")))
                    .map(row -> (String) row.get("id")).findFirst().orElseThrow();
            relationColumnItem(childRelation, sourceLayoutId).put("relation_id", oneToManyId);
            assertThrows(BizException.class, () -> appPackages.importData(childRelation, "RENAME"));

            appPackages.importData(exportedPackage(), "RENAME");
            String importedSourceId = jdbc.queryForObject(
                    "SELECT id FROM sys_data_table WHERE table_code='APPRLC_2'", String.class);
            String importedTargetId = jdbc.queryForObject(
                    "SELECT id FROM sys_data_table WHERE table_code='APPRLCT_2'", String.class);
            String importedRelationId = jdbc.queryForObject(
                    "SELECT id FROM sys_table_relation WHERE source_table_id=? AND target_table_id=?",
                    String.class, importedSourceId, importedTargetId);
            assertNotEquals(oldRelationId, importedRelationId);
            assertEquals(2, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM sys_list_layout_item WHERE relation_id=?", Integer.class, importedRelationId));
            assertEquals(importedRelationId + ":name", ((Map<?, ?>) ((List<?>) layoutService.getList(
                    "APPRLC_2", "DEFAULT").get("items")).get(1)).get("columnKey"));
            assertEquals(importedRelationId + ":name", ((Map<?, ?>) ((List<?>) layoutService.getList(
                    "APPRLCT_2", "DEFAULT").get("items")).get(1)).get("columnKey"));
            assertEquals(importedRelationId, ((Map<?, ?>) ((List<?>) layoutService.getList(
                    "APPRLCT_2", "DEFAULT").get("items")).get(1)).get("relationId"));
            assertTrue(jdbc.queryForList("PRAGMA foreign_key_check").isEmpty());
        } finally {
            relationService.delete("APPRLCT", oldRelationId);
            tableService.delete("APPRLC", true);
            tableService.delete("APPRLCT", true);
        }
    }

    private AppPackageCodec.PackageData exportedPackage() {
        byte[] exported = appPackages.export();
        return AppPackageCodec.read(new MockMultipartFile("file", "relation-columns.dhapp", null, exported));
    }

    private Map<String, Object> relationColumnItem(AppPackageCodec.PackageData data, String layoutId) {
        return data.tables().get("sys_list_layout_item").stream()
                .filter(row -> layoutId.equals(row.get("layout_id")) && row.get("relation_id") != null)
                .findFirst().orElseThrow();
    }

    private AppPackageCodec.PackageData packageWithTemplateButton(String action, String templateCode, String tableId) {
        byte[] exported = appPackages.export();
        AppPackageCodec.PackageData data = AppPackageCodec.read(
                new MockMultipartFile("file", "template-button.dhapp", null, exported));
        data.tables().get("sys_table_button").add(new java.util.LinkedHashMap<>(Map.of(
                "id", "invalid-template-button",
                "table_id", tableId,
                "button_key", "c:invalid_template",
                "label", "非法模板按钮",
                "zone", "TOP",
                "style", "solid",
                "color", "primary",
                "sort_no", 999,
                "action", action,
                "template_code", templateCode)));
        return data;
    }

    private void createButtonTable() {
        if (count("sys_data_table", "table_code='BTNTEST'") > 0) return;
        CreateTableRequest request = new CreateTableRequest();
        request.tableName = "按钮测试";
        request.tableCode = "BTNTEST";
        FieldRequest name = new FieldRequest();
        name.fieldName = "名称";
        name.fieldCode = "name";
        name.fieldType = "TEXT";
        request.fields = List.of(name);
        tableService.create(request);
    }

    private int count(String table, String where) {
        Integer value = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + where, Integer.class);
        return value == null ? 0 : value;
    }
}
