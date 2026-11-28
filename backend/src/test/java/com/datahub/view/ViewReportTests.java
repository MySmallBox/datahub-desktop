package com.datahub.view;

import com.datahub.common.BizException;
import com.datahub.engine.DynamicDataService;
import com.datahub.engine.dto.QueryRequest;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.dto.TableDtos.CreateTableRequest;
import com.datahub.metadata.dto.TableDtos.FieldRequest;
import com.datahub.report.ReportService;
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
class ViewReportTests {

    @TempDir(cleanup = org.junit.jupiter.api.io.CleanupMode.NEVER)
    static Path tempDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) throws Exception {
        Files.createDirectories(tempDir.resolve("database"));
        Files.createDirectories(tempDir.resolve("logs"));
        registry.add("datahub.data-dir", tempDir::toString);
    }

    @Autowired
    ViewService viewService;
    @Autowired
    ReportService reportService;
    @Autowired
    DataTableService tableService;
    @Autowired
    DynamicDataService dataService;
    @Autowired
    SqlSafetyValidator safety;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setup() {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM sys_data_table WHERE table_code='VRCUST'", Integer.class) > 0) {
            return;
        }
        CreateTableRequest cust = new CreateTableRequest();
        cust.tableName = "视图客户";
        cust.tableCode = "VRCUST";
        FieldRequest cname = new FieldRequest();
        cname.fieldName = "客户名";
        cname.fieldCode = "cname";
        cname.fieldType = "TEXT";
        cust.fields = List.of(cname);
        tableService.create(cust);

        CreateTableRequest sales = new CreateTableRequest();
        sales.tableName = "视图销售";
        sales.tableCode = "VRSALES";
        FieldRequest cid = new FieldRequest();
        cid.fieldName = "客户";
        cid.fieldCode = "cid";
        cid.fieldType = "RELATION";
        cid.relation = new com.datahub.metadata.dto.TableDtos.RelationRequest();
        cid.relation.targetTableCode = "VRCUST";
        cid.relation.displayFieldCodes = List.of("cname");
        FieldRequest amount = new FieldRequest();
        amount.fieldName = "金额";
        amount.fieldCode = "amount";
        amount.fieldType = "NUMBER";
        amount.config = Map.of("scale", 0);
        FieldRequest date = new FieldRequest();
        date.fieldName = "销售日期";
        date.fieldCode = "sdate";
        date.fieldType = "DATE";
        sales.fields = List.of(cid, amount, date);
        tableService.create(sales);

        String c1 = (String) dataService.create("VRCUST", Map.of("cname", "A公司")).get("id");
        String c2 = (String) dataService.create("VRCUST", Map.of("cname", "B公司")).get("id");
        dataService.create("VRSALES", Map.of("cid", c1, "amount", 1000, "sdate", "2024-01-10"));
        dataService.create("VRSALES", Map.of("cid", c1, "amount", 2000, "sdate", "2024-02-10"));
        dataService.create("VRSALES", Map.of("cid", c2, "amount", 3000, "sdate", "2025-01-10"));
        dataService.create("VRSALES", Map.of("cid", c1, "amount", 4000, "sdate", "2025-02-10"));
    }

    @Test
    void sqlSafetyRules() {
        assertThrows(BizException.class, () -> safety.validate("DELETE FROM data_vrcust"));
        assertThrows(BizException.class, () -> safety.validate("SELECT 1; SELECT 2"));
        assertThrows(BizException.class, () -> safety.validate("SELECT * FROM sqlite_master"));
        assertThrows(BizException.class, () -> safety.validate("SELECT * FROM sys_data_table"));
        assertThrows(BizException.class, () -> safety.validate("SELECT * FROM main.sys_data_table"));
        assertThrows(BizException.class, () -> safety.validate("SELECT * FROM \"main\".\"sys_data_table\""));
        assertThrows(BizException.class, () -> safety.validate("SELECT * FROM main.\"sqlite_master\""));
        assertThrows(BizException.class, () -> safety.validate("SELECT * FROM `sys_data_table`"));
        assertThrows(BizException.class, () -> safety.validate("SELECT * FROM [sqlite_master]"));
        assertThrows(BizException.class, () -> safety.validate("SELECT * FROM `main`.`sys_data_table`"));
        assertThrows(BizException.class, () -> safety.validate("UPDATE data_vrcust SET cname='x'"));
        safety.validate("SELECT cname FROM data_vrcust WHERE cname LIKE '%A%'");
    }

    @Test
    void viewCreateDetectAndQuery() {
        viewService.create(Map.of(
                "viewName", "销售明细", "viewCode", "VRVIEW",
                "sqlText", "SELECT s.id AS sid, c.cname AS cname, s.amount AS amount, s.sdate AS sdate " +
                        "FROM data_vrsales s JOIN data_vrcust c ON s.cid = c.id WHERE s.is_deleted = 0"));
        var fields = viewService.detectFields("VRVIEW");
        assertEquals(4, fields.size());

        QueryRequest req = new QueryRequest();
        QueryRequest.Condition c = new QueryRequest.Condition();
        c.fieldCode = "amount";
        c.op = "GE";
        c.value = 3000;
        req.conditions = List.of(c);
        var page = viewService.queryData("VRVIEW", req);
        assertEquals(2, page.getTotal());

        assertThrows(BizException.class, () -> viewService.writeUpdate("VRVIEW", "x", Map.of("amount", 1)));
    }

    @Test
    void yearlyReportMatchesPrdExample() {
        var salesTable = tableService.list().stream().filter(t -> t.tableCode.equals("VRSALES")).findFirst().orElseThrow();
        reportService.create(Map.of(
                "reportName", "年度销售", "reportCode", "VRYEAR",
                "sourceType", "TABLE", "sourceId", salesTable.id,
                "groupConfig", List.of(Map.of("fieldCode", "sdate", "granularity", "YEAR")),
                "metricConfig", List.of(Map.of("fieldCode", "amount", "agg", "SUM", "alias", "销售总额")),
                "chartType", "BAR"));
        Map<String, Object> data = reportService.data("VRYEAR");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) data.get("rows");
        assertEquals(2, rows.size());
        assertEquals(3000L, ((Number) rows.get(0).get("m0")).longValue());
        assertEquals("2024", rows.get(0).get("g0"));
        assertEquals(7000L, ((Number) rows.get(1).get("m0")).longValue());
        assertEquals("2025", rows.get(1).get("g0"));
    }

    @Test
    void relationGroupReport() {
        var salesTable = tableService.list().stream().filter(t -> t.tableCode.equals("VRSALES")).findFirst().orElseThrow();
        reportService.create(Map.of(
                "reportName", "客户销售", "reportCode", "VRBYCUST",
                "sourceType", "TABLE", "sourceId", salesTable.id,
                "groupConfig", List.of(Map.of("fieldCode", "cid")),
                "metricConfig", List.of(Map.of("fieldCode", "amount", "agg", "SUM"), Map.of("agg", "COUNT"))));
        Map<String, Object> data = reportService.data("VRBYCUST");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) data.get("rows");
        assertEquals(2, rows.size());
        assertTrue(rows.stream().anyMatch(r -> "A公司".equals(r.get("g0")) && ((Number) r.get("m0")).longValue() == 7000));
        assertTrue(rows.stream().anyMatch(r -> "B公司".equals(r.get("g0")) && ((Number) r.get("m0")).longValue() == 3000));
    }

    @Test
    void viewWriteMapping() {
        viewService.create(Map.of(
                "viewName", "可编辑销售", "viewCode", "VRWRITE",
                "sqlText", "SELECT s.id AS sid, s.amount AS amount, s.sdate AS sdate FROM data_vrsales s WHERE s.is_deleted = 0"));
        viewService.detectFields("VRWRITE");
        var salesTable = tableService.list().stream().filter(t -> t.tableCode.equals("VRSALES")).findFirst().orElseThrow();
        viewService.saveMapping("VRWRITE", Map.of(
                "targetTableCode", "VRSALES",
                "pkFieldCode", "sid",
                "fieldMapping", List.of(Map.of("viewFieldCode", "amount", "targetFieldCode", "amount", "writable", true)),
                "allowDelete", false));
        String sid = jdbc.queryForObject("SELECT id FROM data_vrsales WHERE amount=1000 LIMIT 1", String.class);
        viewService.writeUpdate("VRWRITE", sid, Map.of("amount", 1500));
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM data_vrsales WHERE amount=1500", Long.class);
        assertEquals(1, n);
        assertThrows(BizException.class, () -> viewService.writeDelete("VRWRITE", sid));
        viewService.writeUpdate("VRWRITE", sid, Map.of("amount", 1000));
    }
}