package com.datahub.engine;

import com.datahub.common.BizException;
import com.datahub.common.PageResult;
import com.datahub.dictionary.DictionaryService;
import com.datahub.engine.dto.QueryRequest;
import com.datahub.metadata.DataFieldService;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.TableRelationService;
import com.datahub.metadata.dto.TableDtos.*;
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
class DynamicEngineTests {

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
    DynamicDataService dataService;
    @Autowired
    DictionaryService dictionaryService;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setup() {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM sys_data_table WHERE table_code='CUSTOMER'", Integer.class) > 0) {
            return;
        }
        dictionaryService.create("是否", "YESNO", null);
        dictionaryService.addItem("YESNO", "是", "1", null);
        dictionaryService.addItem("YESNO", "否", "0", null);

        CreateTableRequest customer = new CreateTableRequest();
        customer.tableName = "客户信息";
        customer.tableCode = "CUSTOMER";
        FieldRequest code = new FieldRequest();
        code.fieldName = "客户编码";
        code.fieldCode = "customer_code";
        code.fieldType = "TEXT";
        code.required = true;
        code.unique = true;
        FieldRequest name = new FieldRequest();
        name.fieldName = "客户名称";
        name.fieldCode = "customer_name";
        name.fieldType = "TEXT";
        name.required = true;
        FieldRequest active = new FieldRequest();
        active.fieldName = "是否有效";
        active.fieldCode = "is_active";
        active.fieldType = "ENUM";
        active.config = Map.of("dictCode", "YESNO");
        customer.fields = List.of(code, name, active);
        tableService.create(customer);

        CreateTableRequest contract = new CreateTableRequest();
        contract.tableName = "合同";
        contract.tableCode = "CONTRACT";
        FieldRequest no = new FieldRequest();
        no.fieldName = "合同编号";
        no.fieldCode = "contract_no";
        no.fieldType = "SERIAL";
        SerialRequest sr = new SerialRequest();
        sr.prefix = "HT";
        sr.dateFormat = "yyyyMMdd";
        sr.seqDigits = 4;
        sr.resetRule = "DAILY";
        no.serial = sr;
        FieldRequest cust = new FieldRequest();
        cust.fieldName = "客户";
        cust.fieldCode = "customer_id";
        cust.fieldType = "RELATION";
        RelationRequest rr = new RelationRequest();
        rr.targetTableCode = "CUSTOMER";
        rr.displayFieldCodes = List.of("customer_name", "customer_code");
        rr.onDelete = "RESTRICT";
        cust.relation = rr;
        FieldRequest amount = new FieldRequest();
        amount.fieldName = "金额";
        amount.fieldCode = "amount";
        amount.fieldType = "NUMBER";
        amount.config = Map.of("scale", 2, "allowNegative", false, "min", 0);
        FieldRequest date = new FieldRequest();
        date.fieldName = "签订日期";
        date.fieldCode = "sign_date";
        date.fieldType = "DATE";
        contract.fields = List.of(no, cust, amount, date);
        tableService.create(contract);
    }

    private String createCustomer(String code, String name) {
        return (String) dataService.create("CUSTOMER",
                Map.of("customer_code", code, "customer_name", name, "is_active", "1")).get("id");
    }

    private void createSerialTable(String code) {
        CreateTableRequest req = new CreateTableRequest();
        req.tableName = "序列删除测试" + code;
        req.tableCode = code;
        FieldRequest serial = new FieldRequest();
        serial.fieldName = "单号";
        serial.fieldCode = "serial_no";
        serial.fieldType = "SERIAL";
        SerialRequest rule = new SerialRequest();
        rule.prefix = "SER";
        rule.seqDigits = 4;
        rule.resetRule = "DAILY";
        serial.serial = rule;
        req.fields = List.of(serial);
        tableService.create(req);
    }

    private String serialRuleId(String code) {
        return jdbc.queryForObject("SELECT r.id FROM sys_serial_rule r " +
                "JOIN sys_data_field f ON r.field_id=f.id " +
                "JOIN sys_data_table t ON f.table_id=t.id " +
                "WHERE t.table_code=? AND f.field_code='serial_no'", String.class, code);
    }

    @Test
    void crudAndValidation() {
        String id = createCustomer("C001", "A公司");
        assertNotNull(id);
        Map<String, Object> record = dataService.get("CUSTOMER", id);
        assertEquals("A公司", record.get("customer_name"));
        assertNotNull(record.get("create_time"));

        assertThrows(BizException.class, () -> createCustomer("C001", "重复编码"));
        assertThrows(BizException.class, () -> dataService.create("CUSTOMER", Map.of("customer_name", "缺编码")));

        dataService.update("CUSTOMER", id, Map.of("customer_name", "A公司改名"));
        assertEquals("A公司改名", dataService.get("CUSTOMER", id).get("customer_name"));

        assertThrows(BizException.class, () -> dataService.create("CUSTOMER",
                Map.of("customer_code", "C002", "customer_name", "X", "is_active", "9")));
    }

    @Test
    void serialGeneration() {
        CreateTableRequest ord = new CreateTableRequest();
        ord.tableName = "单号测试";
        ord.tableCode = "ORDTEST";
        FieldRequest no = new FieldRequest();
        no.fieldName = "单号";
        no.fieldCode = "ord_no";
        no.fieldType = "SERIAL";
        SerialRequest sr = new SerialRequest();
        sr.prefix = "ORD";
        sr.dateFormat = "yyyyMMdd";
        sr.seqDigits = 4;
        sr.resetRule = "DAILY";
        no.serial = sr;
        ord.fields = List.of(no);
        tableService.create(ord);

        Map<String, Object> r1 = dataService.create("ORDTEST", Map.of());
        Map<String, Object> r2 = dataService.create("ORDTEST", Map.of());
        String no1 = (String) dataService.get("ORDTEST", (String) r1.get("id")).get("ord_no");
        String no2 = (String) dataService.get("ORDTEST", (String) r2.get("id")).get("ord_no");
        assertTrue(no1.startsWith("ORD"), "单号应带前缀: " + no1);
        assertTrue(no1.endsWith("0001"), "首条流水应为0001: " + no1);
        assertTrue(no2.endsWith("0002"), "次条流水应为0002: " + no2);
        assertNotEquals(no1, no2);
    }

    @Test
    void serialRuleLifecycleClearsCounters() {
        createSerialTable("SERFIELD");
        dataService.create("SERFIELD", Map.of());
        String oldRuleId = serialRuleId("SERFIELD");
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM sys_serial_counter WHERE rule_id=?", Integer.class, oldRuleId) > 0);

        SerialRequest replacement = new SerialRequest();
        replacement.prefix = "NEW";
        replacement.seqDigits = 4;
        replacement.resetRule = "DAILY";
        FieldUpdateRequest update = new FieldUpdateRequest();
        update.fieldType = "SERIAL";
        update.serial = replacement;
        update.confirm = true;
        fieldService.update("SERFIELD", "serial_no", update);
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM sys_serial_counter WHERE rule_id=?", Integer.class, oldRuleId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM sys_serial_rule WHERE id=?", Integer.class, oldRuleId));

        dataService.create("SERFIELD", Map.of());
        String newRuleId = serialRuleId("SERFIELD");
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM sys_serial_counter WHERE rule_id=?", Integer.class, newRuleId) > 0);
        fieldService.delete("SERFIELD", "serial_no", true);
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM sys_serial_counter WHERE rule_id=?", Integer.class, newRuleId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM sys_serial_rule WHERE id=?", Integer.class, newRuleId));
    }

    @Test
    void deleteTableWithSerialCounter() {
        createSerialTable("SERTABLE");
        dataService.create("SERTABLE", Map.of());
        String ruleId = serialRuleId("SERTABLE");
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM sys_serial_counter WHERE rule_id=?", Integer.class, ruleId) > 0);

        tableService.delete("SERTABLE", true);

        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM sys_serial_counter WHERE rule_id=?", Integer.class, ruleId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM sys_serial_rule WHERE id=?", Integer.class, ruleId));
    }

    @Test
    void relationDisplayAndRestrict() {
        String cid = createCustomer("R001", "关联客户");
        Map<String, Object> created = dataService.create("CONTRACT",
                Map.of("customer_id", cid, "amount", 10, "sign_date", "2025-01-01"));
        String contractId = (String) created.get("id");
        Map<String, Object> record = dataService.get("CONTRACT", contractId);
        assertEquals(cid, record.get("customer_id"));
        @SuppressWarnings("unchecked")
        Map<String, Object> display = (Map<String, Object>) record.get("_display");
        assertEquals("关联客户 / R001", display.get("customer_id"));

        BizException ex = assertThrows(BizException.class, () -> dataService.delete("CUSTOMER", cid));
        assertEquals("409", ex.getCode());

        dataService.delete("CONTRACT", contractId);
        dataService.delete("CUSTOMER", cid);
        assertThrows(BizException.class, () -> dataService.get("CUSTOMER", cid));
    }

    @Test
    void queryOperatorsAndPaging() {
        String cid = createCustomer("Q001", "查询客户");
        for (int i = 1; i <= 5; i++) {
            dataService.create("CONTRACT", Map.of(
                    "customer_id", cid, "amount", i * 100, "sign_date", "2024-0" + i + "-10"));
        }
        QueryRequest req = new QueryRequest();
        QueryRequest.Condition c = new QueryRequest.Condition();
        c.fieldCode = "amount";
        c.op = "GE";
        c.value = 300;
        req.conditions = List.of(c);
        req.page = 1;
        req.size = 2;
        PageResult<Map<String, Object>> page = dataService.query("CONTRACT", req);
        assertEquals(3, page.getTotal());
        assertEquals(2, page.getRecords().size());

        QueryRequest between = new QueryRequest();
        QueryRequest.Condition b = new QueryRequest.Condition();
        b.fieldCode = "sign_date";
        b.op = "BETWEEN";
        b.value = List.of("2024-02-01", "2024-04-30");
        between.conditions = List.of(b);
        assertEquals(3, dataService.query("CONTRACT", between).getTotal());

        QueryRequest bad = new QueryRequest();
        QueryRequest.Condition bc = new QueryRequest.Condition();
        bc.fieldCode = "customer_id";
        bc.op = "GT";
        bc.value = "x";
        bad.conditions = List.of(bc);
        assertThrows(BizException.class, () -> dataService.query("CONTRACT", bad));
    }

    @Test
    void relationSearchUsesSelectedTargetField() {
        String matching = createCustomer("RS001", "搜索客户");
        String byCodeMatch = createCustomer("RS002", "其他客户");
        dataService.create("CONTRACT", Map.of("customer_id", matching, "amount", 10, "sign_date", "2024-01-01"));
        dataService.create("CONTRACT", Map.of("customer_id", byCodeMatch, "amount", 20, "sign_date", "2024-01-02"));
        dataService.create("CONTRACT", Map.of("customer_id", createCustomer("RS003", "另一客户"),
                "amount", 30, "sign_date", "2024-01-03"));

        QueryRequest byName = new QueryRequest();
        QueryRequest.Condition name = new QueryRequest.Condition();
        name.fieldCode = "customer_id";
        name.op = "LIKE";
        name.value = "搜索";
        name.relationFieldCode = "customer_name";
        byName.conditions = List.of(name);
        assertEquals(1, dataService.query("CONTRACT", byName).getTotal());

        QueryRequest byCode = new QueryRequest();
        QueryRequest.Condition code = new QueryRequest.Condition();
        code.fieldCode = "customer_id";
        code.op = "EQ";
        code.value = "RS002";
        code.relationFieldCode = "customer_code";
        byCode.conditions = List.of(code);
        assertEquals(1, dataService.query("CONTRACT", byCode).getTotal());

        QueryRequest invalidSource = new QueryRequest();
        QueryRequest.Condition invalid = new QueryRequest.Condition();
        invalid.fieldCode = "amount";
        invalid.op = "EQ";
        invalid.value = 10;
        invalid.relationFieldCode = "customer_name";
        invalidSource.conditions = List.of(invalid);
        assertThrows(BizException.class, () -> dataService.query("CONTRACT", invalidSource));

        QueryRequest invalidOperator = new QueryRequest();
        QueryRequest.Condition invalidOp = new QueryRequest.Condition();
        invalidOp.fieldCode = "customer_id";
        invalidOp.op = "GT";
        invalidOp.value = "RS001";
        invalidOp.relationFieldCode = "customer_code";
        invalidOperator.conditions = List.of(invalidOp);
        assertThrows(BizException.class, () -> dataService.query("CONTRACT", invalidOperator));

        QueryRequest invalidTarget = new QueryRequest();
        QueryRequest.Condition missing = new QueryRequest.Condition();
        missing.fieldCode = "customer_id";
        missing.op = "EQ";
        missing.value = matching;
        missing.relationFieldCode = "missing";
        invalidTarget.conditions = List.of(missing);
        assertThrows(BizException.class, () -> dataService.query("CONTRACT", invalidTarget));
    }

    @Test
    void recycleBinRestoreWithUniqueCheck() {
        String id = createCustomer("RB01", "回收站客户");
        dataService.delete("CUSTOMER", id);
        PageResult<Map<String, Object>> recycle = dataService.recycleList("CUSTOMER", 1, 100);
        assertTrue(recycle.getRecords().stream().anyMatch(r -> id.equals(r.get("id"))));

        createCustomer("RB01", "占用编码");
        assertThrows(BizException.class, () -> dataService.restore("CUSTOMER", id));
    }

    @Test
    void relationTargetMustBeRequiredAndUnique() {
        CreateTableRequest tgt = new CreateTableRequest();
        tgt.tableName = "可空唯一目标";
        tgt.tableCode = "NULLUNQ";
        FieldRequest code = new FieldRequest();
        code.fieldName = "编码";
        code.fieldCode = "code";
        code.fieldType = "TEXT";
        code.unique = true;
        tgt.fields = List.of(code);
        tableService.create(tgt);

        CreateTableRequest src = new CreateTableRequest();
        src.tableName = "引用源";
        src.tableCode = "REFSRC";
        FieldRequest rel = new FieldRequest();
        rel.fieldName = "引用";
        rel.fieldCode = "ref_id";
        rel.fieldType = "RELATION";
        RelationRequest rr = new RelationRequest();
        rr.targetTableCode = "NULLUNQ";
        rr.targetFieldCode = "code";
        rel.relation = rr;
        src.fields = List.of(rel);
        assertThrows(BizException.class, () -> tableService.create(src));
    }

    @Test
    void batchCreatePartialSuccess() {
        List<Map<String, Object>> rows = List.of(
                Map.of("customer_code", "B001", "customer_name", "批量一"),
                Map.of("customer_code", "B002"),
                Map.of("customer_code", "B003", "customer_name", "批量三"));
        Map<String, Object> res = dataService.batchCreate("CUSTOMER", rows);
        assertEquals(3, res.get("total"));
        assertEquals(2, res.get("success"));
        assertEquals(1, res.get("failed"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> errors = (List<Map<String, Object>>) res.get("errors");
        assertEquals(2, errors.get(0).get("row"));
    }

    @Test
    void dateDefaultsResolveToNow() {
        CreateTableRequest req = new CreateTableRequest();
        req.tableName = "日期默认";
        req.tableCode = "DTDEF";
        FieldRequest d = new FieldRequest();
        d.fieldName = "日期";
        d.fieldCode = "d";
        d.fieldType = "DATE";
        d.defaultValue = "TODAY";
        FieldRequest dt = new FieldRequest();
        dt.fieldName = "日期时间";
        dt.fieldCode = "dt";
        dt.fieldType = "DATETIME";
        dt.defaultValue = "NOW";
        req.fields = List.of(d, dt);
        tableService.create(req);

        String id = (String) dataService.create("DTDEF", Map.of()).get("id");
        Map<String, Object> record = dataService.get("DTDEF", id);
        String today = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));
        assertEquals(today, record.get("d"));
        assertTrue(((String) record.get("dt")).startsWith(today + " "));
    }

    @Test
    void numberPrecisionValidation() {
        String cid = createCustomer("N001", "数值客户");
        assertThrows(BizException.class, () -> dataService.create("CONTRACT",
                Map.of("customer_id", cid, "amount", 1.234, "sign_date", "2024-01-01")));
        assertThrows(BizException.class, () -> dataService.create("CONTRACT",
                Map.of("customer_id", cid, "amount", -5, "sign_date", "2024-01-01")));
        assertThrows(BizException.class, () -> dataService.create("CONTRACT",
                Map.of("customer_id", cid, "amount", "abc", "sign_date", "2024-01-01")));
    }

    @Test
    void oneToOneRelationColumnsQueryBothDirectionsAndKeepSameNamedFieldsSeparate() {
        CreateTableRequest target = new CreateTableRequest();
        target.tableName = "关联列目标";
        target.tableCode = "RCOLTGT";
        FieldRequest name = new FieldRequest();
        name.fieldName = "名称";
        name.fieldCode = "name";
        name.fieldType = "TEXT";
        FieldRequest active = new FieldRequest();
        active.fieldName = "状态";
        active.fieldCode = "is_active";
        active.fieldType = "ENUM";
        active.config = Map.of("dictCode", "YESNO");
        target.fields = List.of(name, active);
        tableService.create(target);

        CreateTableRequest source = new CreateTableRequest();
        source.tableName = "关联列源表";
        source.tableCode = "RCOLSRC";
        FieldRequest sourceName = new FieldRequest();
        sourceName.fieldName = "当前表名称";
        sourceName.fieldCode = "name";
        sourceName.fieldType = "TEXT";
        source.fields = List.of(sourceName);
        tableService.create(source);

        Map<String, Object> relation = relationService.create("RCOLSRC", Map.of(
                "targetTableCode", "RCOLTGT", "relationType", "ONE_TO_ONE"));
        String relationId = (String) relation.get("id");
        try {
            String firstTargetId = (String) dataService.create("RCOLTGT",
                    Map.of("name", "目标甲", "is_active", "1")).get("id");
            String secondTargetId = (String) dataService.create("RCOLTGT",
                    Map.of("name", "目标乙", "is_active", "0")).get("id");
            String firstSourceId = (String) dataService.create("RCOLSRC",
                    Map.of("name", "当前甲", "rcoltgt_id", firstTargetId)).get("id");
            String secondSourceId = (String) dataService.create("RCOLSRC",
                    Map.of("name", "当前乙", "rcoltgt_id", secondTargetId)).get("id");
            String emptySourceId = (String) dataService.create("RCOLSRC", Map.of("name", "未关联")).get("id");

            QueryRequest outgoing = relationRequest(relationColumn(relationId, "name"),
                    relationColumn(relationId, "is_active"));
            Map<String, Object> firstSource = recordById(dataService.query("RCOLSRC", outgoing), firstSourceId);
            assertEquals("当前甲", firstSource.get("name"));
            assertEquals("目标甲", relatedCell(firstSource, relationId + ":name").get("value"));
            assertEquals("目标甲", relatedCell(firstSource, relationId + ":name").get("displayValue"));
            assertEquals("1", relatedCell(firstSource, relationId + ":is_active").get("value"));
            assertEquals("是", relatedCell(firstSource, relationId + ":is_active").get("displayValue"));
            assertNull(relatedCell(recordById(dataService.query("RCOLSRC", outgoing), emptySourceId),
                    relationId + ":name").get("value"));

            QueryRequest incoming = relationRequest(relationColumn(relationId, "name"));
            Map<String, Object> firstTarget = recordById(dataService.query("RCOLTGT", incoming), firstTargetId);
            assertEquals("目标甲", firstTarget.get("name"));
            assertEquals("当前甲", relatedCell(firstTarget, relationId + ":name").get("value"));
            assertEquals("当前甲", relatedCell(firstTarget, relationId + ":name").get("displayValue"));

            String olderSourceId = (String) dataService.create("RCOLSRC",
                    Map.of("name", "较旧关联", "rcoltgt_id", firstTargetId)).get("id");
            String latestSourceId = (String) dataService.create("RCOLSRC",
                    Map.of("name", "最新关联", "rcoltgt_id", firstTargetId)).get("id");
            jdbc.update("UPDATE data_rcolsrc SET update_time='2026-01-01 00:00:00' WHERE id IN (?,?)",
                    firstSourceId, olderSourceId);
            jdbc.update("UPDATE data_rcolsrc SET update_time='2026-01-02 00:00:00' WHERE id=?", latestSourceId);
            Map<String, Object> latestTarget = recordById(dataService.query("RCOLTGT", incoming), firstTargetId);
            assertEquals("最新关联", relatedCell(latestTarget, relationId + ":name").get("value"));
            assertEquals("最新关联", relatedCell(latestTarget, relationId + ":name").get("displayValue"));

            dataService.update("RCOLSRC", secondSourceId, Map.of("rcoltgt_id", ""));
            dataService.delete("RCOLTGT", secondTargetId);
            assertNull(relatedCell(recordById(dataService.query("RCOLSRC", outgoing), secondSourceId),
                    relationId + ":name").get("value"));

            assertThrows(BizException.class, () -> dataService.query("RCOLSRC",
                    relationRequest(relationColumn("missing", "name"))));
            assertThrows(BizException.class, () -> dataService.query("RCOLSRC",
                    relationRequest(relationColumn(relationId, "missing"))));
        } finally {
            jdbc.update("UPDATE data_rcolsrc SET rcoltgt_id=NULL");
            relationService.delete("RCOLTGT", relationId);
            tableService.delete("RCOLSRC", true);
            tableService.delete("RCOLTGT", true);
        }
    }

    private QueryRequest relationRequest(QueryRequest.RelationColumn... columns) {
        QueryRequest request = new QueryRequest();
        request.relationColumns = List.of(columns);
        request.page = 1;
        request.size = 100;
        return request;
    }

    private QueryRequest.RelationColumn relationColumn(String relationId, String fieldCode) {
        QueryRequest.RelationColumn column = new QueryRequest.RelationColumn();
        column.relationId = relationId;
        column.fieldCode = fieldCode;
        return column;
    }

    private Map<String, Object> recordById(PageResult<Map<String, Object>> page, String id) {
        return page.getRecords().stream().filter(record -> id.equals(record.get("id"))).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> relatedCell(Map<String, Object> record, String key) {
        Map<String, Object> related = (Map<String, Object>) record.get("_related");
        assertNotNull(related);
        Map<String, Object> cell = (Map<String, Object>) related.get(key);
        assertNotNull(cell);
        return cell;
    }
}