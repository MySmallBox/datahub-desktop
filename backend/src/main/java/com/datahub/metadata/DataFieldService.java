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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class DataFieldService {

    private final DataTableService tableService;
    private final DataFieldMapper fieldMapper;
    private final DataRelationMapper relationMapper;
    private final DataIndexMapper indexMapper;
    private final SerialRuleMapper serialRuleMapper;
    private final DdlService ddl;
    private final OperationLogService opLog;
    private final JdbcTemplate jdbc;

    public DataFieldService(DataTableService tableService, DataFieldMapper fieldMapper,
                            DataRelationMapper relationMapper, DataIndexMapper indexMapper,
                            SerialRuleMapper serialRuleMapper, DdlService ddl,
                            OperationLogService opLog, JdbcTemplate jdbc) {
        this.tableService = tableService;
        this.fieldMapper = fieldMapper;
        this.relationMapper = relationMapper;
        this.indexMapper = indexMapper;
        this.serialRuleMapper = serialRuleMapper;
        this.ddl = ddl;
        this.opLog = opLog;
        this.jdbc = jdbc;
    }

    @Transactional
    public Object addField(String tableCode, FieldRequest req) {
        SysDataTable t = tableService.requireTable(tableCode);
        req.fieldCode = SqlNames.normalizeFieldCode(req.fieldCode);
        if (fieldMapper.selectCount(new QueryWrapper<SysDataField>()
                .eq("table_id", t.id).eq("field_code", req.fieldCode)) > 0) {
            throw BizException.conflict("字段编码已存在: " + req.fieldCode);
        }
        String now = Ids.now();
        int maxSort = tableService.fieldsOf(t.id).stream().mapToInt(f -> f.sortNo).max().orElse(0);
        SysDataField f = tableService.buildField(t, req, maxSort + 10, now);
        fieldMapper.insert(f);
        tableService.saveRelationAndSerial(t, f, req, now);
        ddl.addColumn(t.physicalName, f);
        if (Integer.valueOf(1).equals(f.isUnique)) {
            ddl.createIndex(t.physicalName, ddl.fieldIndexName(t.physicalName, f.fieldCode), List.of(f.fieldCode), true);
        }
        opLog.log("TABLE_ALTER", "TABLE", tableCode, t.id, "新增字段 " + f.fieldCode);
        return tableService.detail(tableCode);
    }

    @Transactional
    public Object update(String tableCode, String fieldCode, FieldUpdateRequest req) {
        SysDataTable t = tableService.requireTable(tableCode);
        SysDataField f = tableService.requireField(t.id, fieldCode);
        if (Integer.valueOf(1).equals(f.isSystem)) {
            throw BizException.forbidden("系统字段不允许修改: " + fieldCode);
        }
        if (isTableRelationOwner(f.id)) {
            throw BizException.forbidden("表关联维护字段不允许直接修改，请在表关联管理中操作: " + fieldCode);
        }
        String newCode = req.newFieldCode == null || req.newFieldCode.isBlank()
                ? f.fieldCode : SqlNames.normalizeFieldCode(req.newFieldCode);
        boolean codeChanged = !newCode.equals(f.fieldCode);
        if (codeChanged) {
            SqlNames.validateFieldCode(newCode);
            if (fieldMapper.selectCount(new QueryWrapper<SysDataField>()
                    .eq("table_id", t.id).eq("field_code", newCode)) > 0) {
                throw BizException.conflict("字段编码已存在: " + newCode);
            }
        }
        FieldType oldType = FieldType.of(f.fieldType);
        FieldType newType = req.fieldType == null ? oldType : FieldType.of(req.fieldType);
        Map<String, Object> newConfig = req.config != null ? req.config : JsonUtil.toMap(f.config);
        String oldPhysical = oldType.sqliteType(JsonUtil.toMap(f.config));
        String newPhysical = newType.sqliteType(newConfig);
        boolean physicalChanged = !oldPhysical.equals(newPhysical);
        boolean newRequired = req.required == null ? Integer.valueOf(1).equals(f.isRequired) : req.required;
        boolean newUnique = req.unique == null ? Integer.valueOf(1).equals(f.isUnique) : req.unique;
        if (newType == FieldType.SERIAL) {
            newUnique = true;
        }

        List<String> risks = new ArrayList<>();
        long affected = ddl.countRows(t.physicalName);
        if (codeChanged) {
            risks.add("字段编码将由 " + f.fieldCode + " 改为 " + newCode + "，物理列名同步修改");
            Integer viewRefs = jdbc.queryForObject("SELECT COUNT(*) FROM sys_view WHERE sql_text LIKE ?",
                    Integer.class, "%" + f.fieldCode + "%");
            if (viewRefs != null && viewRefs > 0) {
                risks.add("有 " + viewRefs + " 个视图 SQL 可能引用该字段名，需手动检查");
            }
        }
        if (physicalChanged) {
            long bad = countUnconvertible(t.physicalName, f.fieldCode, newType, newConfig);
            if (bad > 0) {
                throw BizException.badRequest("存在 " + bad + " 条历史数据无法转换为新类型，请先清理数据");
            }
            risks.add("字段物理类型由 " + oldPhysical + " 改为 " + newPhysical + "，将重建数据表（" + affected + " 条数据迁移）");
        } else if (oldType != newType) {
            risks.add("字段业务类型由 " + oldType + " 改为 " + newType + "，历史数据将按新类型校验");
        }
        if (newRequired && !Integer.valueOf(1).equals(f.isRequired)) {
            Long nulls = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote(t.physicalName)
                    + " WHERE is_deleted=0 AND (" + SqlNames.quote(f.fieldCode) + " IS NULL OR "
                    + SqlNames.quote(f.fieldCode) + " = '')", Long.class);
            if (nulls != null && nulls > 0) {
                throw BizException.badRequest("存在 " + nulls + " 条空值记录，不能设为必填，请先补全数据");
            }
            risks.add("设为必填后，新增/修改数据必须填写该字段");
        }
        if (newUnique && !Integer.valueOf(1).equals(f.isUnique)) {
            long dups = countDuplicateGroups(t.physicalName, List.of(f.fieldCode));
            if (dups > 0) {
                throw BizException.conflict("存在 " + dups + " 组重复值，不能设为唯一字段");
            }
            risks.add("设为唯一字段后，将创建唯一索引（仅对有效数据生效）");
        }
        boolean structural = codeChanged || physicalChanged
                || (newRequired && !Integer.valueOf(1).equals(f.isRequired))
                || (newUnique != Integer.valueOf(1).equals(f.isUnique));
        if (structural && !Boolean.TRUE.equals(req.confirm)) {
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("needConfirm", true);
            report.put("affectedRows", affected);
            report.put("risks", risks);
            return report;
        }

        String now = Ids.now();
        if (physicalChanged) {
            dropAllIndexes(t);
            List<SysDataField> newFields = new ArrayList<>();
            Map<String, String> selects = new HashMap<>();
            for (SysDataField old : tableService.fieldsOf(t.id)) {
                if (old.id.equals(f.id)) {
                    SysDataField nf = copy(old);
                    nf.fieldType = newType.name();
                    nf.config = JsonUtil.toJson(newConfig);
                    newFields.add(nf);
                    selects.put(nf.fieldCode, "CAST(" + SqlNames.quote(old.fieldCode) + " AS " + newPhysical + ")");
                } else {
                    newFields.add(old);
                }
            }
            ddl.rebuildTable(t.physicalName, newFields, selects, false);
            rebuildIndexes(t, newFields);
        } else if (codeChanged) {
            ddl.renameColumn(t.physicalName, f.fieldCode, newCode);
            if (Integer.valueOf(1).equals(f.isUnique)) {
                ddl.dropIndex(ddl.fieldIndexName(t.physicalName, f.fieldCode));
            }
            renameInIndexes(t, f.fieldCode, newCode);
            renameReferences(t, f, newCode);
            if (newUnique) {
                ddl.createIndex(t.physicalName, ddl.fieldIndexName(t.physicalName, newCode), List.of(newCode), true);
            }
        } else {
            if (newUnique && !Integer.valueOf(1).equals(f.isUnique)) {
                ddl.createIndex(t.physicalName, ddl.fieldIndexName(t.physicalName, f.fieldCode), List.of(f.fieldCode), true);
            }
            if (!newUnique && Integer.valueOf(1).equals(f.isUnique)) {
                ddl.dropIndex(ddl.fieldIndexName(t.physicalName, f.fieldCode));
            }
        }

        if (req.fieldName != null && !req.fieldName.isBlank()) {
            f.fieldName = req.fieldName;
        }
        f.fieldCode = newCode;
        f.fieldType = newType.name();
        if (req.description != null) {
            f.description = req.description;
        }
        f.isRequired = newRequired ? 1 : 0;
        f.isUnique = newUnique ? 1 : 0;
        if (req.defaultValue != null) {
            f.defaultValue = req.defaultValue;
        }
        if (req.sortNo != null) {
            f.sortNo = req.sortNo;
        }
        if (req.status != null) {
            f.status = req.status;
        }
        f.config = JsonUtil.toJson(newConfig);
        f.updateTime = now;
        fieldMapper.updateById(f);

        if (newType == FieldType.RELATION && req.relation != null) {
            relationMapper.delete(new QueryWrapper<SysDataRelation>().eq("field_id", f.id));
            FieldRequest fr = new FieldRequest();
            fr.relation = req.relation;
            tableService.saveRelationAndSerial(t, f, fr, now);
        }
        if (newType != FieldType.RELATION) {
            relationMapper.delete(new QueryWrapper<SysDataRelation>().eq("field_id", f.id));
        }
        if (newType == FieldType.SERIAL && req.serial != null) {
            serialRuleMapper.delete(new QueryWrapper<SysSerialRule>().eq("field_id", f.id));
            FieldRequest fr = new FieldRequest();
            fr.serial = req.serial;
            tableService.saveRelationAndSerial(t, f, fr, now);
        }
        opLog.log("TABLE_ALTER", "TABLE", tableCode, t.id, "修改字段 " + fieldCode + " → " + newCode);
        return tableService.detail(tableCode);
    }

    @Transactional
    public Object delete(String tableCode, String fieldCode, boolean confirm) {
        SysDataTable t = tableService.requireTable(tableCode);
        SysDataField f = tableService.requireField(t.id, fieldCode);
        if (Integer.valueOf(1).equals(f.isSystem)) {
            throw BizException.forbidden("系统字段不允许删除: " + fieldCode);
        }
        if (isTableRelationOwner(f.id)) {
            throw BizException.forbidden("表关联维护字段不允许直接删除，请先删除对应表关联: " + fieldCode);
        }
        Integer refs = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_data_relation WHERE target_field_id=? OR display_field_ids LIKE ?",
                Integer.class, f.id, "%\"" + fieldCode + "\"%");
        if (refs != null && refs > 0) {
            throw BizException.conflict("该字段被 " + refs + " 个关联字段引用，无法删除");
        }
        Long nonNull = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote(t.physicalName)
                + " WHERE is_deleted=0 AND " + SqlNames.quote(fieldCode) + " IS NOT NULL", Long.class);
        if (!confirm) {
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("needConfirm", true);
            report.put("affectedRows", nonNull == null ? 0 : nonNull);
            report.put("risks", List.of("删除字段将重建数据表，历史数据备份保留在备份表中",
                    "该字段现有 " + (nonNull == null ? 0 : nonNull) + " 条非空数据"));
            return report;
        }
        dropAllIndexes(t);
        List<SysDataField> remaining = tableService.fieldsOf(t.id).stream()
                .filter(x -> !x.id.equals(f.id)).toList();
        ddl.rebuildTable(t.physicalName, remaining, Map.of(), true);
        rebuildIndexes(t, remaining);
        relationMapper.delete(new QueryWrapper<SysDataRelation>().eq("field_id", f.id));
        serialRuleMapper.delete(new QueryWrapper<SysSerialRule>().eq("field_id", f.id));
        jdbc.update("DELETE FROM sys_form_layout_item WHERE field_id=?", f.id);
        jdbc.update("DELETE FROM sys_list_layout_item WHERE field_id=?", f.id);
        fieldMapper.deleteById(f.id);
        opLog.log("TABLE_ALTER", "TABLE", tableCode, t.id, "删除字段 " + fieldCode);
        return tableService.detail(tableCode);
    }

    private boolean isTableRelationOwner(String fieldId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_table_relation WHERE owner_field_id=?", Integer.class, fieldId);
        return count != null && count > 0;
    }

    private SysDataField copy(SysDataField src) {
        SysDataField f = new SysDataField();
        f.id = src.id;
        f.tableId = src.tableId;
        f.fieldName = src.fieldName;
        f.fieldCode = src.fieldCode;
        f.description = src.description;
        f.fieldType = src.fieldType;
        f.isRequired = src.isRequired;
        f.isUnique = src.isUnique;
        f.defaultValue = src.defaultValue;
        f.status = src.status;
        f.sortNo = src.sortNo;
        f.isSystem = src.isSystem;
        f.config = src.config;
        f.createTime = src.createTime;
        f.updateTime = src.updateTime;
        return f;
    }

    private long countUnconvertible(String physicalName, String fieldCode, FieldType target, Map<String, Object> config) {
        if (target != FieldType.NUMBER && !target.isDateLike()) {
            return 0;
        }
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT " + SqlNames.quote(fieldCode) + " AS v FROM "
                + SqlNames.quote(physicalName) + " WHERE is_deleted=0 AND " + SqlNames.quote(fieldCode) + " IS NOT NULL");
        long bad = 0;
        for (Map<String, Object> row : rows) {
            String v = String.valueOf(row.get("v")).trim();
            if (v.isEmpty()) {
                continue;
            }
            if (!canConvert(v, target)) {
                bad++;
            }
        }
        return bad;
    }

    private boolean canConvert(String v, FieldType target) {
        try {
            if (target == FieldType.NUMBER) {
                new BigDecimal(v);
                return true;
            }
            if (target == FieldType.DATE) {
                LocalDate.parse(v, DateTimeFormatter.ofPattern("yyyy-MM-dd"));
                return true;
            }
            if (target == FieldType.DATETIME) {
                LocalDateTime.parse(v, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
                return true;
            }
            if (target == FieldType.TIME) {
                LocalTime.parse(v, DateTimeFormatter.ofPattern("HH:mm:ss"));
                return true;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private long countDuplicateGroups(String physicalName, List<String> fieldCodes) {
        String cols = fieldCodes.stream().map(SqlNames::quote).reduce((a, b) -> a + "," + b).orElseThrow();
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM (SELECT " + cols + " FROM " + SqlNames.quote(physicalName)
                + " WHERE is_deleted=0 GROUP BY " + cols + " HAVING COUNT(*) > 1)", Long.class);
        return n == null ? 0 : n;
    }

    void dropAllIndexes(SysDataTable t) {
        for (SysDataField f : tableService.fieldsOf(t.id)) {
            if (Integer.valueOf(1).equals(f.isUnique) && Integer.valueOf(0).equals(f.isSystem)) {
                ddl.dropIndex(ddl.fieldIndexName(t.physicalName, f.fieldCode));
            }
        }
        for (SysDataIndex idx : indexMapper.selectList(new QueryWrapper<SysDataIndex>().eq("table_id", t.id))) {
            ddl.dropIndex(idx.indexName);
        }
    }

    void rebuildIndexes(SysDataTable t, List<SysDataField> fields) {
        for (SysDataField f : fields) {
            if (Integer.valueOf(1).equals(f.isUnique) && Integer.valueOf(0).equals(f.isSystem)) {
                ddl.createIndex(t.physicalName, ddl.fieldIndexName(t.physicalName, f.fieldCode), List.of(f.fieldCode), true);
            }
        }
        for (SysDataIndex idx : indexMapper.selectList(new QueryWrapper<SysDataIndex>().eq("table_id", t.id))) {
            ddl.createIndex(t.physicalName, idx.indexName, JsonUtil.toStringList(idx.fieldCodes), Integer.valueOf(1).equals(idx.isUnique));
        }
    }

    private void renameInIndexes(SysDataTable t, String oldCode, String newCode) {
        for (SysDataIndex idx : indexMapper.selectList(new QueryWrapper<SysDataIndex>().eq("table_id", t.id))) {
            List<String> codes = JsonUtil.toStringList(idx.fieldCodes);
            if (codes.contains(oldCode)) {
                ddl.dropIndex(idx.indexName);
                List<String> updated = codes.stream().map(c -> c.equals(oldCode) ? newCode : c).toList();
                idx.fieldCodes = JsonUtil.toJson(updated);
                idx.updateTime = Ids.now();
                indexMapper.updateById(idx);
                ddl.createIndex(t.physicalName, idx.indexName, updated, Integer.valueOf(1).equals(idx.isUnique));
            }
        }
    }

    private void renameReferences(SysDataTable t, SysDataField f, String newCode) {
        String oldCode = f.fieldCode;
        List<String> layoutIds = jdbc.queryForList("SELECT id FROM sys_list_layout WHERE table_id=?", String.class, t.id);
        for (String layoutId : layoutIds) {
            jdbc.update("UPDATE sys_list_layout SET default_sort = REPLACE(default_sort, ?, ?), " +
                    "keyword_fields = REPLACE(keyword_fields, ?, ?) WHERE id=?",
                    "\"" + oldCode + "\"", "\"" + newCode + "\"", "\"" + oldCode + "\"", "\"" + newCode + "\"", layoutId);
        }
        List<String> relationFieldIds = jdbc.queryForList(
                "SELECT field_id FROM sys_data_relation WHERE target_field_id=? OR display_field_ids LIKE ?",
                String.class, f.id, "%" + oldCode + "%");
        for (String rfId : relationFieldIds) {
            jdbc.update("UPDATE sys_list_layout_item SET display_field_code=? WHERE field_id=? AND display_field_code=?",
                    newCode, rfId, oldCode);
        }
        jdbc.update("UPDATE sys_data_relation SET display_field_ids = REPLACE(display_field_ids, ?, ?), " +
                "list_field_ids = REPLACE(list_field_ids, ?, ?), search_field_ids = REPLACE(search_field_ids, ?, ?) " +
                "WHERE display_field_ids LIKE ? OR list_field_ids LIKE ? OR search_field_ids LIKE ?",
                "\"" + oldCode + "\"", "\"" + newCode + "\"",
                "\"" + oldCode + "\"", "\"" + newCode + "\"",
                "\"" + oldCode + "\"", "\"" + newCode + "\"",
                "%" + oldCode + "%", "%" + oldCode + "%", "%" + oldCode + "%");
        jdbc.update("UPDATE sys_report SET group_config = REPLACE(group_config, ?, ?), " +
                "metric_config = REPLACE(metric_config, ?, ?), sort_config = REPLACE(sort_config, ?, ?), " +
                "filter_config = REPLACE(filter_config, ?, ?) WHERE source_type='TABLE' AND source_id=?",
                "\"fieldCode\":\"" + oldCode + "\"", "\"fieldCode\":\"" + newCode + "\"",
                "\"fieldCode\":\"" + oldCode + "\"", "\"fieldCode\":\"" + newCode + "\"",
                "\"fieldCode\":\"" + oldCode + "\"", "\"fieldCode\":\"" + newCode + "\"",
                "\"fieldCode\":\"" + oldCode + "\"", "\"fieldCode\":\"" + newCode + "\"", t.id);
    }
}