package com.datahub.engine;

import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.PageResult;
import com.datahub.engine.dto.QueryRequest;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.TableRelationService;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.metadata.entity.SysDataTable;
import com.datahub.metadata.entity.SysTableRelation;
import com.datahub.system.OperationLogService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class DynamicDataService {

    private final DataTableService tableService;
    private final FieldValidator validator;
    private final RelationHandler relationHandler;
    private final TableRelationService relationService;
    private final JdbcTemplate jdbc;
    private final OperationLogService opLog;

    public DynamicDataService(DataTableService tableService, FieldValidator validator,
                              RelationHandler relationHandler, TableRelationService relationService,
                              JdbcTemplate jdbc, OperationLogService opLog) {
        this.tableService = tableService;
        this.validator = validator;
        this.relationHandler = relationHandler;
        this.relationService = relationService;
        this.jdbc = jdbc;
        this.opLog = opLog;
    }

    private void assertWritable(SysDataTable t) {
        if (!Integer.valueOf(1).equals(t.status)) {
            throw BizException.forbidden("数据表已禁用，禁止新增/修改/删除数据: " + t.tableCode);
        }
    }

    public PageResult<Map<String, Object>> query(String tableCode, QueryRequest req) {
        SysDataTable t = tableService.requireTable(tableCode);
        List<SysDataField> fields = tableService.fieldsOf(t.id);
        Map<String, SysDataField> fieldMap = new HashMap<>();
        fields.forEach(f -> fieldMap.put(f.fieldCode, f));

        StringBuilder where = new StringBuilder("is_deleted = 0");
        List<Object> params = new ArrayList<>();
        if (req.conditions != null) {
            for (QueryRequest.Condition c : req.conditions) {
                SysDataField f = fieldMap.get(c.fieldCode);
                if (f == null || "is_deleted".equals(c.fieldCode)) {
                    throw BizException.badRequest("非法查询字段: " + c.fieldCode);
                }
                appendCondition(where, params, t, f, c);
            }
        }
        if (req.keyword != null && !req.keyword.isBlank()) {
            List<String> kwFields = req.keywordFields;
            if (kwFields == null || kwFields.isEmpty()) {
                kwFields = fields.stream()
                        .filter(f -> FieldType.of(f.fieldType).isTextLike() && Integer.valueOf(0).equals(f.isSystem))
                        .filter(f -> !TableRelationService.isManagedField(f))
                        .map(f -> f.fieldCode).toList();
            }
            if (!kwFields.isEmpty()) {
                String escaped = escapeLike(req.keyword.trim());
                String or = kwFields.stream()
                        .peek(code -> {
                            if (!fieldMap.containsKey(code)) {
                                throw BizException.badRequest("非法关键词字段: " + code);
                            }
                        })
                        .map(code -> {
                            params.add("%" + escaped + "%");
                            return SqlNames.quote(code) + " LIKE ? ESCAPE '\\'";
                        })
                        .reduce((a, b) -> a + " OR " + b).orElseThrow();
                where.append(" AND (").append(or).append(")");
            }
        }
        long page = req.page == null || req.page < 1 ? 1 : req.page;
        long size = req.size == null || req.size < 1 ? 20 : Math.min(req.size, 1000);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote(t.physicalName)
                + " WHERE " + where, Long.class, params.toArray());

        StringBuilder order = new StringBuilder();
        if (req.sorts != null && !req.sorts.isEmpty()) {
            for (QueryRequest.Sort s : req.sorts) {
                SysDataField f = fieldMap.get(s.fieldCode);
                if (f == null || "is_deleted".equals(s.fieldCode)) {
                    throw BizException.badRequest("非法排序字段: " + s.fieldCode);
                }
                String dir = "DESC".equalsIgnoreCase(s.dir) ? "DESC" : "ASC";
                if (order.length() > 0) {
                    order.append(", ");
                }
                order.append(SqlNames.quote(s.fieldCode)).append(' ').append(dir);
            }
        } else {
            order.append("create_time DESC");
        }
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add((page - 1) * size);
        List<Map<String, Object>> records = jdbc.queryForList("SELECT * FROM " + SqlNames.quote(t.physicalName)
                + " WHERE " + where + " ORDER BY " + order + " LIMIT ? OFFSET ?", pageParams.toArray());
        relationHandler.fillDisplays(fields, records);
        fillRelationColumns(t, req.relationColumns, records);
        return PageResult.of(records, total == null ? 0 : total, page, size);
    }

    private void fillRelationColumns(SysDataTable current, List<QueryRequest.RelationColumn> columns,
                                     List<Map<String, Object>> records) {
        if (columns == null || columns.isEmpty()) return;
        Map<String, SysTableRelation> relations = relationService.relationsOf(current.tableCode).stream()
                .filter(relation -> "ONE_TO_ONE".equals(relation.relationType))
                .collect(java.util.stream.Collectors.toMap(relation -> relation.id, relation -> relation));
        Map<String, List<RelationColumnSpec>> grouped = new LinkedHashMap<>();
        Set<String> requested = new HashSet<>();
        for (QueryRequest.RelationColumn column : columns) {
            if (column == null || column.relationId == null || column.relationId.isBlank()
                    || column.fieldCode == null || column.fieldCode.isBlank()) {
                throw BizException.badRequest("关联列配置格式不正确");
            }
            String relationId = column.relationId.trim();
            String fieldCode = column.fieldCode.trim();
            if (!requested.add(relationId + ":" + fieldCode)) continue;
            SysTableRelation relation = relations.get(relationId);
            if (relation == null) throw BizException.badRequest("关联列包含无关表关联: " + relationId);
            SysDataTable source = tableService.requireTableById(relation.sourceTableId);
            SysDataTable target = tableService.requireTableById(relation.targetTableId);
            boolean outgoing = current.id.equals(source.id);
            SysDataTable relatedTable = outgoing ? target : source;
            SysDataField ownerField = tableService.fieldsOf(source.id).stream()
                    .filter(field -> field.id.equals(relation.ownerFieldId)).findFirst()
                    .orElseThrow(() -> BizException.conflict("关联维护字段不存在: " + relationId));
            Map<String, Object> relationDetail = tableService.relationDetail(ownerField.id);
            String targetFieldCode = relationDetail == null ? null
                    : Objects.toString(relationDetail.get("targetFieldCode"), "");
            SysDataField targetField = tableService.fieldsOf(target.id).stream()
                    .filter(field -> field.fieldCode.equals(targetFieldCode)).findFirst()
                    .orElseThrow(() -> BizException.conflict("关联目标字段不存在: " + relationId));
            SysDataField columnField = tableService.fieldsOf(relatedTable.id).stream()
                    .filter(field -> field.fieldCode.equals(fieldCode) && Integer.valueOf(1).equals(field.status)
                            && !"is_deleted".equals(field.fieldCode)
                            && !TableRelationService.isManagedField(field))
                    .findFirst().orElseThrow(() -> BizException.badRequest(
                            "关联列字段不存在或不可用: " + relatedTable.tableCode + "." + fieldCode));
            String keyFieldCode = outgoing ? ownerField.fieldCode : targetField.fieldCode;
            String matchFieldCode = outgoing ? targetField.fieldCode : ownerField.fieldCode;
            grouped.computeIfAbsent(relationId, key -> new ArrayList<>()).add(
                    new RelationColumnSpec(relationId, relatedTable, outgoing,
                            keyFieldCode, matchFieldCode, columnField));
        }
        if (records.isEmpty()) return;
        for (List<RelationColumnSpec> specs : grouped.values()) {
            RelationColumnSpec first = specs.get(0);
            List<String> keys = records.stream()
                    .map(record -> record.get(first.keyFieldCode))
                    .filter(value -> value != null && !value.toString().isBlank())
                    .map(Object::toString).distinct().toList();
            if (keys.isEmpty()) continue;
            Map<String, Map<String, Object>> relatedByKey = new HashMap<>();
            for (int start = 0; start < keys.size(); start += 500) {
                List<String> chunk = keys.subList(start, Math.min(start + 500, keys.size()));
                String placeholders = String.join(",", Collections.nCopies(chunk.size(), "?"));
                String sql = "SELECT * FROM " + SqlNames.quote(first.relatedTable.physicalName)
                        + " WHERE is_deleted=0 AND " + SqlNames.quote(first.matchFieldCode)
                        + " IN (" + placeholders + ")";
                if (!first.outgoing) sql += " ORDER BY update_time DESC";
                List<Map<String, Object>> relatedRecords = jdbc.queryForList(sql, chunk.toArray());
                for (Map<String, Object> related : relatedRecords) {
                    Object value = related.get(first.matchFieldCode);
                    if (value != null) relatedByKey.putIfAbsent(value.toString(), related);
                }
            }
            relationHandler.fillDisplays(tableService.fieldsOf(first.relatedTable.id),
                    new ArrayList<>(relatedByKey.values()));
            for (Map<String, Object> record : records) {
                Object key = record.get(first.keyFieldCode);
                Map<String, Object> related = key == null ? null : relatedByKey.get(key.toString());
                Map<String, Object> values = relatedValues(record);
                for (RelationColumnSpec spec : specs) {
                    Object value = related == null ? null : related.get(spec.field.fieldCode);
                    Map<String, Object> cell = new LinkedHashMap<>();
                    cell.put("value", value);
                    cell.put("displayValue", related == null ? null : relatedDisplayValue(related, spec.field));
                    values.put(spec.relationId + ":" + spec.field.fieldCode, cell);
                }
            }
        }
    }

    private Object relatedDisplayValue(Map<String, Object> record, SysDataField field) {
        Object value = record.get(field.fieldCode);
        FieldType type = FieldType.of(field.fieldType);
        if (type == FieldType.RELATION || type == FieldType.ENUM) {
            if (value == null) return null;
            if (record.get("_display") instanceof Map<?, ?> display) {
                Object shown = display.get(field.fieldCode);
                return shown == null ? value.toString() : shown;
            }
            return value.toString();
        }
        return value == null ? null : value.toString();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> relatedValues(Map<String, Object> record) {
        return (Map<String, Object>) record.computeIfAbsent("_related", key -> new LinkedHashMap<String, Object>());
    }

    private record RelationColumnSpec(String relationId, SysDataTable relatedTable, boolean outgoing,
                                      String keyFieldCode, String matchFieldCode, SysDataField field) {
    }

    private void appendCondition(StringBuilder where, List<Object> params, SysDataTable sourceTable,
                                 SysDataField f, QueryRequest.Condition c) {
        FieldType type = FieldType.of(f.fieldType);
        FieldType valueType = type;
        String op = c.op == null ? "EQ" : c.op.toUpperCase();
        Set<String> allowed = allowedOperators(type);
        if (!allowed.contains(op)) {
            throw BizException.badRequest("字段 " + f.fieldCode + " 不支持操作符 " + op);
        }
        boolean relatedSearch = c.relationFieldCode != null && !c.relationFieldCode.isBlank();
        if (relatedSearch && type != FieldType.RELATION) {
            throw BizException.badRequest("仅关联字段支持按被关联字段查询: " + f.fieldCode);
        }
        String col = SqlNames.quote(f.fieldCode);
        if (relatedSearch) {
            Map<String, Object> relation = tableService.relationDetail(f.id);
            String targetTableCode = relation == null ? null : (String) relation.get("targetTableCode");
            String targetFieldCode = relation == null ? null : (String) relation.get("targetFieldCode");
            if (targetTableCode == null || targetFieldCode == null) {
                throw BizException.conflict("关联配置不存在: " + f.fieldCode);
            }
            SysDataTable targetTable = tableService.requireTable(targetTableCode);
            SysDataField searchField = tableService.requireField(targetTable.id, c.relationFieldCode.trim());
            if ("is_deleted".equals(searchField.fieldCode)) {
                throw BizException.badRequest("非法关联搜索字段: is_deleted");
            }
            where.append(" AND EXISTS (SELECT 1 FROM ").append(SqlNames.quote(targetTable.physicalName))
                    .append(" rel WHERE rel.is_deleted=0 AND rel.").append(SqlNames.quote(targetFieldCode))
                    .append('=').append(SqlNames.quote(sourceTable.physicalName)).append('.').append(col);
            col = "rel." + SqlNames.quote(searchField.fieldCode);
            valueType = FieldType.of(searchField.fieldType);
            if (!allowedOperators(valueType).contains(op)) {
                throw BizException.badRequest("关联字段 " + searchField.fieldCode + " 不支持操作符 " + op);
            }
        }
        switch (op) {
            case "IS_NULL" -> where.append(" AND ").append(col).append(" IS NULL");
            case "IS_NOT_NULL" -> where.append(" AND ").append(col).append(" IS NOT NULL");
            case "BETWEEN" -> {
                List<?> range = asList(c.value, f.fieldCode);
                if (range.size() != 2) {
                    throw BizException.badRequest("BETWEEN 需要两个值: " + f.fieldCode);
                }
                where.append(" AND ").append(col).append(" BETWEEN ? AND ?");
                params.add(normalizeConditionValue(valueType, range.get(0)));
                params.add(normalizeConditionValue(valueType, range.get(1)));
            }
            case "IN" -> {
                List<?> values = asList(c.value, f.fieldCode);
                if (values.isEmpty()) {
                    throw BizException.badRequest("IN 值不能为空: " + f.fieldCode);
                }
                where.append(" AND ").append(col).append(" IN (")
                        .append(String.join(",", Collections.nCopies(values.size(), "?"))).append(")");
                for (Object v : values) {
                    params.add(normalizeConditionValue(valueType, v));
                }
            }
            case "LIKE" -> {
                where.append(" AND ").append(col).append(" LIKE ? ESCAPE '\\'");
                params.add("%" + escapeLike(String.valueOf(c.value)) + "%");
            }
            default -> {
                String sqlOp = switch (op) {
                    case "EQ" -> "=";
                    case "NE" -> "<>";
                    case "GT" -> ">";
                    case "GE" -> ">=";
                    case "LT" -> "<";
                    case "LE" -> "<=";
                    default -> throw BizException.badRequest("非法操作符: " + op);
                };
                where.append(" AND ").append(col).append(' ').append(sqlOp).append(" ?");
                params.add(normalizeConditionValue(valueType, c.value));
            }
        }
        if (relatedSearch) where.append(')');
    }

    private Set<String> allowedOperators(FieldType type) {
        return switch (type) {
            case NUMBER, DATE, DATETIME, TIME -> Set.of("EQ", "NE", "GT", "GE", "LT", "LE", "BETWEEN", "IN", "IS_NULL", "IS_NOT_NULL");
            case IMAGE, FILE -> Set.of("IS_NULL", "IS_NOT_NULL");
            default -> Set.of("EQ", "NE", "LIKE", "IN", "IS_NULL", "IS_NOT_NULL");
        };
    }

    private List<?> asList(Object value, String fieldCode) {
        if (value instanceof List<?> list) {
            return list;
        }
        throw BizException.badRequest("字段 " + fieldCode + " 的条件值必须为数组");
    }

    private Object normalizeConditionValue(FieldType type, Object v) {
        if (v == null) {
            return null;
        }
        if (type == FieldType.NUMBER) {
            try {
                java.math.BigDecimal d = new java.math.BigDecimal(v.toString());
                return d.scale() <= 0 ? (Object) d.longValueExact() : (Object) d.doubleValue();
            } catch (NumberFormatException e) {
                throw BizException.badRequest("数值条件非法: " + v);
            }
        }
        return v.toString();
    }

    private String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    public Map<String, Object> get(String tableCode, String id) {
        SysDataTable t = tableService.requireTable(tableCode);
        List<Map<String, Object>> records = jdbc.queryForList("SELECT * FROM " + SqlNames.quote(t.physicalName)
                + " WHERE id=? AND is_deleted=0", id);
        if (records.isEmpty()) {
            throw BizException.notFound("数据不存在: " + id);
        }
        relationHandler.fillDisplays(tableService.fieldsOf(t.id), records);
        return records.get(0);
    }

    @Transactional
    public Map<String, Object> create(String tableCode, Map<String, Object> values) {
        SysDataTable t = tableService.requireTable(tableCode);
        assertWritable(t);
        List<SysDataField> fields = tableService.fieldsOf(t.id);
        Map<String, Object> normalized = validator.validateAndNormalize(t, fields, values, null, null, true);
        String id = Ids.uuid();
        String now = Ids.now();
        List<String> cols = new ArrayList<>(List.of("id", "create_time", "update_time", "create_by", "update_by", "is_deleted"));
        List<Object> params = new ArrayList<>(List.of(id, now, now, "local", "local", 0));
        for (Map.Entry<String, Object> e : normalized.entrySet()) {
            cols.add(SqlNames.quote(e.getKey()));
            params.add(e.getValue());
        }
        String placeholders = String.join(",", Collections.nCopies(cols.size(), "?"));
        jdbc.update("INSERT INTO " + SqlNames.quote(t.physicalName) + " (" + String.join(",", cols) + ") VALUES ("
                + placeholders + ")", params.toArray());
        opLog.log("DATA_CREATE", "TABLE", tableCode, id, "新增数据");
        return Map.of("id", id);
    }

    @Transactional
    public void update(String tableCode, String id, Map<String, Object> values) {
        SysDataTable t = tableService.requireTable(tableCode);
        assertWritable(t);
        Map<String, Object> old = getRaw(t, id);
        Map<String, Object> effective = new LinkedHashMap<>(old);
        effective.putAll(values);
        List<SysDataField> fields = tableService.fieldsOf(t.id);
        Map<String, Object> normalized = validator.validateAndNormalize(t, fields, effective, id, old, false);
        List<String> sets = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        for (Map.Entry<String, Object> e : normalized.entrySet()) {
            sets.add(SqlNames.quote(e.getKey()) + " = ?");
            params.add(e.getValue());
        }
        sets.add("update_time = ?");
        params.add(Ids.now());
        sets.add("update_by = ?");
        params.add("local");
        params.add(id);
        jdbc.update("UPDATE " + SqlNames.quote(t.physicalName) + " SET " + String.join(",", sets)
                + " WHERE id=? AND is_deleted=0", params.toArray());
        opLog.log("DATA_UPDATE", "TABLE", tableCode, id, "修改数据");
    }

    @Transactional
    public void delete(String tableCode, String id) {
        SysDataTable t = tableService.requireTable(tableCode);
        assertWritable(t);
        getRaw(t, id);
        relationHandler.handleDelete(t, id, new HashSet<>());
        jdbc.update("UPDATE " + SqlNames.quote(t.physicalName) + " SET is_deleted=1, update_time=? WHERE id=?",
                Ids.now(), id);
        opLog.log("DATA_DELETE", "TABLE", tableCode, id, "逻辑删除数据");
    }

    public Map<String, Object> batchCreate(String tableCode, List<Map<String, Object>> rows) {
        int success = 0;
        List<Map<String, Object>> errors = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            try {
                create(tableCode, rows.get(i));
                success++;
            } catch (BizException e) {
                String msg = e.getMessage();
                if (e.getDetail() instanceof List<?> detail) {
                    msg = String.join("；", detail.stream().map(d -> ((Map<?, ?>) d).get("message").toString()).toList());
                }
                errors.add(Map.of("row", i + 1, "message", msg));
            }
        }
        opLog.log("DATA_CREATE", "TABLE", tableCode, null,
                "批量新增：总 " + rows.size() + "，成功 " + success + "，失败 " + errors.size());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", rows.size());
        result.put("success", success);
        result.put("failed", errors.size());
        result.put("errors", errors);
        return result;
    }

    @Transactional
    public Map<String, Object> batchDelete(String tableCode, List<String> ids) {
        int success = 0;
        List<Map<String, String>> failures = new ArrayList<>();
        for (String id : ids) {
            try {
                delete(tableCode, id);
                success++;
            } catch (BizException e) {
                failures.add(Map.of("id", id, "message", e.getMessage()));
            }
        }
        return Map.of("success", success, "failures", failures);
    }

    private Map<String, Object> getRaw(SysDataTable t, String id) {
        List<Map<String, Object>> records = jdbc.queryForList("SELECT * FROM " + SqlNames.quote(t.physicalName)
                + " WHERE id=? AND is_deleted=0", id);
        if (records.isEmpty()) {
            throw BizException.notFound("数据不存在: " + id);
        }
        return records.get(0);
    }

    public PageResult<Map<String, Object>> recycleList(String tableCode, long page, long size) {
        SysDataTable t = tableService.requireTable(tableCode);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote(t.physicalName)
                + " WHERE is_deleted=1", Long.class);
        List<Map<String, Object>> records = jdbc.queryForList("SELECT * FROM " + SqlNames.quote(t.physicalName)
                + " WHERE is_deleted=1 ORDER BY update_time DESC LIMIT ? OFFSET ?", size, (page - 1) * size);
        relationHandler.fillDisplays(tableService.fieldsOf(t.id), records);
        return PageResult.of(records, total == null ? 0 : total, page, size);
    }

    @Transactional
    public void restore(String tableCode, String id) {
        SysDataTable t = tableService.requireTable(tableCode);
        assertWritable(t);
        List<Map<String, Object>> records = jdbc.queryForList("SELECT * FROM " + SqlNames.quote(t.physicalName)
                + " WHERE id=? AND is_deleted=1", id);
        if (records.isEmpty()) {
            throw BizException.notFound("回收站中不存在该数据: " + id);
        }
        Map<String, Object> record = records.get(0);
        List<SysDataField> fields = tableService.fieldsOf(t.id);
        for (SysDataField f : fields) {
            Object v = record.get(f.fieldCode);
            if (v == null) {
                continue;
            }
            if (Integer.valueOf(1).equals(f.isUnique) && Integer.valueOf(0).equals(f.isSystem)) {
                Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote(t.physicalName)
                        + " WHERE is_deleted=0 AND " + SqlNames.quote(f.fieldCode) + " = ?", Long.class, v);
                if (n != null && n > 0) {
                    throw BizException.conflict("恢复失败：" + f.fieldName + " 的值与现有数据重复: " + v);
                }
            }
            if (FieldType.of(f.fieldType) == FieldType.RELATION) {
                Map<String, Object> target = jdbc.queryForMap(
                        "SELECT pt.physical_name, tf.field_code AS target_field_code FROM sys_data_relation r "
                                + "JOIN sys_data_table pt ON r.target_table_id=pt.id "
                                + "JOIN sys_data_field tf ON r.target_field_id=tf.id WHERE r.field_id=?", f.id);
                Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote((String) target.get("physical_name"))
                        + " WHERE " + SqlNames.quote((String) target.get("target_field_code"))
                        + "=? AND is_deleted=0", Long.class, v.toString());
                if (n == null || n == 0) {
                    throw BizException.conflict("恢复失败：" + f.fieldName + " 关联的数据已被删除");
                }
            }
        }
        jdbc.update("UPDATE " + SqlNames.quote(t.physicalName) + " SET is_deleted=0, update_time=? WHERE id=?",
                Ids.now(), id);
        opLog.log("DATA_UPDATE", "TABLE", tableCode, id, "从回收站恢复数据");
    }

    @Transactional
    public void purge(String tableCode, String id) {
        SysDataTable t = tableService.requireTable(tableCode);
        List<Map<String, Object>> records = jdbc.queryForList("SELECT * FROM " + SqlNames.quote(t.physicalName)
                + " WHERE id=? AND is_deleted=1", id);
        if (records.isEmpty()) {
            throw BizException.notFound("回收站中不存在该数据: " + id);
        }
        relationHandler.handleDelete(t, id, new HashSet<>());
        jdbc.update("DELETE FROM " + SqlNames.quote(t.physicalName) + " WHERE id=?", id);
        opLog.log("DATA_DELETE", "TABLE", tableCode, id, "永久删除数据");
    }

    public List<Map<String, Object>> relationOptions(String tableCode, String fieldCode, String keyword, int limit,
                                                     String valueFieldCode) {
        SysDataTable t = tableService.requireTable(tableCode);
        SysDataField f = tableService.requireField(t.id, fieldCode);
        if (FieldType.of(f.fieldType) != FieldType.RELATION || !Integer.valueOf(1).equals(f.status)) {
            throw BizException.badRequest("字段不是可用的关联字段: " + fieldCode);
        }
        Map<String, Object> rel = jdbc.queryForMap(
                "SELECT pt.id AS target_table_id, pt.physical_name, r.display_field_ids, r.search_field_ids, "
                        + "tf.field_code AS target_field_code FROM sys_data_relation r "
                        + "JOIN sys_data_table pt ON r.target_table_id=pt.id "
                        + "JOIN sys_data_field tf ON r.target_field_id=tf.id WHERE r.field_id=?", f.id);
        String targetTableId = (String) rel.get("target_table_id");
        String targetPhysical = (String) rel.get("physical_name");
        String targetFieldCode = (String) rel.get("target_field_code");
        String selectedValueField = valueFieldCode == null || valueFieldCode.isBlank()
                ? targetFieldCode : valueFieldCode.trim();
        SysDataField valueField = tableService.fieldsOf(targetTableId).stream()
                .filter(field -> field.fieldCode.equals(selectedValueField))
                .findFirst().orElseThrow(() -> BizException.badRequest("关联取值字段不存在: " + selectedValueField));
        if (!Integer.valueOf(1).equals(valueField.status) || "is_deleted".equals(valueField.fieldCode)
                || FieldType.of(valueField.fieldType).isFileLike()) {
            throw BizException.badRequest("关联取值字段不可用: " + selectedValueField);
        }
        List<String> displayCodes = com.datahub.common.JsonUtil.toStringList((String) rel.get("display_field_ids"));
        if (displayCodes.isEmpty()) {
            displayCodes = List.of(selectedValueField);
        }
        List<String> searchCodes = com.datahub.common.JsonUtil.toStringList((String) rel.get("search_field_ids"));
        if (searchCodes.isEmpty()) {
            searchCodes = displayCodes;
        }
        LinkedHashSet<String> selectedCodes = new LinkedHashSet<>(displayCodes);
        selectedCodes.add(selectedValueField);
        String selectCols = selectedCodes.stream().map(SqlNames::quote)
                .reduce((a, b) -> a + "," + b).orElseThrow();
        StringBuilder sql = new StringBuilder("SELECT ").append(selectCols).append(" FROM ")
                .append(SqlNames.quote(targetPhysical)).append(" WHERE is_deleted=0");
        List<Object> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            String escaped = "%" + escapeLike(keyword.trim()) + "%";
            LinkedHashSet<String> keywordCodes = new LinkedHashSet<>(searchCodes);
            keywordCodes.add(selectedValueField);
            String or = keywordCodes.stream().map(code -> {
                params.add(escaped);
                return SqlNames.quote(code) + " LIKE ? ESCAPE '\\'";
            }).reduce((a, b) -> a + " OR " + b).orElseThrow();
            sql.append(" AND (").append(or).append(")");
        }
        sql.append(" LIMIT ?");
        params.add(Math.min(limit <= 0 ? 20 : limit, 100));
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), params.toArray());
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Object value = row.get(selectedValueField);
            if (value == null || value.toString().isBlank()) continue;
            result.add(Map.of("id", value.toString(), "display",
                    RelationHandler.joinDisplay(row, displayCodes)));
        }
        return result;
    }
}