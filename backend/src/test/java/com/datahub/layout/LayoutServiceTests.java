package com.datahub.layout;

import com.datahub.common.BizException;
import com.datahub.excel.ExcelTemplateService;
import com.datahub.metadata.DataFieldService;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.TableRelationService;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.metadata.dto.TableDtos.CreateTableRequest;
import com.datahub.metadata.dto.TableDtos.FieldRequest;
import com.datahub.metadata.dto.TableDtos.FieldUpdateRequest;
import com.datahub.metadata.dto.TableDtos.RelationRequest;
import com.datahub.metadata.dto.TableDtos.SerialRequest;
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
    ButtonService buttonService;
    @Autowired
    DataTableService tableService;
    @Autowired
    DataFieldService fieldService;
    @Autowired
    TableRelationService relationService;
    @Autowired
    ExcelTemplateService templateService;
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
        Map<String, Object> form = layoutService.getForm("LAYTEST", "DEFAULT");
        assertEquals(2, form.get("columns"));
        assertTrue(((List<?>) form.get("items")).isEmpty(), "默认表单不应预置字段");
        jdbc.update("UPDATE sys_list_layout SET default_sort = NULL WHERE table_id = (SELECT id FROM sys_data_table WHERE table_code = 'LAYTEST')");
        Map<String, Object> list = layoutService.getList("LAYTEST", "DEFAULT");
        assertEquals(10, list.get("pageSize"));
        List<?> defaultSort = (List<?>) list.get("defaultSort");
        assertEquals(1, defaultSort.size());
        assertEquals("update_time", ((Map<?, ?>) defaultSort.get(0)).get("fieldCode"));
        assertEquals("DESC", ((Map<?, ?>) defaultSort.get(0)).get("dir"));
        assertTrue(((List<?>) list.get("items")).stream()
                .map(item -> (Map<?, ?>) item)
                .allMatch(item -> Integer.valueOf(0).equals(((SysDataField) item.get("field")).isSystem)),
                "默认列表不应自动添加系统字段");
        Map<?, ?> btn = (Map<?, ?>) list.get("buttonConfig");
        assertTrue(((List<?>) btn.get("top")).isEmpty(), "默认顶部按钮应为空");
        assertTrue(((List<?>) btn.get("row")).isEmpty(), "默认行按钮应为空");
        jdbc.update("DELETE FROM sys_detail_layout WHERE table_id = (SELECT id FROM sys_data_table WHERE table_code = 'LAYTEST')");
        Map<String, Object> detailLayout = layoutService.getDetail("LAYTEST", "DEFAULT");
        assertEquals(List.of(), detailLayout.get("structure"));
        assertEquals(Map.of(), detailLayout.get("relations"));
        assertEquals(List.of(), detailLayout.get("relationLists"));
    }

    @Test
    void multiFormAndButtons() {
        layoutService.saveForm("LAYTEST", "DEFAULT", Map.of("columns", 2, "items", List.of()));
        layoutService.createForm("LAYTEST", "simple", "简易表单");
        assertEquals(2, layoutService.listForms("LAYTEST").size());
        layoutService.saveForm("LAYTEST", "simple", Map.of("columns", 1,
                "items", List.of(Map.of("fieldCode", "name", "span", 1, "visible", true))));
        assertEquals(1, ((List<?>) layoutService.getForm("LAYTEST", "simple").get("items")).size());
        assertEquals(1, layoutService.getForm("LAYTEST", "simple").get("columns"));
        assertTrue(((List<?>) layoutService.getForm("LAYTEST", "DEFAULT").get("items")).isEmpty());

        buttonService.saveAll("LAYTEST", List.of(
                Map.of("key", "create", "label", "新增", "zone", "TOP", "style", "solid", "color", "primary"),
                Map.of("key", "c:quick", "label", "快捷修改", "zone", "ROW", "style", "link", "color", "success",
                        "action", "EDIT", "formCode", "simple",
                        "enableWhen", Map.of("fieldCode", "name", "op", "IS_NOT_NULL"))));
        List<Map<String, Object>> buttonList = buttonService.listConfig("LAYTEST");
        assertEquals(2, buttonList.size());
        Map<String, Object> customButton = buttonList.stream()
                .filter(item -> "c:quick".equals(item.get("key"))).findFirst().orElseThrow();
        assertEquals("ROW", customButton.get("zone"));
        assertEquals("name", ((Map<?, ?>) customButton.get("enableWhen")).get("fieldCode"));
        buttonService.saveAll("LAYTEST", buttonList);
        assertEquals(2, buttonService.listConfig("LAYTEST").size());
        Map<String, Object> config = buttonService.toConfig("LAYTEST");
        assertEquals(1, ((List<?>) config.get("top")).size());
        assertEquals(1, ((List<?>) config.get("row")).size());
        Map<?, ?> lc = (Map<?, ?>) layoutService.getList("LAYTEST", "DEFAULT").get("buttonConfig");
        assertEquals(1, ((List<?>) lc.get("row")).size());

        assertThrows(BizException.class, () -> layoutService.deleteForm("LAYTEST", "simple"));
        buttonService.saveAll("LAYTEST", List.of());
        layoutService.deleteForm("LAYTEST", "simple");
        assertEquals(1, layoutService.listForms("LAYTEST").size());
    }

    @Test
    void customButtonsSupportZonedActionsAndExcelTemplates() {
        templateService.listTemplates("LAYTEST");
        templateService.createTemplate("LAYTEST", "IMPORT", "button_import", "按钮导入", "DEFAULT");
        List<Map<String, Object>> buttons = List.of(
                Map.of("key", "c:create", "label", "新增", "zone", "TOP", "action", "CREATE", "formCode", "DEFAULT"),
                Map.of("key", "c:import", "label", "导入", "zone", "TOP", "action", "IMPORT", "templateCode", "button_import"),
                Map.of("key", "c:export", "label", "导出", "zone", "TOP", "action", "EXPORT", "templateCode", "DEFAULT"),
                Map.of("key", "c:edit", "label", "修改", "zone", "ROW", "action", "EDIT", "formCode", "DEFAULT"),
                Map.of("key", "c:detail", "label", "详情", "zone", "ROW", "action", "DETAIL", "detailCode", "DEFAULT"));
        try {
            buttonService.saveAll("LAYTEST", buttons);
            List<Map<String, Object>> saved = buttonService.listConfig("LAYTEST");
            assertEquals(5, saved.size());
            assertEquals("button_import", saved.stream().filter(item -> "c:import".equals(item.get("key")))
                    .findFirst().orElseThrow().get("templateCode"));
            buttonService.saveAll("LAYTEST", saved);
            Map<String, Object> config = buttonService.toConfig("LAYTEST");
            assertEquals(5, ((List<?>) config.get("top")).size() + ((List<?>) config.get("row")).size());

            assertThrows(BizException.class, () -> buttonService.saveAll("LAYTEST", List.of(
                    Map.of("key", "c:bad-zone", "label", "错误区域", "zone", "ROW", "action", "CREATE", "formCode", "DEFAULT"))));
            assertThrows(BizException.class, () -> buttonService.saveAll("LAYTEST", List.of(
                    Map.of("key", "c:wrong-type", "label", "错误类型", "zone", "TOP", "action", "EXPORT", "templateCode", "button_import"))));
            assertThrows(BizException.class, () -> buttonService.saveAll("LAYTEST", List.of(
                    Map.of("key", "c:missing-template", "label", "缺失模板", "zone", "TOP", "action", "IMPORT", "templateCode", "missing"))));
            assertThrows(BizException.class, () -> templateService.deleteTemplate("LAYTEST", "IMPORT", "button_import"));
        } finally {
            buttonService.saveAll("LAYTEST", List.of());
            templateService.deleteTemplate("LAYTEST", "IMPORT", "button_import");
        }
    }

    @Test
    void importAndExportButtonsKeepTheSameTemplateCodeByAction() {
        templateService.createTemplate("LAYTEST", "IMPORT", "shared_code", "共享编码导入", "DEFAULT");
        templateService.createTemplate("LAYTEST", "EXPORT", "shared_code", "共享编码导出", "DEFAULT");
        try {
            buttonService.saveAll("LAYTEST", List.of(
                    Map.of("key", "c:import", "label", "简要导入", "zone", "TOP",
                            "action", "IMPORT", "templateCode", "shared_code"),
                    Map.of("key", "c:export", "label", "简要导出", "zone", "TOP",
                            "action", "EXPORT", "templateCode", "shared_code")));
            List<Map<String, Object>> saved = buttonService.listConfig("LAYTEST");
            assertEquals("shared_code", saved.stream().filter(item -> "c:import".equals(item.get("key")))
                    .findFirst().orElseThrow().get("templateCode"));
            assertEquals("shared_code", saved.stream().filter(item -> "c:export".equals(item.get("key")))
                    .findFirst().orElseThrow().get("templateCode"));

            buttonService.saveAll("LAYTEST", saved);
            Map<String, Object> config = buttonService.toConfig("LAYTEST");
            assertEquals(2, ((List<?>) config.get("top")).stream()
                    .map(item -> (Map<?, ?>) item)
                    .filter(item -> "shared_code".equals(item.get("templateCode"))).count());
            assertThrows(BizException.class, () -> templateService.deleteTemplate("LAYTEST", "IMPORT", "shared_code"));
            assertThrows(BizException.class, () -> templateService.deleteTemplate("LAYTEST", "EXPORT", "shared_code"));
        } finally {
            buttonService.saveAll("LAYTEST", List.of());
            templateService.deleteTemplate("LAYTEST", "IMPORT", "shared_code");
            templateService.deleteTemplate("LAYTEST", "EXPORT", "shared_code");
        }
    }

    @Test
    void createModeRoundTrip() {
        layoutService.saveForm("LAYTEST", "DEFAULT", Map.of("columns", 2, "createMode", "BATCH", "items", List.of()));
        assertEquals("BATCH", layoutService.getForm("LAYTEST", "DEFAULT").get("createMode"));
        layoutService.saveForm("LAYTEST", "DEFAULT", Map.of("columns", 2, "createMode", "SINGLE", "items", List.of()));
        assertEquals("SINGLE", layoutService.getForm("LAYTEST", "DEFAULT").get("createMode"));
    }

    @Test
    void defaultSearchExpandedDefaultsToFalseAndCanBeDisabled() {
        createMultiListTable("LSSEARCHDEFAULT", "搜索栏默认状态测试", "name");
        try {
            assertEquals(false, layoutService.getList("LSSEARCHDEFAULT", "DEFAULT").get("defaultSearchExpanded"));
            layoutService.saveList("LSSEARCHDEFAULT", "DEFAULT", Map.of(
                    "defaultSearchExpanded", true,
                    "items", List.of()));
            assertEquals(true, layoutService.getList("LSSEARCHDEFAULT", "DEFAULT").get("defaultSearchExpanded"));
            layoutService.saveList("LSSEARCHDEFAULT", "DEFAULT", Map.of(
                    "defaultSearchExpanded", false,
                    "items", List.of()));
            assertEquals(false, layoutService.getList("LSSEARCHDEFAULT", "DEFAULT").get("defaultSearchExpanded"));
        } finally {
            tableService.delete("LSSEARCHDEFAULT", true);
        }
    }

    @Test
    void keywordSearchDefaultsToDisabledAndCanBeToggled() {
        createMultiListTable("LSKEYWORD", "关键词搜索测试", "name");
        try {
            assertEquals(false, layoutService.getList("LSKEYWORD", "DEFAULT").get("keywordSearchEnabled"));
            layoutService.saveList("LSKEYWORD", "DEFAULT", Map.of(
                    "keywordSearchEnabled", true,
                    "keywordFields", List.of("name"),
                    "items", List.of()));
            assertEquals(true, layoutService.getList("LSKEYWORD", "DEFAULT").get("keywordSearchEnabled"));
            assertEquals(List.of("name"), layoutService.getList("LSKEYWORD", "DEFAULT").get("keywordFields"));
            layoutService.saveList("LSKEYWORD", "DEFAULT", Map.of(
                    "keywordSearchEnabled", false,
                    "items", List.of()));
            assertEquals(false, layoutService.getList("LSKEYWORD", "DEFAULT").get("keywordSearchEnabled"));
        } finally {
            tableService.delete("LSKEYWORD", true);
        }
    }

    @Test
    void searchColumnsDefaultToTwoAndAcceptOnlyOneThroughFour() {
        createMultiListTable("LSSEARCHCOLUMNS", "搜索栏列数测试", "name");
        try {
            assertEquals(2, layoutService.getList("LSSEARCHCOLUMNS", "DEFAULT").get("searchColumns"));
            layoutService.saveList("LSSEARCHCOLUMNS", "DEFAULT", Map.of("searchColumns", 1, "items", List.of()));
            assertEquals(1, layoutService.getList("LSSEARCHCOLUMNS", "DEFAULT").get("searchColumns"));
            layoutService.saveList("LSSEARCHCOLUMNS", "DEFAULT", Map.of("searchColumns", 4, "items", List.of()));
            assertEquals(4, layoutService.getList("LSSEARCHCOLUMNS", "DEFAULT").get("searchColumns"));

            for (Object invalid : List.of(0, 5, 2.5, "2")) {
                assertThrows(BizException.class, () -> layoutService.saveList("LSSEARCHCOLUMNS", "DEFAULT",
                        Map.of("searchColumns", invalid, "items", List.of())));
                assertEquals(4, layoutService.getList("LSSEARCHCOLUMNS", "DEFAULT").get("searchColumns"));
            }
        } finally {
            tableService.delete("LSSEARCHCOLUMNS", true);
        }
    }

    @Test
    void saveFormListDetailRoundTrip() {
        layoutService.saveForm("LAYTEST", "DEFAULT", Map.of(
                "columns", 3,
                "items", List.of(
                        Map.of("fieldCode", "name", "label", "名称", "span", 2, "visible", true, "required", true),
                        Map.of("fieldCode", "memo", "span", 3, "visible", false))));
        Map<String, Object> form = layoutService.getForm("LAYTEST", "DEFAULT");
        assertEquals(3, form.get("columns"));
        List<?> items = (List<?>) form.get("items");
        Map<?, ?> first = (Map<?, ?>) items.get(0);
        assertEquals("名称", first.get("label"));
        assertEquals(2, first.get("span"));

        layoutService.saveList("LAYTEST", "DEFAULT", Map.of(
                "pageSize", 50,
                "keywordFields", List.of("name"),
                "keywordSearchEnabled", true,
                "defaultSearchExpanded", true,
                "defaultSort", List.of(Map.of("fieldCode", "name", "dir", "ASC")),
                "items", List.of(
                        Map.of("fieldCode", "name", "visible", true, "isQuery", true, "queryOperator", "LIKE"),
                        Map.of("fieldCode", "create_time", "visible", true, "isQuery", true,
                                "queryOperator", "GE", "sortable", true))));
        Map<String, Object> list = layoutService.getList("LAYTEST", "DEFAULT");
        assertEquals(50, list.get("pageSize"));
        assertEquals(List.of("name"), list.get("keywordFields"));
        assertEquals(true, list.get("keywordSearchEnabled"));
        assertEquals(true, list.get("defaultSearchExpanded"));
        assertEquals(List.of(Map.of("fieldCode", "name", "dir", "ASC")), list.get("defaultSort"));
        List<?> listItems = (List<?>) list.get("items");
        assertEquals(2, listItems.size(), "未配置的列不应自动补回");
        assertEquals("name", ((Map<?, ?>) listItems.get(0)).get("fieldCode"));
        Map<?, ?> systemItem = (Map<?, ?>) listItems.get(1);
        assertEquals("create_time", systemItem.get("fieldCode"));
        assertEquals(true, systemItem.get("isQuery"));
        assertEquals("GE", systemItem.get("queryOperator"));
        assertEquals(1, ((SysDataField) systemItem.get("field")).isSystem);

        layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                basicData("basic", 3, "全部", List.of(
                        Map.of("kind", "FIELD", "fieldCode", "name", "span", 2),
                        Map.of("kind", "FIELD", "fieldCode", "memo", "span", 3))))));
        Map<?, ?> savedBasic = (Map<?, ?>) ((List<?>) layoutService.getDetail("LAYTEST", "DEFAULT").get("structure")).get(0);
        assertEquals(3, savedBasic.get("columns"));
        assertEquals(List.of("name", "memo"), ((List<?>) savedBasic.get("items")).stream()
                .map(item -> ((Map<?, ?>) item).get("fieldCode")).toList());
    }

    @Test
    void fileAndImageFieldsCannotBeSearchItems() {
        CreateTableRequest req = new CreateTableRequest();
        req.tableName = "文件搜索测试";
        req.tableCode = "LAYFILESEARCH";
        FieldRequest name = new FieldRequest();
        name.fieldName = "名称";
        name.fieldCode = "name";
        name.fieldType = "TEXT";
        FieldRequest file = new FieldRequest();
        file.fieldName = "附件";
        file.fieldCode = "attachment";
        file.fieldType = "FILE";
        FieldRequest image = new FieldRequest();
        image.fieldName = "图片";
        image.fieldCode = "image";
        image.fieldType = "IMAGE";
        req.fields = List.of(name, file, image);
        tableService.create(req);

        for (String fieldCode : List.of("attachment", "image")) {
            BizException error = assertThrows(BizException.class, () -> layoutService.saveList("LAYFILESEARCH", "DEFAULT", Map.of(
                    "items", List.of(Map.of("fieldCode", fieldCode, "visible", true, "isQuery", true,
                            "queryOperator", "IS_NULL")))));
            assertTrue(error.getMessage().contains("文件、图像类字段不能配置为搜索项"));
        }

        layoutService.saveList("LAYFILESEARCH", "DEFAULT", Map.of(
                "items", List.of(Map.of("fieldCode", "attachment", "visible", true, "isQuery", false))));
        jdbc.update("UPDATE sys_list_layout_item SET is_query = 1 WHERE field_id = " +
                "(SELECT id FROM sys_data_field WHERE field_code = 'attachment' AND table_id = " +
                "(SELECT id FROM sys_data_table WHERE table_code = 'LAYFILESEARCH'))");
        Map<?, ?> legacyItem = (Map<?, ?>) ((List<?>) layoutService.getList("LAYFILESEARCH", "DEFAULT").get("items")).get(0);
        assertEquals(false, legacyItem.get("isQuery"));
    }

    @Test
    void multipleDetailsAreIndependentAndDefaultIsProtected() {
        layoutService.createDetail("LAYTEST", "compact", "精简详情");
        assertThrows(BizException.class, () -> layoutService.createDetail("LAYTEST", "compact", "重复详情"));
        assertThrows(BizException.class, () -> layoutService.createDetail("LAYTEST", "Invalid", "无效编码"));
        assertThrows(BizException.class, () -> layoutService.createDetail("LAYTEST", "DEFAULT", "默认详情"));
        try {
            layoutService.saveDetail("LAYTEST", "compact", Map.of(
                    "detailName", "精简详情", "structure", List.of(
                            basicData("basic", 4, "摘要", List.of(
                                    Map.of("kind", "FIELD", "fieldCode", "name", "span", 3))))));
            Map<String, Object> compact = layoutService.getDetail("LAYTEST", "compact");
            assertEquals("compact", compact.get("detailCode"));
            assertEquals("精简详情", compact.get("detailName"));
            assertEquals(4, ((Map<?, ?>) ((List<?>) compact.get("structure")).get(0)).get("columns"));
            assertEquals("DEFAULT", layoutService.getDetail("LAYTEST", "DEFAULT").get("detailCode"));
            assertEquals(List.of(), layoutService.getDetail("LAYTEST", "DEFAULT").get("structure"));
            assertTrue(layoutService.listDetails("LAYTEST").stream()
                    .anyMatch(item -> "compact".equals(item.get("detailCode"))));
            assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "missing",
                    Map.of("structure", List.of())));
        } finally {
            layoutService.deleteDetail("LAYTEST", "compact");
        }
        assertThrows(BizException.class, () -> layoutService.getDetail("LAYTEST", "compact"));
        assertThrows(BizException.class, () -> layoutService.deleteDetail("LAYTEST", "DEFAULT"));
    }

    @Test
    void componentTreeSupportsNestedContainersTabsAndComponentLocalFields() {
        Map<String, Object> repeatedName = Map.of("kind", "FIELD", "fieldCode", "name", "span", 2);
        Map<String, Object> tabs = Map.of("id", "tabs", "type", "TABS", "title", "更多信息", "tabs", List.of(
                Map.of("id", "tab-main", "title", "主表", "nodes", List.of(
                        basicData("tab-basic", 2, "主表字段", List.of(repeatedName)))),
                Map.of("id", "tab-empty", "title", "空白标签", "nodes", List.of())));
        Map<String, Object> inner = Map.of("id", "inner", "type", "CONTAINER", "children", List.of(
                basicData("nested", 1, "嵌套字段", List.of(
                        Map.of("kind", "FIELD", "fieldCode", "name", "span", 1)))));
        Map<String, Object> main = basicData("main", 3, "基本信息", List.of(repeatedName,
                Map.of("kind", "FIELD", "fieldCode", "memo", "span", 1)));
        Map<String, Object> outer = Map.of("id", "outer", "type", "CONTAINER", "title", "员工档案",
                "children", List.of(main, tabs, inner));
        layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(outer)));
        List<?> structure = (List<?>) layoutService.getDetail("LAYTEST", "DEFAULT").get("structure");
        Map<?, ?> savedOuter = (Map<?, ?>) structure.get(0);
        List<?> children = (List<?>) savedOuter.get("children");
        Map<?, ?> savedTabs = (Map<?, ?>) children.get(1);
        List<?> tabMain = (List<?>) ((Map<?, ?>) ((List<?>) savedTabs.get("tabs")).get(0)).get("nodes");
        assertEquals("tab-basic", ((Map<?, ?>) tabMain.get(0)).get("id"));
        assertEquals(List.of(), ((Map<?, ?>) ((List<?>) savedTabs.get("tabs")).get(1)).get("nodes"));

        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                basicData("duplicate", 2, "", List.of(repeatedName, repeatedName))))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                basicData("duplicate-id", 2, "", List.of()), basicData("duplicate-id", 2, "", List.of())))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                Map.of("id", "tabs", "type", "TABS", "tabs", List.of(
                        Map.of("id", "tab", "title", "标签", "nodes", List.of(
                                basicData("one", 2, "", List.of()), basicData("two", 2, "", List.of())))))))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                Map.of("id", "tabs", "type", "TABS", "tabs", List.of(
                        Map.of("id", "tab", "title", "标签", "nodes", List.of(
                                Map.of("id", "nested", "type", "CONTAINER", "children", List.of())))))))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                Map.of("id", "tabs", "type", "TABS", "tabs", List.of())))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", Map.of())));
    }

    @Test
    void detailLayoutValidatesFieldsColumnsAndSpans() {
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                basicData("invalid", 0, "", List.of())))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                basicData("invalid", 8, "", List.of())))));
        layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                basicData("seven", 7, "", List.of(Map.of("kind", "FIELD", "fieldCode", "name", "span", 7))))));
        assertEquals(7, ((Map<?, ?>) ((List<?>) layoutService.getDetail("LAYTEST", "DEFAULT").get("structure")).get(0)).get("columns"));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                basicData("missing", 2, "", List.of(Map.of("kind", "FIELD", "fieldCode", "missing")))))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                basicData("span", 2, "", List.of(Map.of("kind", "FIELD", "fieldCode", "name", "span", 3)))))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                Map.of("id", "unknown", "type", "UNKNOWN")))));
    }

    @Test
    void detailComponentHeightsAreNormalizedAndValidated() {
        Map<String, Object> outer = new java.util.LinkedHashMap<>();
        outer.put("id", "outer");
        outer.put("type", "CONTAINER");
        outer.put("height", Map.of("mode", "FIXED", "px", 360));
        Map<String, Object> basic = new java.util.LinkedHashMap<>(basicData("basic", 2, "", List.of()));
        basic.put("height", Map.of("mode", "FULL"));
        outer.put("children", List.of(basic));
        layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(outer)));
        Map<?, ?> savedOuter = (Map<?, ?>) ((List<?>) layoutService.getDetail("LAYTEST", "DEFAULT").get("structure")).get(0);
        assertEquals(Map.of("mode", "FIXED", "px", 360), savedOuter.get("height"));
        Map<?, ?> savedBasic = (Map<?, ?>) ((List<?>) savedOuter.get("children")).get(0);
        assertEquals(Map.of("mode", "FULL"), savedBasic.get("height"));

        layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                basicData("default-height", 2, "", List.of()))));
        assertEquals(Map.of("mode", "AUTO"), ((Map<?, ?>) ((List<?>) layoutService.getDetail("LAYTEST", "DEFAULT")
                .get("structure")).get(0)).get("height"));

        for (Object invalidHeight : List.of("FIXED", Map.of("mode", "UNKNOWN"),
                Map.of("mode", "FIXED"), Map.of("mode", "FIXED", "px", 0),
                Map.of("mode", "FIXED", "px", 10001))) {
            Map<String, Object> invalid = new java.util.LinkedHashMap<>(basicData("invalid-height", 2, "", List.of()));
            invalid.put("height", invalidHeight);
            assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT",
                    Map.of("structure", List.of(invalid))));
        }
    }

    @Test
    void multipleListDesignsCloneAndRemainIndependent() {
        createMultiListTable("LSMULTI", "列表设计测试", "name");
        createMultiListTable("LSMULTICHILD", "多列表子表", "title");
        try {
            buttonService.saveAll("LSMULTI", List.of(
                    Map.of("key", "create", "label", "新增", "zone", "TOP", "style", "solid", "color", "primary")));
            layoutService.saveList("LSMULTI", "DEFAULT", Map.of(
                    "searchColumns", 3,
                    "pageSize", 50,
                    "keywordFields", List.of("name"),
                    "keywordSearchEnabled", true,
                    "defaultSearchExpanded", true,
                    "defaultSort", List.of(Map.of("fieldCode", "name", "dir", "ASC")),
                    "items", List.of(Map.of("fieldCode", "name", "visible", true, "isQuery", true))));
            layoutService.createList("LSMULTI", "compact", "精简列表", "DEFAULT");
            assertEquals(2, layoutService.listLists("LSMULTI").size());
            Map<String, Object> cloned = layoutService.getList("LSMULTI", "compact");
            assertEquals("compact", cloned.get("listCode"));
            assertEquals(50, cloned.get("pageSize"));
            assertEquals(List.of("name"), cloned.get("keywordFields"));
            assertEquals(true, cloned.get("keywordSearchEnabled"));
            assertEquals(true, cloned.get("defaultSearchExpanded"));
            assertEquals(3, cloned.get("searchColumns"));
            assertEquals(1, ((List<?>) cloned.get("items")).size());
            assertEquals(1, ((List<?>) ((Map<?, ?>) cloned.get("buttonConfig")).get("top")).size());
            buttonService.saveAll("LSMULTI", "compact", List.of());
            assertTrue(((List<?>) ((Map<?, ?>) layoutService.getList("LSMULTI", "compact")
                    .get("buttonConfig")).get("top")).isEmpty());
            assertEquals(1, ((List<?>) ((Map<?, ?>) layoutService.getList("LSMULTI", "DEFAULT")
                    .get("buttonConfig")).get("top")).size());

            layoutService.saveList("LSMULTI", "compact", Map.of(
                    "listName", "紧凑列表",
                    "items", List.of(Map.of("fieldCode", "name", "visible", false))));
            assertEquals("DEFAULT", layoutService.getList("LSMULTI", "DEFAULT").get("listCode"));
            assertTrue(((List<?>) layoutService.getList("LSMULTI", "DEFAULT").get("items")).stream()
                    .map(item -> (Map<?, ?>) item)
                    .anyMatch(item -> Boolean.TRUE.equals(item.get("visible"))));
            assertEquals("紧凑列表", layoutService.getList("LSMULTI", "compact").get("listName"));
            assertEquals(false, layoutService.getList("LSMULTI", "compact").get("defaultSearchExpanded"));
            assertEquals(false, layoutService.getList("LSMULTI", "compact").get("keywordSearchEnabled"));
            assertEquals(3, layoutService.getList("LSMULTI", "compact").get("searchColumns"));
            layoutService.saveList("LSMULTI", "compact", Map.of("searchColumns", 2, "items", List.of()));
            assertEquals(3, layoutService.getList("LSMULTI", "DEFAULT").get("searchColumns"));
            assertEquals(true, layoutService.getList("LSMULTI", "DEFAULT").get("keywordSearchEnabled"));
            assertEquals(true, layoutService.getList("LSMULTI", "DEFAULT").get("defaultSearchExpanded"));
            assertThrows(BizException.class, () -> layoutService.createList("LSMULTI", "compact", "重复", "DEFAULT"));
            assertThrows(BizException.class, () -> layoutService.createList("LSMULTI", "Invalid", "无效", "DEFAULT"));
            assertThrows(BizException.class, () -> layoutService.deleteList("LSMULTI", "DEFAULT"));
            assertThrows(BizException.class, () -> layoutService.getList("LSMULTI", "missing"));

            Map<String, Object> relation = relationService.create("LSMULTI", Map.of(
                    "targetTableCode", "LSMULTICHILD", "relationType", "ONE_TO_MANY"));
            try {
                layoutService.createList("LSMULTICHILD", "compact", "子表精简列表", "DEFAULT");
                assertThrows(BizException.class, () -> layoutService.saveDetail("LSMULTI", "DEFAULT", Map.of(
                        "structure", List.of(relationList("related", (String) relation.get("id"),
                                Map.of("listCode", "missing"))))));
                layoutService.saveDetail("LSMULTI", "DEFAULT", Map.of("structure", List.of(
                        relationList("related", (String) relation.get("id"), Map.of("listCode", "compact")))));
                assertThrows(BizException.class, () -> layoutService.deleteList("LSMULTICHILD", "compact"));
                layoutService.saveDetail("LSMULTI", "DEFAULT", Map.of("structure", List.of()));
                layoutService.deleteList("LSMULTICHILD", "compact");
            } finally {
                relationService.delete("LSMULTICHILD", (String) relation.get("id"));
            }
            assertTrue(layoutService.listLists("LSMULTICHILD").stream()
                    .noneMatch(item -> "compact".equals(item.get("listCode"))));
        } finally {
            tableService.delete("LSMULTICHILD", true);
            tableService.delete("LSMULTI", true);
        }
    }

    @Test
    void listSearchDefaultsAndRelationTargetsRoundTripAndValidate() {
        createMultiListTable("LSQRYTGT", "搜索目标表", "name");
        FieldRequest score = new FieldRequest();
        score.fieldName = "分数";
        score.fieldCode = "score";
        score.fieldType = "NUMBER";
        fieldService.addField("LSQRYTGT", score);
        CreateTableRequest request = new CreateTableRequest();
        request.tableName = "搜索配置源表";
        request.tableCode = "LSQRYSRC";
        FieldRequest title = new FieldRequest();
        title.fieldName = "标题";
        title.fieldCode = "title";
        title.fieldType = "TEXT";
        FieldRequest eventDate = new FieldRequest();
        eventDate.fieldName = "日期";
        eventDate.fieldCode = "event_date";
        eventDate.fieldType = "DATE";
        FieldRequest relation = new FieldRequest();
        relation.fieldName = "目标";
        relation.fieldCode = "target_id";
        relation.fieldType = "RELATION";
        RelationRequest relationRequest = new RelationRequest();
        relationRequest.targetTableCode = "LSQRYTGT";
        relationRequest.displayFieldCodes = List.of("name");
        relation.relation = relationRequest;
        request.fields = List.of(title, eventDate, relation);
        tableService.create(request);
        try {
            Map<?, ?> generatedRelation = ((List<?>) layoutService.getList("LSQRYSRC", "DEFAULT").get("items")).stream()
                    .map(item -> (Map<?, ?>) item)
                    .filter(item -> "target_id".equals(item.get("fieldCode"))).findFirst().orElseThrow();
            assertEquals("LIKE", generatedRelation.get("queryOperator"));

            String relativeDefault = "{\"preset\":\"RELATIVE\",\"amount\":7,\"unit\":\"DAY\"}";
            layoutService.saveList("LSQRYSRC", "DEFAULT", Map.of("items", List.of(
                    Map.of("fieldCode", "target_id", "isQuery", true, "queryOperator", "LIKE",
                            "relationFieldCode", "name", "visible", true),
                    Map.of("fieldCode", "event_date", "isQuery", true, "queryOperator", "BETWEEN",
                            "defaultQueryValue", relativeDefault, "visible", true),
                    Map.of("fieldCode", "title", "isQuery", true, "queryOperator", "LIKE",
                            "visible", false))));
            List<?> savedItems = (List<?>) layoutService.getList("LSQRYSRC", "DEFAULT").get("items");
            Map<?, ?> relationItem = savedItems.stream().map(item -> (Map<?, ?>) item)
                    .filter(item -> "target_id".equals(item.get("fieldCode"))).findFirst().orElseThrow();
            Map<?, ?> dateItem = savedItems.stream().map(item -> (Map<?, ?>) item)
                    .filter(item -> "event_date".equals(item.get("fieldCode"))).findFirst().orElseThrow();
            assertEquals("name", relationItem.get("relationFieldCode"));
            assertEquals(relativeDefault, dateItem.get("defaultQueryValue"));
            Map<?, ?> queryOnlyItem = savedItems.stream().map(item -> (Map<?, ?>) item)
                    .filter(item -> "title".equals(item.get("fieldCode"))).findFirst().orElseThrow();
            assertEquals(true, queryOnlyItem.get("isQuery"));
            assertEquals(false, queryOnlyItem.get("visible"));

            layoutService.createList("LSQRYSRC", "copy", "复制列表", "DEFAULT");
            Map<?, ?> clonedRelation = ((List<?>) layoutService.getList("LSQRYSRC", "copy").get("items")).stream()
                    .map(item -> (Map<?, ?>) item)
                    .filter(item -> "target_id".equals(item.get("fieldCode"))).findFirst().orElseThrow();
            Map<?, ?> clonedDate = ((List<?>) layoutService.getList("LSQRYSRC", "copy").get("items")).stream()
                    .map(item -> (Map<?, ?>) item)
                    .filter(item -> "event_date".equals(item.get("fieldCode"))).findFirst().orElseThrow();
            assertEquals("name", clonedRelation.get("relationFieldCode"));
            assertEquals(relativeDefault, clonedDate.get("defaultQueryValue"));

            FieldUpdateRequest rename = new FieldUpdateRequest();
            rename.newFieldCode = "renamed_name";
            rename.confirm = true;
            fieldService.update("LSQRYTGT", "name", rename);
            assertEquals("renamed_name", ((Map<?, ?>) ((List<?>) layoutService.getList("LSQRYSRC", "DEFAULT").get("items")).get(0))
                    .get("relationFieldCode"));

            assertThrows(BizException.class, () -> layoutService.saveList("LSQRYSRC", "DEFAULT", Map.of(
                    "items", List.of(Map.of("fieldCode", "target_id", "isQuery", true)))));
            assertThrows(BizException.class, () -> layoutService.saveList("LSQRYSRC", "DEFAULT", Map.of(
                    "items", List.of(Map.of("fieldCode", "target_id", "isQuery", true,
                            "relationFieldCode", "title")))));
            assertThrows(BizException.class, () -> layoutService.saveList("LSQRYSRC", "DEFAULT", Map.of(
                    "items", List.of(Map.of("fieldCode", "target_id", "isQuery", true,
                            "relationFieldCode", "is_deleted")))));
            assertThrows(BizException.class, () -> layoutService.saveList("LSQRYSRC", "DEFAULT", Map.of(
                    "items", List.of(Map.of("fieldCode", "target_id", "isQuery", true,
                            "queryOperator", "LIKE", "relationFieldCode", "score")))));
            assertThrows(BizException.class, () -> saveQueryDefault("LSQRYSRC", "target_id", "EQ", "ax",
                    Map.of("relationFieldCode", "score")));
            saveQueryDefault("LSQRYSRC", "target_id", "EQ", "20", Map.of("relationFieldCode", "score"));
            assertThrows(BizException.class, () -> layoutService.saveList("LSQRYSRC", "DEFAULT", Map.of(
                    "items", List.of(Map.of("fieldCode", "event_date", "isQuery", true,
                            "relationFieldCode", "renamed_name")))));
        } finally {
            tableService.delete("LSQRYSRC", true);
            tableService.delete("LSQRYTGT", true);
        }
    }

    @Test
    void listSearchDefaultsValidateFieldRules() {
        CreateTableRequest request = new CreateTableRequest();
        request.tableName = "搜索默认值校验";
        request.tableCode = "LSVALID";
        FieldRequest age = new FieldRequest();
        age.fieldName = "年龄";
        age.fieldCode = "age";
        age.fieldType = "NUMBER";
        age.config = Map.of("scale", 0, "allowNegative", false, "min", 18, "max", 65);
        FieldRequest code = new FieldRequest();
        code.fieldName = "编码";
        code.fieldCode = "code";
        code.fieldType = "TEXT";
        code.config = Map.of("regex", "^[A-Z]+$", "regexMessage", "编码只能包含大写字母");
        FieldRequest serial = new FieldRequest();
        serial.fieldName = "单号";
        serial.fieldCode = "serial_no";
        serial.fieldType = "SERIAL";
        SerialRequest serialRule = new SerialRequest();
        serialRule.prefix = "ORD-";
        serialRule.dateFormat = "yyyyMMdd";
        serialRule.seqDigits = 4;
        serialRule.allowManual = true;
        serial.serial = serialRule;
        FieldRequest eventDate = new FieldRequest();
        eventDate.fieldName = "日期";
        eventDate.fieldCode = "event_date";
        eventDate.fieldType = "DATE";
        request.fields = List.of(age, code, serial, eventDate);
        tableService.create(request);
        try {
            saveQueryDefault("LSVALID", "age", "EQ", "25");
            assertThrows(BizException.class, () -> saveQueryDefault("LSVALID", "age", "EQ", "ax"));
            assertThrows(BizException.class, () -> saveQueryDefault("LSVALID", "age", "EQ", "17"));
            assertThrows(BizException.class, () -> saveQueryDefault("LSVALID", "age", "EQ", "66"));
            assertThrows(BizException.class, () -> saveQueryDefault("LSVALID", "age", "EQ", "-1"));
            assertThrows(BizException.class, () -> saveQueryDefault("LSVALID", "age", "EQ", "1.5"));
            assertThrows(BizException.class, () -> saveQueryDefault("LSVALID", "age", "IN", "[\"20\",\"ax\"]"));
            assertThrows(BizException.class, () -> saveQueryDefault("LSVALID", "age", "BETWEEN", "[\"20\",\"ax\"]"));
            saveQueryDefault("LSVALID", "age", "BETWEEN", "[\"20\",\"30\"]");

            saveQueryDefault("LSVALID", "code", "EQ", "ABC");
            assertThrows(BizException.class, () -> saveQueryDefault("LSVALID", "code", "EQ", "abc"));
            saveQueryDefault("LSVALID", "serial_no", "LIKE", "ORD-202611290001");
            assertThrows(BizException.class, () -> saveQueryDefault("LSVALID", "serial_no", "LIKE", "BAD-202611290001"));
            assertThrows(BizException.class, () -> saveQueryDefault("LSVALID", "serial_no", "LIKE", "ORD-202602300001"));
            assertThrows(BizException.class, () -> saveQueryDefault("LSVALID", "serial_no", "LIKE", "ORD-20261129001"));

            saveQueryDefault("LSVALID", "event_date", "BETWEEN", "{\"preset\":\"CURRENT_MONTH\"}");
            saveQueryDefault("LSVALID", "event_date", "BETWEEN", "[\"2026-11-01\",\"2026-11-30\"]");
            assertThrows(BizException.class, () -> saveQueryDefault("LSVALID", "event_date", "EQ", "2026-02-30"));
        } finally {
            tableService.delete("LSVALID", true);
        }
    }

    @Test
    void oneToOneRelationColumnsRoundTripCloneAndValidate() {
        createMultiListTable("LCOLSRC", "关联列源表", "name");
        createMultiListTable("LCOLTGT", "关联列目标表", "name");
        createMultiListTable("LCOLCHILD", "关联列子表", "title");
        FieldRequest memo = new FieldRequest();
        memo.fieldName = "目标备注";
        memo.fieldCode = "memo";
        memo.fieldType = "TEXTAREA";
        fieldService.addField("LCOLTGT", memo);
        Map<String, Object> relation = relationService.create("LCOLSRC", Map.of(
                "targetTableCode", "LCOLTGT", "relationType", "ONE_TO_ONE"));
        String relationId = (String) relation.get("id");
        try {
            layoutService.saveList("LCOLSRC", "DEFAULT", Map.of("items", List.of(
                    Map.of("fieldCode", "name", "visible", true, "sortable", true,
                            "isQuery", true, "queryOperator", "LIKE"),
                    Map.of("fieldCode", "name", "relationId", relationId, "visible", true, "sortable", true),
                    Map.of("fieldCode", "memo", "relationId", relationId, "visible", true))));
            List<?> items = (List<?>) layoutService.getList("LCOLSRC", "DEFAULT").get("items");
            assertEquals(3, items.size());
            Map<?, ?> current = (Map<?, ?>) items.get(0);
            Map<?, ?> relatedName = (Map<?, ?>) items.get(1);
            Map<?, ?> relatedMemo = (Map<?, ?>) items.get(2);
            assertEquals("name", current.get("columnKey"));
            assertEquals(relationId + ":name", relatedName.get("columnKey"));
            assertEquals(relationId + ":memo", relatedMemo.get("columnKey"));
            assertEquals("LCOLSRC", current.get("tableCode"));
            assertEquals("LCOLTGT", relatedName.get("tableCode"));
            assertEquals(relationId, relatedName.get("relationId"));
            assertEquals(true, current.get("isQuery"));
            assertEquals(false, relatedName.get("isQuery"));
            assertEquals(false, relatedName.get("sortable"));
            assertNull(relatedName.get("queryOperator"));

            layoutService.createList("LCOLSRC", "copy", "关联列副本", "DEFAULT");
            List<?> cloned = (List<?>) layoutService.getList("LCOLSRC", "copy").get("items");
            assertEquals(3, cloned.size());
            assertEquals(relationId, ((Map<?, ?>) cloned.get(1)).get("relationId"));
            assertEquals(relationId + ":name", ((Map<?, ?>) cloned.get(1)).get("columnKey"));

            assertThrows(BizException.class, () -> layoutService.saveList("LCOLSRC", "DEFAULT", Map.of(
                    "items", List.of(Map.of("fieldCode", "name", "relationId", relationId, "isQuery", true)))));
            assertThrows(BizException.class, () -> layoutService.saveList("LCOLSRC", "DEFAULT", Map.of(
                    "items", List.of(Map.of("fieldCode", "name", "relationId", "missing")))));
            assertThrows(BizException.class, () -> layoutService.saveList("LCOLSRC", "DEFAULT", Map.of(
                    "items", List.of(Map.of("fieldCode", "missing", "relationId", relationId)))));
            assertThrows(BizException.class, () -> layoutService.saveList("LCOLSRC", "DEFAULT", Map.of(
                    "items", List.of(
                            Map.of("fieldCode", "name", "relationId", relationId),
                            Map.of("fieldCode", "name", "relationId", relationId)))));
            assertThrows(BizException.class, () -> layoutService.saveList("LCOLTGT", "DEFAULT", Map.of(
                    "items", List.of(Map.of("fieldCode", "lcoltgt_id", "relationId", relationId)))));

            Map<String, Object> childRelation = relationService.create("LCOLSRC", Map.of(
                    "targetTableCode", "LCOLCHILD", "relationType", "ONE_TO_MANY"));
            assertThrows(BizException.class, () -> layoutService.saveList("LCOLSRC", "DEFAULT", Map.of(
                    "items", List.of(Map.of("fieldCode", "title", "relationId", childRelation.get("id"))))));
            relationService.delete("LCOLCHILD", (String) childRelation.get("id"));

            relationService.delete("LCOLTGT", relationId);
            assertTrue(((List<?>) layoutService.getList("LCOLSRC", "DEFAULT").get("items")).stream()
                    .map(item -> (Map<?, ?>) item)
                    .allMatch(item -> item.get("relationId") == null));
            assertEquals(0, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM sys_list_layout_item WHERE relation_id=?", Integer.class, relationId));
        } finally {
            for (Map<String, Object> remaining : relationService.list("LCOLSRC")) {
                relationService.delete("LCOLSRC", (String) remaining.get("id"));
            }
            tableService.delete("LCOLCHILD", true);
            tableService.delete("LCOLSRC", true);
            tableService.delete("LCOLTGT", true);
        }
    }

    private void saveQueryDefault(String tableCode, String fieldCode, String operator, Object value) {
        saveQueryDefault(tableCode, fieldCode, operator, value, Map.of());
    }

    private void saveQueryDefault(String tableCode, String fieldCode, String operator, Object value,
                                  Map<String, Object> extra) {
        Map<String, Object> item = new java.util.HashMap<>(extra);
        item.put("fieldCode", fieldCode);
        item.put("isQuery", true);
        item.put("queryOperator", operator);
        item.put("defaultQueryValue", value);
        layoutService.saveList(tableCode, "DEFAULT", Map.of("items", List.of(item)));
    }

    private void createMultiListTable(String code, String name, String fieldCode) {
        CreateTableRequest request = new CreateTableRequest();
        request.tableName = name;
        request.tableCode = code;
        FieldRequest field = new FieldRequest();
        field.fieldName = "名称";
        field.fieldCode = fieldCode;
        field.fieldType = "TEXT";
        request.fields = List.of(field);
        tableService.create(request);
    }

    @Test
    void relationListComponentsValidateOwnershipOrderAndVisibility() {
        if (tableService.list().stream().noneMatch(table -> "LAYRELATED".equals(table.tableCode))) {
            CreateTableRequest related = new CreateTableRequest();
            related.tableName = "关联列表测试";
            related.tableCode = "LAYRELATED";
            FieldRequest title = new FieldRequest();
            title.fieldName = "标题";
            title.fieldCode = "title";
            title.fieldType = "TEXT";
            related.fields = List.of(title);
            tableService.create(related);
        }
        Map<String, Object> relation = relationService.create("LAYTEST", Map.of(
                "targetTableCode", "LAYRELATED", "relationType", "ONE_TO_MANY"));
        String relationId = (String) relation.get("id");
        try {
            layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                    Map.of("id", "tabs", "type", "TABS", "tabs", List.of(
                            Map.of("id", "tab", "title", "子表", "nodes", List.of(
                                    relationList("related", relationId,
                                            Map.of("title", "  子表数据  ", "visible", 0)))))))));
            List<?> saved = (List<?>) layoutService.getDetail("LAYTEST", "DEFAULT").get("relationLists");
            assertEquals(1, saved.size());
            Map<?, ?> item = (Map<?, ?>) saved.get(0);
            assertEquals(relationId, item.get("relationId"));
            assertEquals("子表数据", item.get("title"));
            assertEquals(false, item.get("visible"));

            layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                    relationList("related", relationId, Map.of("visible", true)))));
            assertEquals(true, ((Map<?, ?>) ((List<?>) layoutService.getDetail("LAYTEST", "DEFAULT").get("relationLists")).get(0)).get("visible"));
            assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                    relationList("one", relationId, Map.of()), relationList("two", relationId, Map.of())))));
            assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                    relationList("missing", "missing", Map.of())))));
            assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "DEFAULT", Map.of("structure", List.of(
                    relationList("long", relationId, Map.of("title", "x".repeat(51)))))));
        } finally {
            relationService.delete("LAYRELATED", relationId);
            tableService.delete("LAYRELATED", true);
        }
    }

    private Map<String, Object> basicData(String id, int columns, String title, List<Map<String, Object>> items) {
        return Map.of("id", id, "type", "BASIC_DATA", "title", title, "columns", columns, "items", items);
    }

    private Map<String, Object> relationList(String id, String relationId, Map<String, Object> config) {
        Map<String, Object> node = new java.util.LinkedHashMap<>();
        node.put("id", id);
        node.put("type", "RELATION_LIST");
        node.put("relationId", relationId);
        node.putAll(config);
        return node;
    }
}