package com.datahub.metadata;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.engine.FieldType;
import com.datahub.engine.SqlNames;
import com.datahub.metadata.dto.TableDtos.*;
import com.datahub.metadata.entity.*;
import com.datahub.metadata.mapper.*;
import com.datahub.system.OperationLogService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class DataTableService {

    private final DataTableMapper tableMapper;
    private final DataFieldMapper fieldMapper;
    private final DataRelationMapper relationMapper;
    private final DataIndexMapper indexMapper;
    private final SerialRuleMapper serialRuleMapper;
    private final DdlService ddl;
    private final OperationLogService opLog;
    private final JdbcTemplate jdbc;

    public DataTableService(DataTableMapper tableMapper, DataFieldMapper fieldMapper,
                            DataRelationMapper relationMapper, DataIndexMapper indexMapper,
                            SerialRuleMapper serialRuleMapper, DdlService ddl,
                            OperationLogService opLog, JdbcTemplate jdbc) {
        this.tableMapper = tableMapper;
        this.fieldMapper = fieldMapper;
        this.relationMapper = relationMapper;
        this.indexMapper = indexMapper;
        this.serialRuleMapper = serialRuleMapper;
        this.ddl = ddl;
        this.opLog = opLog;
        this.jdbc = jdbc;
    }

    public SysDataTable requireTable(String code) {
        SysDataTable t = tableMapper.selectOne(new QueryWrapper<SysDataTable>().eq("table_code", code));
        if (t == null) {
            throw BizException.notFound("数据表不存在: " + code);
        }
        return t;
    }

    public SysDataTable requireTableById(String id) {
        SysDataTable t = tableMapper.selectById(id);
        if (t == null) {
            throw BizException.notFound("数据表不存在: " + id);
        }
        return t;
    }

    public List<SysDataField> fieldsOf(String tableId) {
        return fieldMapper.selectList(new QueryWrapper<SysDataField>()
                .eq("table_id", tableId).orderByAsc("sort_no"));
    }

    public SysDataField requireField(String tableId, String fieldCode) {
        SysDataField f = fieldMapper.selectOne(new QueryWrapper<SysDataField>()
                .eq("table_id", tableId).eq("field_code", fieldCode));
        if (f == null) {
            throw BizException.notFound("字段不存在: " + fieldCode);
        }
        return f;
    }

    public List<SysDataTable> list() {
        return tableMapper.selectList(new QueryWrapper<SysDataTable>().orderByAsc("create_time"));
    }

    public Map<String, Object> detail(String code) {
        SysDataTable t = requireTable(code);
        List<Map<String, Object>> fields = new ArrayList<>();
        for (SysDataField f : fieldsOf(t.id)) {
            Map<String, Object> fm = new LinkedHashMap<>();
            fm.put("field", f);
            fm.put("tableRelationManaged", TableRelationService.isManagedField(f));
            if (FieldType.of(f.fieldType) == FieldType.RELATION) {
                fm.put("relation", relationDetail(f.id));
            }
            if (FieldType.of(f.fieldType) == FieldType.SERIAL) {
                fm.put("serial", serialRuleMapper.selectOne(new QueryWrapper<SysSerialRule>().eq("field_id", f.id)));
            }
            fields.add(fm);
        }
        List<SysDataIndex> indexes = indexMapper.selectList(new QueryWrapper<SysDataIndex>().eq("table_id", t.id));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("table", t);
        result.put("fields", fields);
        result.put("indexes", indexes);
        result.put("dataRows", ddl.countRows(t.physicalName));
        return result;
    }

    public Map<String, Object> relationDetail(String fieldId) {
        SysDataRelation r = relationMapper.selectOne(new QueryWrapper<SysDataRelation>().eq("field_id", fieldId));
        if (r == null) {
            return null;
        }
        SysDataTable target = tableMapper.selectById(r.targetTableId);
        SysDataField targetField = fieldMapper.selectById(r.targetFieldId);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.id);
        m.put("targetTableCode", target != null ? target.tableCode : null);
        m.put("targetFieldCode", targetField != null ? targetField.fieldCode : null);
        m.put("displayFieldCodes", JsonUtil.toStringList(r.displayFieldIds));
        m.put("searchFieldCodes", JsonUtil.toStringList(r.searchFieldIds));
        m.put("onDelete", r.onDelete);
        return m;
    }

    @Transactional
    public Map<String, Object> create(CreateTableRequest req) {
        if (req.tableName == null || req.tableName.isBlank()) {
            throw BizException.badRequest("表名称不能为空");
        }
        req.tableCode = req.tableCode == null ? null : req.tableCode.trim().toUpperCase();
        SqlNames.validateTableCode(req.tableCode);
        if (tableMapper.selectCount(new QueryWrapper<SysDataTable>().eq("table_code", req.tableCode)) > 0) {
            throw BizException.conflict("表编码已存在: " + req.tableCode);
        }
        String now = Ids.now();
        SysDataTable t = new SysDataTable();
        t.id = Ids.uuid();
        t.tableName = req.tableName;
        t.tableCode = req.tableCode;
        t.physicalName = SqlNames.physicalTableName(req.tableCode);
        t.description = req.description;
        t.status = 1;
        t.createTime = now;
        t.updateTime = now;
        tableMapper.insert(t);

        List<SysDataField> allFields = new ArrayList<>(systemFields(t.id, now));
        Set<String> codes = new HashSet<>();
        allFields.forEach(f -> codes.add(f.fieldCode));
        List<FieldRequest> userFieldReqs = req.fields == null ? List.of() : req.fields;
        int sort = 10;
        for (FieldRequest fr : userFieldReqs) {
            SysDataField f = buildField(t, fr, sort += 10, now);
            if (!codes.add(f.fieldCode)) {
                throw BizException.badRequest("字段编码重复: " + f.fieldCode);
            }
            allFields.add(f);
        }
        for (SysDataField f : allFields) {
            fieldMapper.insert(f);
        }
        int sysCount = allFields.size() - userFieldReqs.size();
        for (int i = 0; i < userFieldReqs.size(); i++) {
            saveRelationAndSerial(t, allFields.get(sysCount + i), userFieldReqs.get(i), now);
        }
        ddl.createPhysicalTable(t.physicalName, allFields);
        for (SysDataField f : allFields) {
            if (Integer.valueOf(1).equals(f.isUnique) && Integer.valueOf(0).equals(f.isSystem)) {
                ddl.createIndex(t.physicalName, ddl.fieldIndexName(t.physicalName, f.fieldCode),
                        List.of(f.fieldCode), true);
            }
        }
        opLog.log("TABLE_CREATE", "TABLE", t.tableCode, t.id, "创建数据表 " + t.tableName);
        return detail(t.tableCode);
    }

    private List<SysDataField> systemFields(String tableId, String now) {
        List<SysDataField> list = new ArrayList<>();
        String[][] defs = {
                {"id", "主键", "TEXT", "1"},
                {"create_time", "创建时间", "DATETIME", "1"},
                {"update_time", "修改时间", "DATETIME", "1"},
                {"create_by", "创建人", "TEXT", "0"},
                {"update_by", "修改人", "TEXT", "0"},
                {"is_deleted", "删除标记", "NUMBER", "1"}
        };
        int sort = 900;
        for (String[] d : defs) {
            SysDataField f = new SysDataField();
            f.id = Ids.uuid();
            f.tableId = tableId;
            f.fieldCode = d[0];
            f.fieldName = d[1];
            f.fieldType = d[2];
            f.isRequired = Integer.parseInt(d[3]);
            f.isUnique = "id".equals(d[0]) ? 1 : 0;
            f.status = 1;
            f.sortNo = sort += 10;
            f.isSystem = 1;
            f.defaultValue = "is_deleted".equals(d[0]) ? "0" : null;
            f.config = "is_deleted".equals(d[0]) ? "{\"scale\":0}" : null;
            f.createTime = now;
            f.updateTime = now;
            list.add(f);
        }
        return list;
    }

    SysDataField buildField(SysDataTable t, FieldRequest fr, int sort, String now) {
        if (fr.fieldName == null || fr.fieldName.isBlank()) {
            throw BizException.badRequest("字段名称不能为空");
        }
        fr.fieldCode = SqlNames.normalizeFieldCode(fr.fieldCode);
        SqlNames.validateFieldCode(fr.fieldCode);
        FieldType type = FieldType.of(fr.fieldType);
        SysDataField f = new SysDataField();
        f.id = Ids.uuid();
        f.tableId = t.id;
        f.fieldName = fr.fieldName;
        f.fieldCode = fr.fieldCode;
        f.description = fr.description;
        f.fieldType = type.name();
        f.isRequired = Boolean.TRUE.equals(fr.required) ? 1 : 0;
        f.isUnique = Boolean.TRUE.equals(fr.unique) || type == FieldType.SERIAL ? 1 : 0;
        f.defaultValue = fr.defaultValue;
        f.status = fr.status == null ? 1 : fr.status;
        f.sortNo = fr.sortNo == null ? sort : fr.sortNo;
        f.isSystem = 0;
        f.config = fr.config == null ? defaultConfig(type) : JsonUtil.toJson(fr.config);
        f.createTime = now;
        f.updateTime = now;
        return f;
    }

    String defaultConfig(FieldType type) {
        return switch (type) {
            case TEXT -> "{\"maxLength\":255}";
            case TEXTAREA -> "{\"maxLength\":2000,\"allowLineBreak\":true}";
            case NUMBER -> "{\"decimal\":false,\"scale\":0,\"allowNegative\":true}";
            case IMAGE -> "{\"maxSizeMB\":10,\"maxCount\":5,\"accept\":[\"jpg\",\"jpeg\",\"png\",\"webp\"]}";
            case FILE -> "{\"maxSizeMB\":50,\"maxCount\":5,\"accept\":[]}";
            default -> "{}";
        };
    }

    void saveRelationAndSerial(SysDataTable t, SysDataField f, FieldRequest fr, String now) {
        FieldType type = FieldType.of(f.fieldType);
        if (type == FieldType.RELATION) {
            if (fr.relation == null || fr.relation.targetTableCode == null) {
                throw BizException.badRequest("关联字段必须配置关联目标表: " + f.fieldCode);
            }
            SysDataTable target = requireTable(fr.relation.targetTableCode);
            String targetFieldCode = fr.relation.targetFieldCode == null ? "id" : fr.relation.targetFieldCode;
            SysDataField targetField = requireField(target.id, targetFieldCode);
            boolean uniqueOk = Integer.valueOf(1).equals(targetField.isUnique) || "id".equals(targetField.fieldCode);
            if (!uniqueOk || !Integer.valueOf(1).equals(targetField.isRequired)) {
                throw BizException.badRequest("关联目标字段必须为必填且唯一的字段: " + targetFieldCode);
            }
            List<String> displayCodes = fr.relation.displayFieldCodes == null || fr.relation.displayFieldCodes.isEmpty()
                    ? List.of(targetFieldCode) : fr.relation.displayFieldCodes;
            for (String dc : displayCodes) {
                requireField(target.id, dc);
            }
            String onDelete = fr.relation.onDelete == null ? "RESTRICT" : fr.relation.onDelete;
            if (!List.of("RESTRICT", "SET_NULL", "CASCADE").contains(onDelete)) {
                throw BizException.badRequest("非法删除策略: " + onDelete);
            }
            if ("SET_NULL".equals(onDelete) && Integer.valueOf(1).equals(f.isRequired)) {
                throw BizException.badRequest("SET_NULL 策略要求关联字段允许为空");
            }
            SysDataRelation r = new SysDataRelation();
            r.id = Ids.uuid();
            r.fieldId = f.id;
            r.targetTableId = target.id;
            r.targetFieldId = targetField.id;
            r.displayFieldIds = JsonUtil.toJson(displayCodes);
            r.searchFieldIds = JsonUtil.toJson(fr.relation.searchFieldCodes == null ? List.of() : fr.relation.searchFieldCodes);
            r.onDelete = onDelete;
            r.createTime = now;
            r.updateTime = now;
            relationMapper.insert(r);
        }
        if (type == FieldType.SERIAL) {
            SerialRequest sr = fr.serial == null ? new SerialRequest() : fr.serial;
            SysSerialRule rule = new SysSerialRule();
            rule.id = Ids.uuid();
            rule.fieldId = f.id;
            rule.prefix = sr.prefix == null ? "" : sr.prefix;
            rule.dateFormat = sr.dateFormat == null ? "yyyyMMdd" : sr.dateFormat;
            rule.seqDigits = sr.seqDigits == null ? 4 : sr.seqDigits;
            rule.resetRule = sr.resetRule == null ? "DAILY" : sr.resetRule;
            if (!List.of("DAILY", "MONTHLY", "YEARLY", "NEVER").contains(rule.resetRule)) {
                throw BizException.badRequest("非法重置规则: " + rule.resetRule);
            }
            rule.allowManual = Boolean.TRUE.equals(sr.allowManual) ? 1 : 0;
            rule.createTime = now;
            rule.updateTime = now;
            serialRuleMapper.insert(rule);
        }
    }

    @Transactional
    public void update(String code, UpdateTableRequest req) {
        SysDataTable t = requireTable(code);
        if (req.tableName != null && !req.tableName.isBlank()) {
            t.tableName = req.tableName;
        }
        if (req.description != null) {
            t.description = req.description;
        }
        if (req.status != null) {
            t.status = req.status;
        }
        t.updateTime = Ids.now();
        tableMapper.updateById(t);
        opLog.log("TABLE_ALTER", "TABLE", code, t.id, "修改数据表属性");
    }

    void deleteSerialRule(String fieldId) {
        jdbc.update("DELETE FROM sys_serial_counter WHERE rule_id IN (SELECT id FROM sys_serial_rule WHERE field_id=?)", fieldId);
        serialRuleMapper.delete(new QueryWrapper<SysSerialRule>().eq("field_id", fieldId));
    }

    @Transactional
    public Object delete(String code, boolean confirm) {
        SysDataTable t = requireTable(code);
        List<String> deps = new ArrayList<>();
        List<Map<String, Object>> refs = jdbc.queryForList(
                "SELECT f.field_code, ft.table_code FROM sys_data_relation r " +
                        "JOIN sys_data_field f ON r.field_id = f.id " +
                        "JOIN sys_data_table ft ON f.table_id = ft.id " +
                        "WHERE r.target_table_id = ?", t.id);
        for (Map<String, Object> ref : refs) {
            deps.add("数据表 " + ref.get("table_code") + " 的关联字段 " + ref.get("field_code"));
        }
        List<Map<String, Object>> tableRelations = jdbc.queryForList(
                "SELECT r.id, s.table_code AS source_code, t.table_code AS target_code " +
                        "FROM sys_table_relation r " +
                        "JOIN sys_data_table s ON r.source_table_id=s.id " +
                        "JOIN sys_data_table t ON r.target_table_id=t.id " +
                        "WHERE r.source_table_id=? OR r.target_table_id=?", t.id, t.id);
        for (Map<String, Object> relation : tableRelations) {
            deps.add("表关联 " + relation.get("source_code") + " → " + relation.get("target_code"));
        }
        Integer menus = jdbc.queryForObject("SELECT COUNT(*) FROM sys_menu WHERE target_type='TABLE' AND target_id=?",
                Integer.class, t.id);
        if (menus != null && menus > 0) {
            deps.add("菜单（" + menus + " 个）");
        }
        Integer reports = jdbc.queryForObject("SELECT COUNT(*) FROM sys_report WHERE source_type='TABLE' AND source_id=?",
                Integer.class, t.id);
        if (reports != null && reports > 0) {
            deps.add("统计报表（" + reports + " 个）");
        }
        Integer views = jdbc.queryForObject("SELECT COUNT(*) FROM sys_view WHERE sql_text LIKE ?",
                Integer.class, "%" + t.physicalName + "%");
        if (views != null && views > 0) {
            deps.add("SQL 视图（" + views + " 个）");
        }
        Integer mappings = jdbc.queryForObject("SELECT COUNT(*) FROM sys_view_write_mapping WHERE target_table_id=?",
                Integer.class, t.id);
        if (mappings != null && mappings > 0) {
            deps.add("视图写入映射（" + mappings + " 个）");
        }
        if (!deps.isEmpty()) {
            throw BizException.conflict("该数据表被引用，无法删除：" + String.join("；", deps));
        }
        long rows = ddl.countRows(t.physicalName);
        if (!confirm) {
            return Map.of("needConfirm", true, "dataRows", rows,
                    "message", "删除后业务数据（" + rows + " 条）将一并删除，且不可恢复");
        }
        for (SysDataField f : fieldsOf(t.id)) {
            if (Integer.valueOf(1).equals(f.isUnique) && Integer.valueOf(0).equals(f.isSystem)) {
                ddl.dropIndex(ddl.fieldIndexName(t.physicalName, f.fieldCode));
            }
        }
        for (SysDataIndex idx : indexMapper.selectList(new QueryWrapper<SysDataIndex>().eq("table_id", t.id))) {
            ddl.dropIndex(idx.indexName);
        }
        ddl.dropPhysicalTable(t.physicalName);
        jdbc.update("DELETE FROM sys_form_layout_item WHERE layout_id IN (SELECT id FROM sys_form_layout WHERE table_id=?)", t.id);
        jdbc.update("DELETE FROM sys_form_layout WHERE table_id=?", t.id);
        jdbc.update("DELETE FROM sys_list_layout_item WHERE layout_id IN (SELECT id FROM sys_list_layout WHERE table_id=?)", t.id);
        jdbc.update("DELETE FROM sys_list_layout WHERE table_id=?", t.id);
        jdbc.update("DELETE FROM sys_table_button WHERE table_id=?", t.id);
        jdbc.update("DELETE FROM sys_detail_layout WHERE table_id=?", t.id);
        jdbc.update("DELETE FROM sys_import_export_template WHERE table_id=?", t.id);
        for (SysDataField f : fieldsOf(t.id)) {
            jdbc.update("DELETE FROM sys_data_relation WHERE field_id=?", f.id);
            deleteSerialRule(f.id);
        }
        fieldMapper.delete(new QueryWrapper<SysDataField>().eq("table_id", t.id));
        indexMapper.delete(new QueryWrapper<SysDataIndex>().eq("table_id", t.id));
        tableMapper.deleteById(t.id);
        opLog.log("TABLE_DELETE", "TABLE", code, t.id, "删除数据表及 " + rows + " 条数据");
        return Map.of("deleted", true);
    }
}