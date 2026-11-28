package com.datahub.layout;

import com.datahub.common.BizException;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.TableRelationService;
import com.datahub.metadata.entity.SysDataField;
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
    ButtonService buttonService;
    @Autowired
    DataTableService tableService;
    @Autowired
    TableRelationService relationService;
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
        assertTrue(((List<?>) form.get("items")).isEmpty(), "默认表单不应预置字段");
        jdbc.update("UPDATE sys_list_layout SET default_sort = NULL WHERE table_id = (SELECT id FROM sys_data_table WHERE table_code = 'LAYTEST')");
        Map<String, Object> list = layoutService.getList("LAYTEST");
        assertEquals(20, list.get("pageSize"));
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
        Map<String, Object> detailLayout = layoutService.getDetail("LAYTEST");
        assertEquals(2, detailLayout.get("columns"));
        List<?> groups = (List<?>) detailLayout.get("groups");
        assertFalse(groups.isEmpty());
        Map<?, ?> group = (Map<?, ?>) groups.get(0);
        assertEquals(List.of(), group.get("fields"));
        assertEquals(Map.of(), group.get("fieldSpans"));
        assertEquals(Map.of(), detailLayout.get("relations"));
        assertEquals(List.of(), detailLayout.get("relationLists"));
    }

    @Test
    void multiFormAndButtons() {
        layoutService.saveForm("LAYTEST", Map.of("columns", 2, "items", List.of()));
        layoutService.createForm("LAYTEST", "simple", "简易表单");
        assertEquals(2, layoutService.listForms("LAYTEST").size());
        layoutService.saveForm("LAYTEST", "simple", Map.of("columns", 1,
                "items", List.of(Map.of("fieldCode", "name", "span", 1, "visible", true))));
        assertEquals(1, ((List<?>) layoutService.getForm("LAYTEST", "simple").get("items")).size());
        assertEquals(1, layoutService.getForm("LAYTEST", "simple").get("columns"));
        assertTrue(((List<?>) layoutService.getForm("LAYTEST").get("items")).isEmpty());

        buttonService.saveAll("LAYTEST", List.of(
                Map.of("key", "create", "label", "新增", "zone", "TOP", "style", "solid", "color", "primary"),
                Map.of("key", "c:quick", "label", "快捷录入", "zone", "ROW", "style", "link", "color", "success",
                        "action", "CREATE", "formCode", "simple",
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
        Map<?, ?> lc = (Map<?, ?>) layoutService.getList("LAYTEST").get("buttonConfig");
        assertEquals(1, ((List<?>) lc.get("row")).size());

        assertThrows(BizException.class, () -> layoutService.deleteForm("LAYTEST", "simple"));
        buttonService.saveAll("LAYTEST", List.of());
        layoutService.deleteForm("LAYTEST", "simple");
        assertEquals(1, layoutService.listForms("LAYTEST").size());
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
                "items", List.of(
                        Map.of("fieldCode", "name", "visible", true, "isQuery", true, "queryOperator", "LIKE"),
                        Map.of("fieldCode", "create_time", "visible", true, "isQuery", true,
                                "queryOperator", "GE", "sortable", true))));
        Map<String, Object> list = layoutService.getList("LAYTEST");
        assertEquals(50, list.get("pageSize"));
        assertEquals(List.of("name"), list.get("keywordFields"));
        assertEquals(List.of(Map.of("fieldCode", "name", "dir", "ASC")), list.get("defaultSort"));
        List<?> listItems = (List<?>) list.get("items");
        assertEquals(2, listItems.size(), "未配置的列不应自动补回");
        assertEquals("name", ((Map<?, ?>) listItems.get(0)).get("fieldCode"));
        Map<?, ?> systemItem = (Map<?, ?>) listItems.get(1);
        assertEquals("create_time", systemItem.get("fieldCode"));
        assertEquals(true, systemItem.get("isQuery"));
        assertEquals("GE", systemItem.get("queryOperator"));
        assertEquals(1, ((SysDataField) systemItem.get("field")).isSystem);

        layoutService.saveDetail("LAYTEST", Map.of("columns", 3,
                "groups", List.of(Map.of(
                        "title", "全部",
                        "fields", List.of("name", "memo"),
                        "fieldSpans", Map.of("name", 2, "memo", 3)))));
        Map<String, Object> savedDetail = layoutService.getDetail("LAYTEST");
        assertEquals(3, savedDetail.get("columns"));
        Map<?, ?> savedGroup = (Map<?, ?>) ((List<?>) savedDetail.get("groups")).get(0);
        assertEquals(List.of("name", "memo"), savedGroup.get("fields"));
        assertEquals(Map.of("name", 2, "memo", 3), savedGroup.get("fieldSpans"));
    }

    @Test
    void multipleDetailsAreIndependentAndDefaultIsProtected() {
        layoutService.createDetail("LAYTEST", "compact", "精简详情");
        assertThrows(BizException.class, () -> layoutService.createDetail("LAYTEST", "compact", "重复详情"));
        assertThrows(BizException.class, () -> layoutService.createDetail("LAYTEST", "Invalid", "无效编码"));
        assertThrows(BizException.class, () -> layoutService.createDetail("LAYTEST", "DEFAULT", "默认详情"));
        try {
            layoutService.saveDetail("LAYTEST", "compact", Map.of(
                    "detailName", "精简详情", "columns", 4,
                    "groups", List.of(Map.of("title", "摘要", "items", List.of(
                            Map.of("kind", "FIELD", "fieldCode", "name", "span", 3))))));
            Map<String, Object> compact = layoutService.getDetail("LAYTEST", "compact");
            assertEquals("compact", compact.get("detailCode"));
            assertEquals("精简详情", compact.get("detailName"));
            assertEquals(4, compact.get("columns"));
            assertEquals("DEFAULT", layoutService.getDetail("LAYTEST").get("detailCode"));
            assertEquals(2, layoutService.getDetail("LAYTEST").get("columns"));
            assertTrue(layoutService.listDetails("LAYTEST").stream()
                    .anyMatch(item -> "compact".equals(item.get("detailCode"))));
            assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", "missing", Map.of(
                    "columns", 2, "groups", List.of(Map.of("items", List.of())))));
        } finally {
            layoutService.deleteDetail("LAYTEST", "compact");
        }
        assertThrows(BizException.class, () -> layoutService.getDetail("LAYTEST", "compact"));
        assertThrows(BizException.class, () -> layoutService.deleteDetail("LAYTEST", "DEFAULT"));
    }

    @Test
    void unifiedDetailItemsKeepOrderAndLegacyFieldsCompatible() {
        layoutService.saveDetail("LAYTEST", Map.of("columns", 3,
                "groups", List.of(Map.of("title", "混合顺序", "items", List.of(
                        Map.of("kind", "FIELD", "fieldCode", "memo", "label", "详细备注", "span", 2),
                        Map.of("kind", "FIELD", "fieldCode", "name", "span", 1))))));
        Map<?, ?> group = (Map<?, ?>) ((List<?>) layoutService.getDetail("LAYTEST").get("groups")).get(0);
        List<?> items = (List<?>) group.get("items");
        assertEquals("memo", ((Map<?, ?>) items.get(0)).get("fieldCode"));
        assertEquals("name", ((Map<?, ?>) items.get(1)).get("fieldCode"));
        assertEquals("详细备注", ((Map<?, ?>) items.get(0)).get("label"));
        assertEquals(List.of("memo", "name"), group.get("fields"));
        assertEquals(Map.of("name", 1, "memo", 2), group.get("fieldSpans"));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                "groups", List.of(Map.of("items", List.of(
                        Map.of("kind", "FIELD", "fieldCode", "name"),
                        Map.of("kind", "FIELD", "fieldCode", "name")))))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                "groups", List.of(Map.of("items", List.of(
                        Map.of("kind", "UNKNOWN", "fieldCode", "name")))))));
    }

    @Test
    void detailLayoutValidatesFieldsAndSpans() {
        layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                "groups", List.of(Map.of("title", "基本信息", "fields", List.of("name", "memo")))));
        Map<?, ?> legacyGroup = (Map<?, ?>) ((List<?>) layoutService.getDetail("LAYTEST").get("groups")).get(0);
        assertEquals(Map.of("name", 1, "memo", 1), legacyGroup.get("fieldSpans"));

        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", Map.of("columns", 0,
                "groups", List.of(Map.of("fields", List.of("name"))))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", Map.of("columns", 8,
                "groups", List.of(Map.of("fields", List.of("name"))))));
        layoutService.saveDetail("LAYTEST", Map.of("columns", 7,
                "groups", List.of(Map.of("fields", List.of("name"), "fieldSpans", Map.of("name", 7)))));
        assertEquals(7, layoutService.getDetail("LAYTEST").get("columns"));
        layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                "groups", List.of(Map.of("fields", List.of("name")))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                "groups", List.of(Map.of("fields", List.of("missing"))))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                "groups", List.of(Map.of("fields", List.of("name"), "fieldSpans", Map.of("name", 3))))));
        assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                "groups", List.of(
                        Map.of("title", "第一组", "fields", List.of("name")),
                        Map.of("title", "第二组", "fields", List.of("name"))))));
        assertEquals(2, layoutService.getDetail("LAYTEST").get("columns"));
    }

    @Test
    void multipleListDesignsCloneAndRemainIndependent() {
        createMultiListTable("LSMULTI", "列表设计测试", "name");
        createMultiListTable("LSMULTICHILD", "多列表子表", "title");
        try {
            buttonService.saveAll("LSMULTI", List.of(
                    Map.of("key", "create", "label", "新增", "zone", "TOP", "style", "solid", "color", "primary")));
            layoutService.saveList("LSMULTI", Map.of("columns", 2,
                    "pageSize", 50,
                    "keywordFields", List.of("name"),
                    "defaultSort", List.of(Map.of("fieldCode", "name", "dir", "ASC")),
                    "items", List.of(Map.of("fieldCode", "name", "visible", true, "isQuery", true))));
            layoutService.createList("LSMULTI", "compact", "精简列表");
            assertEquals(2, layoutService.listLists("LSMULTI").size());
            Map<String, Object> cloned = layoutService.getList("LSMULTI", "compact");
            assertEquals("compact", cloned.get("listCode"));
            assertEquals(50, cloned.get("pageSize"));
            assertEquals(List.of("name"), cloned.get("keywordFields"));
            assertEquals(1, ((List<?>) cloned.get("items")).size());
            assertEquals(1, ((List<?>) ((Map<?, ?>) cloned.get("buttonConfig")).get("top")).size());
            buttonService.saveAll("LSMULTI", "compact", List.of());
            assertTrue(((List<?>) ((Map<?, ?>) layoutService.getList("LSMULTI", "compact")
                    .get("buttonConfig")).get("top")).isEmpty());
            assertEquals(1, ((List<?>) ((Map<?, ?>) layoutService.getList("LSMULTI")
                    .get("buttonConfig")).get("top")).size());

            layoutService.saveList("LSMULTI", "compact", Map.of(
                    "listName", "紧凑列表",
                    "items", List.of(Map.of("fieldCode", "name", "visible", false))));
            assertEquals("DEFAULT", layoutService.getList("LSMULTI").get("listCode"));
            assertTrue(((List<?>) layoutService.getList("LSMULTI").get("items")).stream()
                    .map(item -> (Map<?, ?>) item)
                    .anyMatch(item -> Boolean.TRUE.equals(item.get("visible"))));
            assertEquals("紧凑列表", layoutService.getList("LSMULTI", "compact").get("listName"));
            assertThrows(BizException.class, () -> layoutService.createList("LSMULTI", "compact", "重复"));
            assertThrows(BizException.class, () -> layoutService.createList("LSMULTI", "Invalid", "无效"));
            assertThrows(BizException.class, () -> layoutService.deleteList("LSMULTI", "DEFAULT"));
            assertThrows(BizException.class, () -> layoutService.getList("LSMULTI", "missing"));

            Map<String, Object> relation = relationService.create("LSMULTI", Map.of(
                    "targetTableCode", "LSMULTICHILD", "relationType", "ONE_TO_MANY"));
            try {
                layoutService.createList("LSMULTICHILD", "compact", "子表精简列表");
                assertThrows(BizException.class, () -> layoutService.saveDetail("LSMULTI", Map.of(
                        "columns", 2, "groups", List.of(Map.of("items", List.of())),
                        "relationLists", List.of(Map.of("relationId", relation.get("id"), "listCode", "missing")))));
                layoutService.saveDetail("LSMULTI", Map.of("columns", 2,
                        "groups", List.of(Map.of("items", List.of())),
                        "relationLists", List.of(Map.of("relationId", relation.get("id"), "listCode", "compact"))));
                assertThrows(BizException.class, () -> layoutService.deleteList("LSMULTICHILD", "compact"));
                layoutService.saveDetail("LSMULTI", Map.of("columns", 2,
                        "groups", List.of(Map.of("items", List.of()))));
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
    void relationListsValidateOwnershipOrderAndVisibility() {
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
            layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                    "groups", List.of(Map.of("items", List.of())),
                    "relationLists", List.of(Map.of(
                            "relationId", relationId, "title", "  子表数据  ", "visible", 0))));
            List<?> saved = (List<?>) layoutService.getDetail("LAYTEST").get("relationLists");
            assertEquals(1, saved.size());
            Map<?, ?> item = (Map<?, ?>) saved.get(0);
            assertEquals(relationId, item.get("relationId"));
            assertEquals("子表数据", item.get("title"));
            assertEquals(false, item.get("visible"));

            layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                    "groups", List.of(Map.of("items", List.of())),
                    "relationLists", List.of(Map.of("relationId", relationId, "visible", true))));
            assertEquals(true, ((Map<?, ?>) ((List<?>) layoutService.getDetail("LAYTEST").get("relationLists")).get(0)).get("visible"));

            layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                    "groups", List.of(
                            Map.of("title", "基本信息", "items", List.of(), "relationLists", List.of()),
                            Map.of("title", "子表数据", "items", List.of(), "relationLists", List.of(
                                    Map.of("relationId", relationId, "title", "分组内子表", "visible", true))))));
            Map<?, ?> groupedDetail = layoutService.getDetail("LAYTEST");
            assertEquals(1, ((List<?>) groupedDetail.get("relationLists")).size());
            Map<?, ?> secondGroup = (Map<?, ?>) ((List<?>) groupedDetail.get("groups")).get(1);
            assertEquals("分组内子表", ((Map<?, ?>) ((List<?>) secondGroup.get("relationLists")).get(0)).get("title"));
            Map<String, Object> duplicateGroup = Map.of("items", List.of(),
                    "relationLists", List.of(Map.of("relationId", relationId)));
            assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                    "groups", List.of(duplicateGroup, duplicateGroup))));

            assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                    "groups", List.of(Map.of("items", List.of())),
                    "relationLists", List.of(
                            Map.of("relationId", relationId),
                            Map.of("relationId", relationId)))));
            assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                    "groups", List.of(Map.of("items", List.of())),
                    "relationLists", List.of(Map.of("relationId", "missing")))));
            assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                    "groups", List.of(Map.of("items", List.of())),
                    "relationLists", List.of(Map.of("relationId", relationId, "title", "x".repeat(51))))));
            assertThrows(BizException.class, () -> layoutService.saveDetail("LAYTEST", Map.of("columns", 2,
                    "groups", List.of(Map.of("items", List.of())),
                    "relationLists", Map.of("relationId", relationId))));
        } finally {
            relationService.delete("LAYRELATED", relationId);
            tableService.delete("LAYRELATED", true);
        }
    }
}