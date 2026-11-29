package com.datahub.metadata;

import com.datahub.common.BizException;
import com.datahub.engine.DynamicDataService;
import com.datahub.engine.TableRelationDataService;
import com.datahub.engine.dto.QueryRequest;
import com.datahub.layout.LayoutService;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.metadata.dto.TableDtos.CreateTableRequest;
import com.datahub.metadata.dto.TableDtos.FieldRequest;
import com.datahub.metadata.dto.TableDtos.FieldUpdateRequest;
import com.datahub.metadata.dto.TableDtos.RelationRequest;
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
class TableRelationTests {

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
    TableRelationService relationService;
    @Autowired
    TableRelationDataService relationDataService;
    @Autowired
    DynamicDataService dataService;
    @Autowired
    LayoutService layoutService;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void oneToOneIsSharedEditableAndProtected() {
        createTable("TRA", "name");
        createTable("TRB", "name");
        Map<String, Object> created = relationService.create("TRA",
                Map.of("targetTableCode", "TRB", "relationType", "ONE_TO_ONE"));
        String relationId = (String) created.get("id");
        assertEquals("TRA", created.get("ownerTableCode"));
        assertEquals("trb_id", created.get("ownerFieldCode"));

        List<Map<String, Object>> fromTarget = relationService.list("TRB");
        assertEquals(1, fromTarget.size());
        assertEquals(relationId, fromTarget.get(0).get("id"));
        assertEquals("INCOMING", fromTarget.get(0).get("direction"));
        assertEquals("OUTGOING", relationService.list("TRA").get(0).get("direction"));
        SysDataField managed = tableService.requireField(tableService.requireTable("TRA").id, "trb_id");
        assertEquals(0, managed.isUnique);
        assertEquals(0, managed.isRequired);
        assertThrows(BizException.class, () -> relationService.create("TRB",
                Map.of("targetTableCode", "TRA", "relationType", "ONE_TO_ONE")));

        String targetId = createRecord("TRB", Map.of("name", "B公司"));
        String sourceId = createRecord("TRA", Map.of("name", "A公司", "trb_id", targetId));
        String anotherSourceId = createRecord("TRA", Map.of("name", "另一条A", "trb_id", targetId));
        assertEquals(targetId, onlySection(relationDataService.detail("TRA", anotherSourceId)).get("relatedRecordId"));
        dataService.update("TRA", anotherSourceId, Map.of("trb_id", ""));
        String unlinkedId = createRecord("TRA", Map.of("name", "未关联"));

        Map<String, Object> emptySection = onlySection(relationDataService.detail("TRA", unlinkedId));
        assertEquals("ONE_TO_ONE", emptySection.get("kind"));
        assertEquals(true, emptySection.get("empty"));
        assertTrue(maps(emptySection.get("displayItems")).isEmpty(), "默认关联展示配置应为空");

        layoutService.saveDetail("TRA", "DEFAULT", Map.of("structure", List.of(
                basicComponent("basic", 2, List.of(
                        Map.of("kind", "RELATION_FIELD", "relationId", relationId,
                                "tableCode", "TRB", "fieldCode", "name", "label", "客户名称", "span", 1),
                        Map.of("kind", "RELATION_FIELD", "relationId", relationId,
                                "tableCode", "TRA", "fieldCode", "name", "label", "关联方名称", "span", 1))))));
        layoutService.saveDetail("TRB", "DEFAULT", Map.of("structure", List.of(
                basicComponent("basic", 2, List.of(
                        Map.of("kind", "RELATION_FIELD", "relationId", relationId,
                                "tableCode", "TRB", "fieldCode", "name", "label", "客户名称", "span", 1),
                        Map.of("kind", "RELATION_FIELD", "relationId", relationId,
                                "tableCode", "TRA", "fieldCode", "name", "label", "关联方名称", "span", 1))))));

        Map<String, Object> sourceSection = onlySection(relationDataService.detail("TRA", sourceId));
        Map<String, Object> targetSection = onlySection(relationDataService.detail("TRB", targetId));
        assertEquals(targetId, sourceSection.get("relatedRecordId"));
        assertEquals(sourceId, targetSection.get("relatedRecordId"));
        assertEquals("B公司", onlyItem(sourceSection, "TRB.name").get("value"));
        assertEquals("A公司", onlyItem(targetSection, "TRA.name").get("value"));
        assertEquals("客户名称", onlyItem(targetSection, "TRB.name").get("label"));
        assertEquals("关联方名称", onlyItem(sourceSection, "TRA.name").get("label"));

        FieldUpdateRequest fieldUpdate = new FieldUpdateRequest();
        fieldUpdate.fieldName = "直接改名";
        BizException updateDenied = assertThrows(BizException.class,
                () -> fieldService.update("TRA", "trb_id", fieldUpdate));
        assertEquals("403", updateDenied.getCode());
        BizException deleteDenied = assertThrows(BizException.class,
                () -> fieldService.delete("TRA", "trb_id", true));
        assertEquals("403", deleteDenied.getCode());

        assertFalse(detailFieldCodes("TRA").contains("trb_id"));
        layoutService.saveForm("TRA", "DEFAULT", Map.of("columns", 2,
                "items", List.of(Map.of("fieldCode", "trb_id", "span", 1, "visible", true))));
        layoutService.saveList("TRA", "DEFAULT", Map.of("items",
                List.of(Map.of("fieldCode", "trb_id", "visible", true))));
        assertEquals("trb_id", onlyMap(layoutService.getForm("TRA", "DEFAULT").get("items")).get("fieldCode"));
        assertTrue(maps(layoutService.getList("TRA", "DEFAULT").get("items")).stream()
                .anyMatch(item -> "trb_id".equals(item.get("fieldCode"))));
        assertTrue(maps(tableService.detail("TRA").get("fields")).stream()
                .anyMatch(item -> "trb_id".equals(
                                ((com.datahub.metadata.entity.SysDataField) item.get("field")).fieldCode)
                        && Boolean.TRUE.equals(item.get("tableRelationManaged"))));

        BizException tableDeleteDenied = assertThrows(BizException.class,
                () -> tableService.delete("TRA", true));
        assertEquals("409", tableDeleteDenied.getCode());
        assertTrue(tableDeleteDenied.getMessage().contains("表关联 TRA → TRB"));
        assertThrows(BizException.class, () -> relationService.delete("TRB", relationId));

        dataService.update("TRA", sourceId, Map.of("trb_id", ""));
        relationService.delete("TRB", relationId);
        assertTrue(relationService.list("TRA").isEmpty());
        assertTrue(relationService.list("TRB").isEmpty());
        assertEquals(0, columnCount("data_tra", "trb_id"));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_data_relation r JOIN sys_data_field f ON r.field_id=f.id WHERE f.field_code='trb_id'",
                Integer.class));
        tableService.delete("TRA", true);
        tableService.delete("TRB", true);
    }

    @Test
    void oneToManyRendersChildrenAndParentFromBothSides() {
        createTable("TRC", "name");
        createTable("TRD", "title");
        FieldRequest amount = new FieldRequest();
        amount.fieldName = "金额";
        amount.fieldCode = "amount";
        amount.fieldType = "NUMBER";
        fieldService.addField("TRD", amount);
        Map<String, Object> created = relationService.create("TRC",
                Map.of("targetTableCode", "TRD", "relationType", "ONE_TO_MANY"));
        String relationId = (String) created.get("id");
        assertEquals("TRD", created.get("ownerTableCode"));
        assertEquals("trc_id", created.get("ownerFieldCode"));
        assertEquals(0, tableService.requireField(tableService.requireTable("TRD").id, "trc_id").isUnique);
        assertEquals("INCOMING", relationService.list("TRD").get(0).get("direction"));

        String parentId = createRecord("TRC", Map.of("name", "主公司"));
        String emptyParentId = createRecord("TRC", Map.of("name", "无子公司"));
        String otherParentId = createRecord("TRC", Map.of("name", "其他公司"));
        String firstChildId = createRecord("TRD", Map.of("title", "合同一", "trc_id", parentId));
        String secondChildId = createRecord("TRD", Map.of("title", "合同二", "trc_id", parentId));
        String otherChildId = createRecord("TRD", Map.of("title", "其他公司合同", "trc_id", otherParentId));

        List<Map<String, Object>> childItems = List.of(
                Map.of("tableCode", "TRD", "fieldCode", "title", "label", "子表标题"),
                Map.of("tableCode", "TRC", "fieldCode", "name", "label", "所属公司"));
        layoutService.saveDetail("TRC", "DEFAULT", Map.of(
                "structure", List.of(
                        basicComponent("parent", 1, List.of(Map.of("kind", "RELATION_FIELD",
                                "relationId", relationId, "tableCode", "TRC", "fieldCode", "name", "span", 1))),
                        relationListNode(relationId, Map.of())),
                "relations", Map.of(relationId, Map.of("childItems", childItems))));
        assertEquals(2, maps(((Map<?, ?>) ((Map<?, ?>) layoutService.getDetail("TRC", "DEFAULT")
                .get("relations")).get(relationId)).get("childItems")).size());
        assertThrows(BizException.class, () -> layoutService.saveDetail("TRC", "DEFAULT", detailWithRelations(Map.of(relationId, Map.of(
                "childItems", List.of(Map.of("tableCode", "TRC", "fieldCode", "name")))))));

        Map<String, Object> childList = onlySection(relationDataService.detail("TRC", parentId));
        assertEquals("CHILD_LIST", childList.get("kind"));
        assertEquals(2L, ((Number) childList.get("total")).longValue());
        assertEquals(false, childList.get("truncated"));
        assertEquals("主公司", onlyItem(childList, "TRC.name").get("value"));
        List<Map<String, Object>> rows = maps(childList.get("rows"));
        assertEquals(2, rows.size());
        assertTrue(rows.stream().anyMatch(row -> firstChildId.equals(row.get("id"))
                && "合同一".equals(map(row.get("values")).get("TRD.title"))
                && "主公司".equals(map(row.get("values")).get("TRC.name"))));
        assertTrue(rows.stream().anyMatch(row -> secondChildId.equals(row.get("id"))
                && "合同二".equals(map(row.get("displays")).get("TRD.title"))));

        assertThrows(BizException.class, () -> layoutService.saveDetail("TRC", "DEFAULT", detailWithRelations(Map.of(relationId, Map.of(
                "childItems", List.of(Map.of("tableCode", "TRC", "fieldCode", "name")))))));
        layoutService.saveDetail("TRC", "DEFAULT", detailWithRelations(Map.of(relationId, Map.of(
                "childItems", List.of(Map.of(
                        "tableCode", "TRD", "fieldCode", "amount", "label", "业绩金额"))))));
        jdbc.update("UPDATE data_trd SET amount=88 WHERE id=?", firstChildId);
        Map<String, Object> configuredList = onlySection(relationDataService.detail("TRC", parentId));
        assertEquals(1, maps(configuredList.get("columns")).size());
        assertEquals("业绩金额", onlyMap(configuredList.get("columns")).get("label"));
        Map<String, Object> configuredRow = maps(configuredList.get("rows")).stream()
                .filter(row -> firstChildId.equals(row.get("id"))).findFirst().orElseThrow();
        assertEquals(88.0, ((Number) map(configuredRow.get("values")).get("TRD.amount")).doubleValue());

        layoutService.saveDetail("TRD", "DEFAULT", Map.of("structure", List.of(
                basicComponent("parent", 2, List.of(Map.of("kind", "RELATION_FIELD",
                        "relationId", relationId, "tableCode", "TRC", "fieldCode", "name", "span", 1))))));
        Map<String, Object> parent = onlySection(relationDataService.detail("TRD", firstChildId));
        assertEquals("PARENT", parent.get("kind"));
        assertEquals(parentId, parent.get("relatedRecordId"));
        assertEquals("主公司", onlyItem(parent, "TRC.name").get("value"));
        Map<String, Object> emptyList = onlySection(relationDataService.detail("TRC", emptyParentId));
        assertEquals("CHILD_LIST", emptyList.get("kind"));
        assertEquals(0L, ((Number) emptyList.get("total")).longValue());
        assertEquals(true, emptyList.get("empty"));

        assertThrows(BizException.class, () -> tableService.delete("TRC", true));
        assertThrows(BizException.class, () -> relationService.delete("TRD", relationId));
        dataService.update("TRD", firstChildId, Map.of("trc_id", ""));
        dataService.update("TRD", secondChildId, Map.of("trc_id", ""));
        dataService.update("TRD", otherChildId, Map.of("trc_id", ""));
        relationService.delete("TRD", relationId);
        assertTrue(relationService.list("TRC").isEmpty());
        assertEquals(0, columnCount("data_trd", "trc_id"));
    }

    @Test
    void oneToManyCanUseExistingRelationFieldAndKeepsItAfterDelete() {
        createTable("TPA", "name");
        createTable("TPB", "title");
        addRelationField("TPB", "category", "员工", "TPA", false);
        Map<String, Object> created = relationService.create("TPA", Map.of(
                "targetTableCode", "TPB", "relationType", "ONE_TO_MANY", "ownerFieldCode", "category"));
        String relationId = (String) created.get("id");
        assertEquals("TPB", created.get("ownerTableCode"));
        assertEquals("category", created.get("ownerFieldCode"));
        assertEquals(false, created.get("managedField"));
        assertEquals(0, columnCount("data_tpb", "tpa_id"));

        String parentId = createRecord("TPA", Map.of("name", "员工甲"));
        String firstChildId = createRecord("TPB", Map.of("title", "一月业绩", "category", parentId));
        createRecord("TPB", Map.of("title", "二月业绩", "category", parentId));
        layoutService.saveDetail("TPA", "DEFAULT", detailWithRelations(Map.of(relationId, Map.of(
                "childItems", List.of(Map.of(
                        "tableCode", "TPB", "fieldCode", "title", "label", "业绩名称"))))));
        Map<String, Object> section = onlySection(relationDataService.detail("TPA", parentId));
        assertEquals(2L, ((Number) section.get("total")).longValue());
        assertTrue(maps(section.get("rows")).stream().anyMatch(row -> firstChildId.equals(row.get("id"))
                && "一月业绩".equals(map(row.get("values")).get("TPB.title"))));

        relationService.delete("TPB", relationId);
        assertTrue(relationService.list("TPA").isEmpty());
        assertEquals(1, columnCount("data_tpb", "category"));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_data_relation r JOIN sys_data_field f ON f.id=r.field_id WHERE f.field_code='category'",
                Integer.class));
        tableService.delete("TPB", true);
        tableService.delete("TPA", true);
    }

    @Test
    void ownerFieldCanBeSwitchedWithoutDeletingAnExistingField() {
        createTable("TOA", "name");
        createTable("TOB", "name");
        Map<String, Object> created = relationService.create("TOA",
                Map.of("targetTableCode", "TOB", "relationType", "ONE_TO_ONE"));
        String relationId = (String) created.get("id");
        assertEquals("tob_id", created.get("ownerFieldCode"));
        addRelationField("TOA", "tob_ref", "关联公司", "TOB", true);

        Map<String, Object> updated = relationService.updateOwnerField("TOB", relationId,
                Map.of("ownerFieldCode", "tob_ref"));
        assertEquals("tob_ref", updated.get("ownerFieldCode"));
        assertEquals(false, updated.get("managedField"));
        assertEquals(0, columnCount("data_toa", "tob_id"));
        assertEquals(1, columnCount("data_toa", "tob_ref"));

        relationService.delete("TOB", relationId);
        assertEquals(1, columnCount("data_toa", "tob_ref"));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_data_relation r JOIN sys_data_field f ON f.id=r.field_id WHERE f.field_code='tob_ref'",
                Integer.class));
        tableService.delete("TOA", true);
        tableService.delete("TOB", true);
    }

    @Test
    void existingOwnerFieldMatchesRelationType() {
        createTable("TNA", "name");
        createTable("TNB", "name");
        addRelationField("TNA", "tnb_ref", "非唯一关联", "TNB", false);
        Map<String, Object> created = relationService.create("TNA", Map.of(
                "targetTableCode", "TNB", "relationType", "ONE_TO_ONE", "ownerFieldCode", "tnb_ref"));
        assertEquals("tnb_ref", created.get("ownerFieldCode"));
        assertEquals(0, columnCount("data_tna", "tnb_id"));

        addRelationField("TNA", "tnb_unique", "唯一关联", "TNB", true);
        assertThrows(BizException.class, () -> relationService.create("TNA", Map.of(
                "targetTableCode", "TNB", "relationType", "ONE_TO_MANY", "ownerFieldCode", "tnb_unique")));
        relationService.delete("TNA", (String) created.get("id"));
        assertTrue(relationService.list("TNA").isEmpty());
        assertEquals(1, columnCount("data_tna", "tnb_ref"));
        tableService.delete("TNA", true);
        tableService.delete("TNB", true);
    }

    @Test
    void unifiedRelationFieldsAreDerivedFromSelectedDetail() {
        createTable("TUA", "name");
        createTable("TUB", "title");
        Map<String, Object> created = relationService.create("TUA",
                Map.of("targetTableCode", "TUB", "relationType", "ONE_TO_ONE"));
        String relationId = (String) created.get("id");
        String targetId = createRecord("TUB", Map.of("title", "关联标题"));
        String sourceId = createRecord("TUA", Map.of("name", "主表名称", "tub_id", targetId));
        layoutService.createDetail("TUA", "compact", "精简详情");
        try {
            layoutService.saveDetail("TUA", "DEFAULT", Map.of(
                    "structure", List.of(basicComponent("basic", 3, List.of(
                            Map.of("kind", "RELATION_FIELD", "relationId", relationId,
                                    "tableCode", "TUB", "fieldCode", "title", "label", "合作标题", "span", 2),
                            Map.of("kind", "FIELD", "fieldCode", "name", "span", 1)))),
                    "relations", Map.of(relationId, Map.of("childItems", List.of()))));
            Map<String, Object> saved = layoutService.getDetail("TUA", "DEFAULT");
            Map<?, ?> relationConfig = (Map<?, ?>) ((Map<?, ?>) saved.get("relations")).get(relationId);
            assertEquals(1, maps(relationConfig.get("displayItems")).size());
            assertEquals("TUB.title", maps(relationConfig.get("displayItems")).get(0).get("key"));
            Map<String, Object> section = onlySection(relationDataService.detail("TUA", sourceId));
            assertEquals(1, maps(section.get("displayItems")).size());
            assertEquals("关联标题", onlyItem(section, "TUB.title").get("value"));
            assertEquals("合作标题", onlyItem(section, "TUB.title").get("label"));

            assertThrows(BizException.class, () -> layoutService.saveDetail("TUA", "DEFAULT", Map.of(
                    "structure", List.of(basicComponent("duplicate", 2, List.of(
                            Map.of("kind", "FIELD", "fieldCode", "name", "span", 1),
                            Map.of("kind", "RELATION_FIELD", "relationId", relationId,
                                    "tableCode", "TUA", "fieldCode", "name", "span", 1)))))));

            layoutService.saveDetail("TUA", "compact", Map.of("structure", List.of(
                    basicComponent("basic", 2, List.of(Map.of("kind", "FIELD", "fieldCode", "name"))))));
            assertTrue(maps(onlySection(relationDataService.detail("TUA", sourceId, "compact"))
                    .get("displayItems")).isEmpty());
        } finally {
            layoutService.deleteDetail("TUA", "compact");
            dataService.update("TUA", sourceId, Map.of("tub_id", ""));
            relationService.delete("TUB", relationId);
        }
        tableService.delete("TUA", true);
        tableService.delete("TUB", true);
    }

    @Test
    void relationListsScopeQueriesAndLockChildCreation() {
        createTable("RLA", "name");
        createTable("RLB", "title");
        Map<String, Object> created = relationService.create("RLA",
                Map.of("targetTableCode", "RLB", "relationType", "ONE_TO_MANY"));
        String relationId = (String) created.get("id");
        String parentId = createRecord("RLA", Map.of("name", "当前父表"));
        String otherParentId = createRecord("RLA", Map.of("name", "其他父表"));
        String childId = createRecord("RLB", Map.of("title", "当前子表", "rla_id", parentId));
        String otherChildId = createRecord("RLB", Map.of("title", "其他子表", "rla_id", otherParentId));
        String orphanId = createRecord("RLB", Map.of("title", "未关联子表"));
        layoutService.saveDetail("RLA", "DEFAULT", detailWithList(relationId, Map.of("title", "业绩明细")));
        layoutService.saveDetail("RLB", "DEFAULT", detailWithList(relationId, Map.of("title", "所属父表")));

        Map<String, Object> childSection = onlySection(relationDataService.detail("RLA", parentId));
        assertEquals("业绩明细", ((Map<?, ?>) childSection.get("listConfig")).get("title"));
        assertEquals("rla_id", ((Map<?, ?>) childSection.get("listFilter")).get("fieldCode"));
        assertEquals(parentId, ((Map<?, ?>) childSection.get("listFilter")).get("value"));
        assertNotNull(childSection.get("listLayout"));
        Map<String, Object> parentSection = onlySection(relationDataService.detail("RLB", childId));
        assertEquals("id", ((Map<?, ?>) parentSection.get("listFilter")).get("fieldCode"));
        assertEquals(parentId, ((Map<?, ?>) parentSection.get("listFilter")).get("value"));

        QueryRequest request = new QueryRequest();
        request.page = 1;
        request.size = 10;
        assertEquals(1, relationDataService.queryList("RLA", parentId, relationId, request).getTotal());
        QueryRequest malicious = new QueryRequest();
        malicious.page = 1;
        malicious.size = 10;
        QueryRequest.Condition escape = new QueryRequest.Condition();
        escape.fieldCode = "rla_id";
        escape.op = "EQ";
        escape.value = otherParentId;
        malicious.conditions = List.of(escape);
        assertEquals(0, relationDataService.queryList("RLA", parentId, relationId, malicious).getTotal());
        assertEquals(1, relationDataService.queryList("RLB", childId, relationId, request).getTotal());

        Map<String, Object> context = relationDataService.createContext("RLA", parentId, relationId);
        assertEquals(parentId, ((Map<?, ?>) context.get("initial")).get("rla_id"));
        assertEquals(List.of("rla_id"), context.get("lockedFields"));
        assertEquals("当前父表", ((Map<?, ?>) context.get("initialDisplay")).get("rla_id"));
        Map<String, Object> locked = relationDataService.createRelated("RLA", parentId, relationId,
                Map.of("title", "锁定关联", "rla_id", otherParentId));
        assertEquals(parentId, dataService.get("RLB", (String) locked.get("id")).get("rla_id"));

        Map<String, Object> parentContext = relationDataService.createContext("RLB", orphanId, relationId);
        assertEquals(true, parentContext.get("canCreate"));
        assertTrue(((Map<?, ?>) parentContext.get("initial")).isEmpty());
        Map<String, Object> newParent = relationDataService.createRelated("RLB", orphanId, relationId,
                Map.of("name", "新建父表", "rla_id", otherParentId));
        assertEquals(newParent.get("id"), dataService.get("RLB", orphanId).get("rla_id"));
        assertEquals(false, relationDataService.createContext("RLB", orphanId, relationId).get("canCreate"));

        dataService.update("RLB", childId, Map.of("rla_id", ""));
        dataService.update("RLB", otherChildId, Map.of("rla_id", ""));
        dataService.update("RLB", orphanId, Map.of("rla_id", ""));
        dataService.update("RLB", (String) locked.get("id"), Map.of("rla_id", ""));
        relationService.delete("RLB", relationId);
        tableService.delete("RLB", true);
        tableService.delete("RLA", true);
    }

    @Test
    void relationListUsesSelectedListDesignAtRuntime() {
        createTable("RLMA", "name");
        createTable("RLMB", "title");
        Map<String, Object> created = relationService.create("RLMA",
                Map.of("targetTableCode", "RLMB", "relationType", "ONE_TO_MANY"));
        String relationId = (String) created.get("id");
        String childId = null;
        try {
            layoutService.createList("RLMB", "compact", "精简列表", "DEFAULT");
            layoutService.saveList("RLMB", "compact", Map.of("pageSize", 10,
                    "items", List.of(Map.of("fieldCode", "title", "visible", true, "isQuery", true))));
            String parentId = createRecord("RLMA", Map.of("name", "当前父表"));
            childId = createRecord("RLMB", Map.of("title", "当前子表", "rlma_id", parentId));
            QueryRequest request = new QueryRequest();
            request.page = 1;
            request.size = 10;
            layoutService.saveDetail("RLMA", "DEFAULT", detailWithList(relationId, Map.of("listCode", "compact")));
            Map<String, Object> section = onlySection(relationDataService.detail("RLMA", parentId));
            Map<?, ?> listLayout = (Map<?, ?>) section.get("listLayout");
            assertEquals("compact", listLayout.get("listCode"));
            assertEquals(10, listLayout.get("pageSize"));
            List<?> columns = (List<?>) listLayout.get("items");
            assertEquals(1, columns.size());
            assertEquals("title", ((Map<?, ?>) columns.get(0)).get("fieldCode"));
            assertEquals(1, relationDataService.queryList("RLMA", parentId, relationId,
                    request).getTotal());
            assertEquals(childId, ((Map<?, ?>) relationDataService.queryList("RLMA", parentId, relationId,
                    request).getRecords().get(0)).get("id"));
        } finally {
            if (childId != null) dataService.update("RLMB", childId, Map.of("rlma_id", ""));
            relationService.delete("RLMB", relationId);
            tableService.delete("RLMA", true);
            tableService.delete("RLMB", true);
        }
    }

    @Test
    void oneToOneRelationListsSupportBothDirectionsAndPreventDuplicates() {
        createTable("RPA", "name");
        createTable("RPB", "name");
        Map<String, Object> created = relationService.create("RPA",
                Map.of("targetTableCode", "RPB", "relationType", "ONE_TO_ONE"));
        String relationId = (String) created.get("id");
        String emptySourceId = createRecord("RPA", Map.of("name", "未关联"));
        String targetId = createRecord("RPB", Map.of("name", "目标表"));
        String otherTargetId = createRecord("RPB", Map.of("name", "另一目标表"));
        String sourceId = createRecord("RPA", Map.of("name", "已关联", "rpb_id", targetId));
        layoutService.saveDetail("RPA", "DEFAULT", detailWithList(relationId, Map.of("title", "兄弟表")));
        layoutService.saveDetail("RPB", "DEFAULT", detailWithList(relationId, Map.of("title", "关联方")));

        Map<String, Object> outgoing = onlySection(relationDataService.detail("RPA", emptySourceId));
        assertEquals("id", ((Map<?, ?>) outgoing.get("listFilter")).get("fieldCode"));
        assertNull(((Map<?, ?>) outgoing.get("listFilter")).get("value"));
        QueryRequest request = new QueryRequest();
        request.page = 1;
        request.size = 10;
        assertEquals(0, relationDataService.queryList("RPA", emptySourceId, relationId, request).getTotal());
        Map<String, Object> outgoingContext = relationDataService.createContext("RPA", emptySourceId, relationId);
        assertEquals(true, outgoingContext.get("canCreate"));
        assertTrue(((Map<?, ?>) outgoingContext.get("initial")).isEmpty());
        Map<String, Object> newTarget = relationDataService.createRelated("RPA", emptySourceId, relationId,
                Map.of("name", "新建兄弟表", "rpb_id", targetId));
        assertEquals(newTarget.get("id"), dataService.get("RPA", emptySourceId).get("rpb_id"));
        assertEquals(false, relationDataService.createContext("RPA", emptySourceId, relationId).get("canCreate"));
        assertThrows(BizException.class, () -> relationDataService.createRelated("RPA", emptySourceId, relationId,
                Map.of("name", "重复新增")));

        Map<String, Object> incoming = onlySection(relationDataService.detail("RPB", targetId));
        assertEquals("rpb_id", ((Map<?, ?>) incoming.get("listFilter")).get("fieldCode"));
        assertEquals(targetId, ((Map<?, ?>) incoming.get("listFilter")).get("value"));
        assertEquals(1, relationDataService.queryList("RPB", targetId, relationId, request).getTotal());
        QueryRequest malicious = new QueryRequest();
        malicious.page = 1;
        malicious.size = 10;
        QueryRequest.Condition escape = new QueryRequest.Condition();
        escape.fieldCode = "rpb_id";
        escape.op = "EQ";
        escape.value = otherTargetId;
        malicious.conditions = List.of(escape);
        assertEquals(0, relationDataService.queryList("RPB", targetId, relationId, malicious).getTotal());
        assertEquals(1, relationDataService.queryList("RPA", sourceId, relationId, request).getTotal());

        Map<String, Object> incomingContext = relationDataService.createContext("RPB", otherTargetId, relationId);
        assertEquals(otherTargetId, ((Map<?, ?>) incomingContext.get("initial")).get("rpb_id"));
        assertEquals(List.of("rpb_id"), incomingContext.get("lockedFields"));
        assertEquals("另一目标表", ((Map<?, ?>) incomingContext.get("initialDisplay")).get("rpb_id"));
        Map<String, Object> newSource = relationDataService.createRelated("RPB", otherTargetId, relationId,
                Map.of("name", "新建关联方", "rpb_id", targetId));
        assertEquals(otherTargetId, dataService.get("RPA", (String) newSource.get("id")).get("rpb_id"));
        assertEquals(false, relationDataService.createContext("RPB", otherTargetId, relationId).get("canCreate"));

        dataService.update("RPA", emptySourceId, Map.of("rpb_id", ""));
        dataService.update("RPA", sourceId, Map.of("rpb_id", ""));
        dataService.update("RPA", (String) newSource.get("id"), Map.of("rpb_id", ""));
        relationService.delete("RPB", relationId);
        tableService.delete("RPB", true);
        tableService.delete("RPA", true);
    }

    @Test
    void oneToManyCanMatchRequiredUniqueNameAndLockItsValue() {
        createTable("NPA", "name");
        createTable("NPB", "title");
        makeRequiredUnique("NPA", "name");
        addRequiredUniqueField("NPA", "code", "编号");
        Map<String, Object> created = relationService.create("NPA", Map.of(
                "targetTableCode", "NPB", "relationType", "ONE_TO_MANY", "targetFieldCode", "name"));
        String relationId = (String) created.get("id");
        assertEquals("name", created.get("targetFieldCode"));
        assertEquals("NPA", created.get("relatedTableCode"));

        Map<String, Object> switched = relationService.updateOwnerField("NPB", relationId,
                Map.of("ownerFieldCode", "npa_id", "targetFieldCode", "code"));
        assertEquals("code", switched.get("targetFieldCode"));
        assertEquals(true, switched.get("managedField"));
        relationService.updateOwnerField("NPB", relationId,
                Map.of("ownerFieldCode", "npa_id", "targetFieldCode", "name"));

        String parentId = createRecord("NPA", Map.of("name", "员工甲", "code", "E001"));
        String otherParentId = createRecord("NPA", Map.of("name", "员工乙", "code", "E002"));
        String childId = createRecord("NPB", Map.of("title", "一月业绩", "npa_id", "员工甲"));
        createRecord("NPB", Map.of("title", "其他业绩", "npa_id", "员工乙"));
        assertThrows(BizException.class, () -> dataService.create("NPB",
                Map.of("title", "错误关联", "npa_id", parentId)));
        assertEquals("员工甲", map(dataService.get("NPB", childId).get("_display")).get("npa_id"));
        assertTrue(dataService.relationOptions("NPB", "npa_id", "员工", 20, null).stream()
                .anyMatch(option -> "员工甲".equals(option.get("id"))));

        layoutService.saveDetail("NPA", "DEFAULT", detailWithList(relationId, Map.of("title", "业绩明细")));
        layoutService.saveDetail("NPB", "DEFAULT", detailWithList(relationId, Map.of("title", "所属员工")));
        Map<String, Object> section = onlySection(relationDataService.detail("NPA", parentId));
        assertEquals("npa_id", map(section.get("listFilter")).get("fieldCode"));
        assertEquals("员工甲", map(section.get("listFilter")).get("value"));
        QueryRequest request = new QueryRequest();
        request.page = 1;
        request.size = 10;
        assertEquals(1, relationDataService.queryList("NPA", parentId, relationId, request).getTotal());
        Map<String, Object> parentSection = onlySection(relationDataService.detail("NPB", childId));
        assertEquals("name", map(parentSection.get("listFilter")).get("fieldCode"));
        assertEquals("员工甲", map(parentSection.get("listFilter")).get("value"));
        assertEquals(parentId, parentSection.get("relatedRecordId"));

        Map<String, Object> context = relationDataService.createContext("NPA", parentId, relationId);
        assertEquals("员工甲", map(context.get("initial")).get("npa_id"));
        assertEquals("员工甲", map(context.get("initialDisplay")).get("npa_id"));
        Map<String, Object> locked = relationDataService.createRelated("NPA", parentId, relationId,
                Map.of("title", "锁定业绩", "npa_id", "员工乙"));
        assertEquals("员工甲", dataService.get("NPB", (String) locked.get("id")).get("npa_id"));
        assertThrows(BizException.class, () -> dataService.delete("NPA", parentId));

        jdbc.update("UPDATE data_npb SET npa_id=NULL");
        relationService.delete("NPB", relationId);
        tableService.delete("NPB", true);
        tableService.delete("NPA", true);
    }

    @Test
    void oneToOneCanMatchRequiredUniqueNameInBothDirections() {
        createTable("OPA", "name");
        createTable("OPB", "name");
        makeRequiredUnique("OPB", "name");
        Map<String, Object> created = relationService.create("OPA", Map.of(
                "targetTableCode", "OPB", "relationType", "ONE_TO_ONE", "targetFieldCode", "name"));
        String relationId = (String) created.get("id");
        String targetId = createRecord("OPB", Map.of("name", "公司乙"));
        String sourceId = createRecord("OPA", Map.of("name", "公司甲", "opb_id", "公司乙"));
        assertEquals("公司乙", map(dataService.get("OPA", sourceId).get("_display")).get("opb_id"));

        layoutService.saveDetail("OPA", "DEFAULT", detailWithList(relationId, Map.of("title", "兄弟表")));
        layoutService.saveDetail("OPB", "DEFAULT", detailWithList(relationId, Map.of("title", "关联方")));
        Map<String, Object> outgoing = onlySection(relationDataService.detail("OPA", sourceId));
        assertEquals("name", map(outgoing.get("listFilter")).get("fieldCode"));
        assertEquals("公司乙", map(outgoing.get("listFilter")).get("value"));
        assertEquals(targetId, outgoing.get("relatedRecordId"));
        Map<String, Object> incoming = onlySection(relationDataService.detail("OPB", targetId));
        assertEquals("opb_id", map(incoming.get("listFilter")).get("fieldCode"));
        assertEquals("公司乙", map(incoming.get("listFilter")).get("value"));
        assertEquals(sourceId, incoming.get("relatedRecordId"));

        String emptySourceId = createRecord("OPA", Map.of("name", "未关联公司"));
        Map<String, Object> createdTarget = relationDataService.createRelated("OPA", emptySourceId, relationId,
                Map.of("name", "新公司"));
        assertEquals("新公司", dataService.get("OPA", emptySourceId).get("opb_id"));
        assertEquals(createdTarget.get("id"), onlySection(relationDataService.detail("OPA", emptySourceId)).get("relatedRecordId"));

        String otherTargetId = createRecord("OPB", Map.of("name", "公司丙"));
        Map<String, Object> context = relationDataService.createContext("OPB", otherTargetId, relationId);
        assertEquals("公司丙", map(context.get("initial")).get("opb_id"));
        Map<String, Object> createdSource = relationDataService.createRelated("OPB", otherTargetId, relationId,
                Map.of("name", "公司丁", "opb_id", "公司乙"));
        assertEquals("公司丙", dataService.get("OPA", (String) createdSource.get("id")).get("opb_id"));

        jdbc.update("UPDATE data_opa SET opb_id=NULL");
        relationService.delete("OPB", relationId);
        tableService.delete("OPA", true);
        tableService.delete("OPB", true);
    }

    @Test
    void relationOptionsUseConfiguredValueFieldAndRejectUnavailableFields() {
        createTable("ROA", "name");
        addRequiredUniqueField("ROA", "code", "编号");
        createTable("ROB", "title");
        FieldRequest relationField = new FieldRequest();
        relationField.fieldName = "关联员工";
        relationField.fieldCode = "roa_id";
        relationField.fieldType = "RELATION";
        RelationRequest relation = new RelationRequest();
        relation.targetTableCode = "ROA";
        relation.targetFieldCode = "id";
        relation.displayFieldCodes = List.of("name");
        relation.searchFieldCodes = List.of("name");
        relationField.relation = relation;
        fieldService.addField("ROB", relationField);
        try {
            createRecord("ROA", Map.of("name", "员工甲", "code", "E001"));
            createRecord("ROA", Map.of("name", "员工乙", "code", "E002"));

            List<Map<String, Object>> byCode = dataService.relationOptions("ROB", "roa_id", "E001", 20, "code");
            assertEquals(1, byCode.size());
            assertEquals("E001", byCode.get(0).get("id"));
            assertEquals("员工甲", byCode.get(0).get("display"));
            assertEquals(2, dataService.relationOptions("ROB", "roa_id", "员工", 20, "code").size());
            assertEquals(2, dataService.relationOptions("ROB", "roa_id", null, 20, null).size());
            assertTrue(dataService.relationOptions("ROB", "roa_id", "员工", 20, null).stream()
                    .noneMatch(option -> "E001".equals(option.get("id"))));

            assertThrows(BizException.class,
                    () -> dataService.relationOptions("ROB", "roa_id", null, 20, "missing"));
            assertThrows(BizException.class,
                    () -> dataService.relationOptions("ROB", "roa_id", null, 20, "is_deleted"));
            FieldUpdateRequest disable = new FieldUpdateRequest();
            disable.status = 0;
            fieldService.update("ROA", "code", disable);
            assertThrows(BizException.class,
                    () -> dataService.relationOptions("ROB", "roa_id", null, 20, "code"));
        } finally {
            tableService.delete("ROB", true);
            tableService.delete("ROA", true);
        }
    }

    @Test
    void invalidRelationRequestsDoNotCreateMetadata() {
        createTable("TRE", "name");
        assertThrows(BizException.class, () -> relationService.create("TRE",
                Map.of("targetTableCode", "TRE", "relationType", "ONE_TO_ONE")));
        assertThrows(BizException.class, () -> relationService.create("TRE",
                Map.of("targetTableCode", "TRE", "relationType", "INVALID")));
        assertTrue(relationService.list("TRE").isEmpty());
        assertEquals(0, columnCount("data_tre", "tre_id"));
        createTable("TRF", "name");
        assertThrows(BizException.class, () -> relationService.create("TRE", Map.of(
                "targetTableCode", "TRF", "relationType", "ONE_TO_MANY", "targetFieldCode", "name")));
        assertTrue(relationService.list("TRE").isEmpty());
        assertEquals(0, columnCount("data_trf", "tre_id"));
        tableService.delete("TRF", true);
        tableService.delete("TRE", true);
    }

    private void createTable(String code, String... fieldCodes) {
        CreateTableRequest request = new CreateTableRequest();
        request.tableName = "表关联测试" + code;
        request.tableCode = code;
        request.fields = java.util.Arrays.stream(fieldCodes).map(fieldCode -> {
            FieldRequest field = new FieldRequest();
            field.fieldName = code + "." + fieldCode;
            field.fieldCode = fieldCode;
            field.fieldType = "TEXT";
            return field;
        }).toList();
        tableService.create(request);
    }

    private void makeRequiredUnique(String tableCode, String fieldCode) {
        FieldUpdateRequest request = new FieldUpdateRequest();
        request.required = true;
        request.unique = true;
        request.confirm = true;
        fieldService.update(tableCode, fieldCode, request);
    }

    private void addRequiredUniqueField(String tableCode, String fieldCode, String fieldName) {
        FieldRequest field = new FieldRequest();
        field.fieldName = fieldName;
        field.fieldCode = fieldCode;
        field.fieldType = "TEXT";
        field.required = true;
        field.unique = true;
        fieldService.addField(tableCode, field);
    }

    private void addRelationField(String tableCode, String fieldCode, String fieldName,
                                  String targetTableCode, boolean unique) {
        FieldRequest field = new FieldRequest();
        field.fieldName = fieldName;
        field.fieldCode = fieldCode;
        field.fieldType = "RELATION";
        field.unique = unique;
        RelationRequest relation = new RelationRequest();
        relation.targetTableCode = targetTableCode;
        relation.targetFieldCode = "id";
        relation.displayFieldCodes = List.of("id");
        field.relation = relation;
        fieldService.addField(tableCode, field);
    }

    private String createRecord(String tableCode, Map<String, Object> values) {
        return (String) dataService.create(tableCode, values).get("id");
    }

    private Map<String, Object> onlySection(Map<String, Object> detail) {
        List<Map<String, Object>> sections = maps(detail.get("sections"));
        assertEquals(1, sections.size());
        return sections.get(0);
    }

    private Map<String, Object> onlyItem(Map<String, Object> section, String key) {
        return maps(section.get("displayItems")).stream()
                .filter(item -> key.equals(item.get("key")))
                .findFirst().orElseThrow(() -> new AssertionError("缺少展示字段: " + key));
    }

    private Map<String, Object> onlyMap(Object value) {
        return map(((List<?>) value).get(0));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> maps(Object value) {
        return (List<Map<String, Object>>) value;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    private Map<String, Object> detailWithList(String relationId, Map<String, Object> config) {
        return Map.of("structure", List.of(relationListNode(relationId, config)));
    }

    private Map<String, Object> relationListNode(String relationId, Map<String, Object> config) {
        Map<String, Object> node = new java.util.LinkedHashMap<>();
        node.put("id", "related");
        node.put("type", "RELATION_LIST");
        node.put("relationId", relationId);
        node.putAll(config);
        return node;
    }

    private Map<String, Object> detailWithRelations(Map<String, Object> relations) {
        List<Map<String, Object>> nodes = relations.keySet().stream()
                .map(relationId -> relationListNode(relationId, Map.of())).toList();
        return Map.of("structure", nodes, "relations", relations);
    }

    private Map<String, Object> basicComponent(String id, int columns, List<Map<String, Object>> items) {
        return Map.of("id", id, "type", "BASIC_DATA", "columns", columns, "items", items);
    }

    private List<String> detailFieldCodes(String tableCode) {
        List<?> structure = (List<?>) layoutService.getDetail(tableCode, "DEFAULT").get("structure");
        if (structure.isEmpty()) return List.of();
        Map<?, ?> basic = (Map<?, ?>) structure.get(0);
        return ((List<?>) basic.get("items")).stream()
                .map(item -> ((Map<?, ?>) item).get("fieldCode").toString()).toList();
    }

    private int columnCount(String tableName, String fieldCode) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM pragma_table_info(?) WHERE name=?", Integer.class, tableName, fieldCode);
        return count == null ? 0 : count;
    }
}
