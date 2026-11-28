package com.datahub.excel;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.engine.DynamicDataService;
import com.datahub.engine.FieldType;
import com.datahub.engine.FieldValidator;
import com.datahub.engine.SqlNames;
import com.datahub.engine.dto.QueryRequest;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.metadata.entity.SysDataTable;
import com.datahub.system.OperationLogService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
public class ExcelService {

    private final DataTableService tableService;
    private final DynamicDataService dataService;
    private final FieldValidator validator;
    private final ExcelTemplateService templateService;
    private final JdbcTemplate jdbc;
    private final OperationLogService opLog;
    private final TransactionTemplate txTemplate;

    public ExcelService(DataTableService tableService, DynamicDataService dataService,
                        FieldValidator validator, ExcelTemplateService templateService,
                        JdbcTemplate jdbc, OperationLogService opLog,
                        PlatformTransactionManager txManager) {
        this.tableService = tableService;
        this.dataService = dataService;
        this.validator = validator;
        this.templateService = templateService;
        this.jdbc = jdbc;
        this.opLog = opLog;
        this.txTemplate = new TransactionTemplate(txManager);
    }

    public void exportTemplate(String tableCode, String templateCode, HttpServletResponse response) throws Exception {
        SysDataTable t = tableService.requireTable(tableCode);
        List<ExcelTemplateService.ResolvedField> fields = templateService.resolveFields(tableCode, "IMPORT", templateCode);
        if (fields.isEmpty()) {
            throw BizException.badRequest("导入模板没有可用字段");
        }
        List<List<String>> head = fields.stream().map(field -> List.of(field.header())).toList();
        writeXlsx(response, t.tableName + "导入模板", head, List.of());
    }

    @SuppressWarnings("unchecked")
    public void export(String tableCode, Map<String, Object> body, HttpServletResponse response) throws Exception {
        SysDataTable t = tableService.requireTable(tableCode);
        String templateCode = body.get("templateCode") instanceof String value ? value : null;
        List<ExcelTemplateService.ResolvedField> fields = templateService.resolveFields(tableCode, "EXPORT", templateCode);
        if (fields.isEmpty()) {
            throw BizException.badRequest("导出模板没有可用字段");
        }
        String scope = (String) body.getOrDefault("scope", "all");
        QueryRequest req = new QueryRequest();
        if ("current".equals(scope) && body.get("query") != null) {
            req = com.datahub.common.JsonUtil.fromJson(com.datahub.common.JsonUtil.toJson(body.get("query")), QueryRequest.class);
        }
        req.page = 1;
        req.size = 100000;
        List<Map<String, Object>> records = dataService.query(tableCode, req).getRecords();

        List<List<String>> head = fields.stream().map(field -> List.of(field.header())).toList();
        List<List<Object>> data = new ArrayList<>();
        for (Map<String, Object> record : records) {
            List<Object> row = new ArrayList<>();
            Map<String, Object> display = (Map<String, Object>) record.getOrDefault("_display", Map.of());
            for (ExcelTemplateService.ResolvedField resolved : fields) {
                SysDataField f = resolved.field();
                FieldType type = FieldType.of(f.fieldType);
                Object v = record.get(f.fieldCode);
                if (type == FieldType.RELATION || type == FieldType.ENUM) {
                    row.add(display.getOrDefault(f.fieldCode, v));
                } else if (type == FieldType.IMAGE || type == FieldType.FILE) {
                    row.add(v == null ? "" : v.toString());
                } else {
                    row.add(v);
                }
            }
            data.add(row);
        }
        opLog.log("DATA_EXPORT", "TABLE", tableCode, t.id, "导出 " + data.size() + " 条数据");
        writeXlsx(response, t.tableName, head, data);
    }

    private void writeXlsx(HttpServletResponse response, String name, List<List<String>> head, List<List<Object>> data) throws Exception {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded + ".xlsx");
        EasyExcel.write(response.getOutputStream()).head(head).sheet("数据").doWrite(data);
    }

    public Map<String, Object> importData(String tableCode, MultipartFile file, String strategy) {
        return importData(tableCode, file, strategy, Map.of());
    }

    public Map<String, Object> importData(String tableCode, MultipartFile file, String strategy,
                                          Map<String, Object> fixedValues) {
        return importData(tableCode, file, strategy, null, fixedValues);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> importData(String tableCode, MultipartFile file, String strategy,
                                          String templateCode, Map<String, Object> fixedValues) {
        SysDataTable t = tableService.requireTable(tableCode);
        if (!Integer.valueOf(1).equals(t.status)) {
            throw BizException.forbidden("数据表已禁用，禁止导入");
        }
        List<ExcelTemplateService.ResolvedField> templateFields =
                templateService.resolveFields(tableCode, "IMPORT", templateCode);
        if (templateFields.isEmpty()) {
            throw BizException.badRequest("导入模板没有可用字段");
        }
        List<SysDataField> validationFields = tableService.fieldsOf(t.id).stream()
                .filter(field -> Integer.valueOf(0).equals(field.isSystem))
                .filter(field -> Integer.valueOf(1).equals(field.status))
                .toList();
        Map<Integer, String> head = new LinkedHashMap<>();
        List<Map<Integer, String>> rows = new ArrayList<>();
        try {
            EasyExcel.read(file.getInputStream(), new AnalysisEventListener<Map<Integer, String>>() {
                @Override
                public void invokeHeadMap(Map<Integer, String> headMap, AnalysisContext context) {
                    head.putAll(headMap);
                }

                @Override
                public void invoke(Map<Integer, String> data, AnalysisContext context) {
                    rows.add(data);
                }

                @Override
                public void doAfterAllAnalysed(AnalysisContext context) {
                }
            }).sheet().doRead();
        } catch (Exception e) {
            throw BizException.badRequest("Excel 解析失败: " + e.getMessage());
        }
        Map<String, ExcelTemplateService.ResolvedField> fieldsByHeader = new LinkedHashMap<>();
        for (ExcelTemplateService.ResolvedField field : templateFields) {
            fieldsByHeader.put(field.header(), field);
        }
        Map<Integer, ExcelTemplateService.ResolvedField> colField = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> e : head.entrySet()) {
            String header = e.getValue() == null ? "" : e.getValue().trim();
            ExcelTemplateService.ResolvedField field = fieldsByHeader.get(header);
            if (field != null) {
                colField.put(e.getKey(), field);
            }
        }
        if (colField.isEmpty()) {
            throw BizException.badRequest("Excel 表头无法识别，请下载导入模板");
        }

        List<Map<String, Object>> validRows = new ArrayList<>();
        List<Map<String, Object>> errors = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            int rowNo = i + 2;
            Map<String, Object> values = new LinkedHashMap<>();
            for (Map.Entry<Integer, ExcelTemplateService.ResolvedField> e : colField.entrySet()) {
                String cell = rows.get(i).get(e.getKey());
                SysDataField f = e.getValue().field();
                if (fixedValues.containsKey(f.fieldCode)) {
                    values.put(f.fieldCode, fixedValues.get(f.fieldCode));
                } else if (FieldType.of(f.fieldType) == FieldType.RELATION && cell != null && !cell.isBlank()) {
                    String resolved = resolveRelation(f, cell.trim());
                    if (resolved == null) {
                        errors.add(error(rowNo, f.fieldName + " 关联值不存在: " + cell));
                        continue;
                    }
                    values.put(f.fieldCode, resolved);
                } else {
                    values.put(f.fieldCode, cell == null || cell.isBlank() ? null : cell.trim());
                }
            }
            values.putAll(fixedValues);
            boolean rowHasError = errors.stream().anyMatch(er -> Objects.equals(er.get("row"), rowNo));
            if (rowHasError) {
                continue;
            }
            try {
                Map<String, Object> normalized = validator.validateAndNormalize(
                        t, validationFields, values, null, null, true);
                validRows.add(normalized);
            } catch (BizException ex) {
                String msg = ex.getMessage();
                if (ex.getDetail() instanceof List<?> detail) {
                    msg = String.join("；", detail.stream().map(d -> ((Map<?, ?>) d).get("message").toString()).toList());
                }
                errors.add(error(rowNo, msg));
            }
        }

        int success = 0;
        boolean allOrNothing = !"PARTIAL".equalsIgnoreCase(strategy);
        if (allOrNothing) {
            if (!errors.isEmpty()) {
                opLog.fail("DATA_IMPORT", "TABLE", tableCode, t.id, "导入失败（全部成功才提交）", errors.size() + " 行错误");
                return result(rows.size(), 0, errors, colField, rows);
            }
            try {
                txTemplate.executeWithoutResult(status -> insertBatch(t, validRows));
                success = validRows.size();
            } catch (Exception ex) {
                errors.add(error(0, "批量写入失败: " + rootMessage(ex)));
                opLog.fail("DATA_IMPORT", "TABLE", tableCode, t.id, "导入失败", rootMessage(ex));
                return result(rows.size(), 0, errors, colField, rows);
            }
        } else {
            List<Map<String, Object>> batch = new ArrayList<>();
            for (Map<String, Object> row : validRows) {
                batch.add(row);
                if (batch.size() >= 500) {
                    success += insertPartial(t, batch, errors);
                    batch.clear();
                }
            }
            if (!batch.isEmpty()) {
                success += insertPartial(t, batch, errors);
            }
        }
        opLog.log("DATA_IMPORT", "TABLE", tableCode, t.id,
                "导入完成：总 " + rows.size() + "，成功 " + success + "，失败 " + errors.size());
        return result(rows.size(), success, errors, colField, rows);
    }

    private int insertPartial(SysDataTable t, List<Map<String, Object>> batch, List<Map<String, Object>> errors) {
        try {
            txTemplate.executeWithoutResult(status -> insertBatch(t, batch));
            return batch.size();
        } catch (Exception ex) {
            int ok = 0;
            for (Map<String, Object> row : batch) {
                try {
                    txTemplate.executeWithoutResult(status -> insertBatch(t, List.of(row)));
                    ok++;
                } catch (Exception rowEx) {
                    errors.add(error(0, "写入失败: " + rootMessage(rowEx)));
                }
            }
            return ok;
        }
    }

    private void insertBatch(SysDataTable t, List<Map<String, Object>> rows) {
        String now = Ids.now();
        for (Map<String, Object> normalized : rows) {
            List<String> cols = new ArrayList<>(List.of("id", "create_time", "update_time", "create_by", "update_by", "is_deleted"));
            List<Object> params = new ArrayList<>(List.of(Ids.uuid(), now, now, "local", "local", 0));
            for (Map.Entry<String, Object> e : normalized.entrySet()) {
                cols.add(SqlNames.quote(e.getKey()));
                params.add(e.getValue());
            }
            String placeholders = String.join(",", Collections.nCopies(cols.size(), "?"));
            jdbc.update("INSERT INTO " + SqlNames.quote(t.physicalName) + " (" + String.join(",", cols)
                    + ") VALUES (" + placeholders + ")", params.toArray());
        }
    }

    private String resolveRelation(SysDataField f, String displayValue) {
        Map<String, Object> rel = jdbc.queryForMap(
                "SELECT pt.physical_name, r.display_field_ids, tf.field_code AS target_field_code "
                        + "FROM sys_data_relation r JOIN sys_data_table pt ON r.target_table_id=pt.id "
                        + "JOIN sys_data_field tf ON r.target_field_id=tf.id WHERE r.field_id=?", f.id);
        String targetPhysical = (String) rel.get("physical_name");
        String targetFieldCode = (String) rel.get("target_field_code");
        List<String> displayCodes = com.datahub.common.JsonUtil.toStringList((String) rel.get("display_field_ids"));
        List<Object> params = new ArrayList<>();
        String or = displayCodes.stream().map(c -> {
            params.add(displayValue);
            return SqlNames.quote(c) + " = ?";
        }).reduce((a, b) -> a + " OR " + b).orElseThrow();
        List<String> values = jdbc.queryForList("SELECT " + SqlNames.quote(targetFieldCode) + " FROM "
                + SqlNames.quote(targetPhysical) + " WHERE is_deleted=0 AND (" + or + ") LIMIT 1",
                String.class, params.toArray());
        return values.isEmpty() ? null : values.get(0);
    }

    private Map<String, Object> error(int row, String message) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("row", row);
        m.put("message", message);
        return m;
    }

    private Map<String, Object> result(int total, int success, List<Map<String, Object>> errors,
                                       Map<Integer, ExcelTemplateService.ResolvedField> colField,
                                       List<Map<Integer, String>> rows) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("total", total);
        r.put("success", success);
        r.put("failed", errors.size());
        r.put("errors", errors);
        List<Map<String, Object>> failedRows = new ArrayList<>();
        for (Map<String, Object> err : errors) {
            int rowNo = (int) err.get("row");
            if (rowNo < 2 || rowNo - 2 >= rows.size()) {
                continue;
            }
            Map<String, Object> fr = new LinkedHashMap<>();
            fr.put("row", rowNo);
            Map<String, String> cells = new LinkedHashMap<>();
            for (Map.Entry<Integer, ExcelTemplateService.ResolvedField> e : colField.entrySet()) {
                cells.put(e.getValue().header(), rows.get(rowNo - 2).get(e.getKey()));
            }
            fr.put("cells", cells);
            fr.put("message", err.get("message"));
            failedRows.add(fr);
        }
        r.put("failedRows", failedRows);
        r.put("headers", colField.values().stream().map(ExcelTemplateService.ResolvedField::header).toList());
        return r;
    }

    public void errorFile(Map<String, Object> body, HttpServletResponse response) throws Exception {
        @SuppressWarnings("unchecked")
        List<String> headers = (List<String>) body.get("headers");
        @SuppressWarnings("unchecked")
        List<List<Object>> rows = (List<List<Object>>) body.get("rows");
        List<List<String>> head = headers.stream().map(List::of).toList();
        writeXlsx(response, "导入错误数据", head, rows);
    }

    private String rootMessage(Throwable ex) {
        Throwable cur = ex;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return cur.getMessage();
    }
}