package com.datahub.metadata;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.engine.FieldType;
import com.datahub.engine.SqlNames;
import com.datahub.metadata.dto.TableDtos.FieldRequest;
import com.datahub.metadata.dto.TableDtos.RelationRequest;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.metadata.entity.SysDataTable;
import com.datahub.metadata.entity.SysTableRelation;
import com.datahub.metadata.mapper.TableRelationMapper;
import com.datahub.system.OperationLogService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class TableRelationService {
    private final DataTableService tableService;
    private final DataFieldService fieldService;
    private final TableRelationMapper relationMapper;
    private final OperationLogService opLog;
    private final JdbcTemplate jdbc;

    public TableRelationService(DataTableService tableService, DataFieldService fieldService,
                                TableRelationMapper relationMapper, OperationLogService opLog, JdbcTemplate jdbc) {
        this.tableService = tableService;
        this.fieldService = fieldService;
        this.relationMapper = relationMapper;
        this.opLog = opLog;
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> list(String tableCode) {
        SysDataTable table = tableService.requireTable(tableCode);
        return relationsOf(tableCode).stream().map(r -> summarize(r, table.id)).toList();
    }

    public List<SysTableRelation> relationsOf(String tableCode) {
        SysDataTable table = tableService.requireTable(tableCode);
        return relationMapper.selectList(new QueryWrapper<SysTableRelation>()
                .and(w -> w.eq("source_table_id", table.id).or().eq("target_table_id", table.id))
                .orderByAsc("create_time"));
    }

    @Transactional
    public Map<String, Object> create(String tableCode, Map<String, Object> payload) {
        SysDataTable source = tableService.requireTable(tableCode);
        String targetCode = String.valueOf(payload.getOrDefault("targetTableCode", "")).trim().toUpperCase();
        SysDataTable target = tableService.requireTable(targetCode);
        if (source.id.equals(target.id)) {
            throw BizException.badRequest("关联表不能是当前表自身");
        }
        String type = String.valueOf(payload.getOrDefault("relationType", ""));
        if (!List.of("ONE_TO_ONE", "ONE_TO_MANY").contains(type)) {
            throw BizException.badRequest("关联类型必须为 ONE_TO_ONE 或 ONE_TO_MANY");
        }
        QueryWrapper<SysTableRelation> duplicate = new QueryWrapper<SysTableRelation>()
                .eq("relation_type", type)
                .and(w -> {
                    w.eq("source_table_id", source.id).eq("target_table_id", target.id);
                    if ("ONE_TO_ONE".equals(type)) {
                        w.or().eq("source_table_id", target.id).eq("target_table_id", source.id);
                    }
                });
        if (relationMapper.selectCount(duplicate) > 0) {
            throw BizException.conflict("该表关联已存在");
        }

        SysDataTable owner = "ONE_TO_ONE".equals(type) ? source : target;
        SysDataTable other = "ONE_TO_ONE".equals(type) ? target : source;
        SysDataField targetField = requireTargetField(other,
                Objects.toString(payload.getOrDefault("targetFieldCode", "id"), "id"));
        String selectedFieldCode = SqlNames.normalizeFieldCode(
                Objects.toString(payload.get("ownerFieldCode"), ""));
        SysDataField ownerField;
        boolean managedField;
        if (selectedFieldCode.isEmpty()) {
            String fieldCode = generatedFieldCode(owner, other.tableCode);
            FieldRequest request = new FieldRequest();
            request.fieldName = "关联" + other.tableName;
            request.fieldCode = fieldCode;
            request.fieldType = "RELATION";
            request.description = "由表关联管理自动维护";
            request.required = false;
            request.unique = "ONE_TO_ONE".equals(type);
            request.config = Map.of("tableRelationManaged", true);
            RelationRequest relation = new RelationRequest();
            relation.targetTableCode = other.tableCode;
            relation.targetFieldCode = targetField.fieldCode;
            relation.displayFieldCodes = List.of(defaultDisplayField(other));
            relation.onDelete = "RESTRICT";
            request.relation = relation;
            fieldService.addField(owner.tableCode, request);
            ownerField = tableService.requireField(owner.id, fieldCode);
            managedField = true;
        } else {
            ownerField = tableService.requireField(owner.id, selectedFieldCode);
            validateOwnerField(ownerField, other, targetField, type, null);
            managedField = false;
        }

        String now = Ids.now();
        SysTableRelation entity = new SysTableRelation();
        entity.id = Ids.uuid();
        entity.sourceTableId = source.id;
        entity.targetTableId = target.id;
        entity.relationType = type;
        entity.ownerFieldId = ownerField.id;
        entity.displayConfig = JsonUtil.toJson(List.of());
        entity.childConfig = JsonUtil.toJson(List.of());
        entity.managedField = managedField ? 1 : 0;
        entity.createTime = now;
        entity.updateTime = now;
        relationMapper.insert(entity);
        opLog.log("TABLE_ALTER", "TABLE", tableCode, source.id,
                "新增" + ("ONE_TO_ONE".equals(type) ? "一对一" : "一对多") + "表关联 " + targetCode);
        return summarize(entity, source.id);
    }

    @Transactional
    public Map<String, Object> updateOwnerField(String tableCode, String relationId, Map<String, Object> payload) {
        SysDataTable current = tableService.requireTable(tableCode);
        SysTableRelation entity = requireRelation(relationId, current.id);
        String fieldCode = SqlNames.normalizeFieldCode(Objects.toString(payload.get("ownerFieldCode"), ""));
        if (fieldCode.isEmpty()) {
            throw BizException.badRequest("请选择关联维护字段");
        }
        SysDataTable source = tableService.requireTableById(entity.sourceTableId);
        SysDataTable target = tableService.requireTableById(entity.targetTableId);
        SysDataTable owner = tableService.requireTableById("ONE_TO_ONE".equals(entity.relationType)
                ? source.id : target.id);
        SysDataTable other = "ONE_TO_ONE".equals(entity.relationType) ? target : source;
        SysDataField previous = tableService.fieldsOf(owner.id).stream()
                .filter(field -> field.id.equals(entity.ownerFieldId)).findFirst()
                .orElseThrow(() -> BizException.conflict("原关联维护字段不存在: " + relationId));
        Map<String, Object> previousRelation = tableService.relationDetail(previous.id);
        String previousTargetFieldCode = previousRelation == null ? "id"
                : Objects.toString(previousRelation.get("targetFieldCode"), "id");
        SysDataField targetField = requireTargetField(other, Objects.toString(
                payload.getOrDefault("targetFieldCode", previousTargetFieldCode), previousTargetFieldCode));
        if (previous.fieldCode.equals(fieldCode) && previousTargetFieldCode.equals(targetField.fieldCode)) {
            return summarize(entity, current.id);
        }
        SysDataField selected = tableService.requireField(owner.id, fieldCode);
        if (!previous.id.equals(selected.id)) {
            validateOwnerField(selected, other, targetField, entity.relationType, previous.id);
        }

        entity.ownerFieldId = selected.id;
        if (!previous.id.equals(selected.id)) entity.managedField = 0;
        entity.updateTime = Ids.now();
        relationMapper.updateById(entity);
        jdbc.update("UPDATE sys_data_relation SET target_field_id=?, update_time=? WHERE field_id=?",
                targetField.id, entity.updateTime, selected.id);
        if (!previous.id.equals(selected.id)) releasePreviousManagedField(owner, previous);
        opLog.log("TABLE_ALTER", "TABLE", tableCode, current.id,
                "修改表关联维护字段 " + relationId + " → " + owner.tableCode + "." + fieldCode
                        + "，匹配 " + other.tableCode + "." + targetField.fieldCode);
        return summarize(entity, current.id);
    }

    @Transactional
    public Map<String, Object> update(String tableCode, String relationId, Map<String, Object> payload) {
        SysDataTable current = tableService.requireTable(tableCode);
        SysTableRelation entity = requireRelation(relationId, current.id);
        SysDataTable source = tableService.requireTableById(entity.sourceTableId);
        SysDataTable target = tableService.requireTableById(entity.targetTableId);
        List<Map<String, Object>> displayItems = normalizeItems(payload.get("displayItems"), source, target, false);
        if ("ONE_TO_MANY".equals(entity.relationType) && displayItems.stream()
                .anyMatch(item -> !source.tableCode.equals(item.get("tableCode")))) {
            throw BizException.badRequest("一对多关联的上方展示字段只能来自主表");
        }
        entity.displayConfig = JsonUtil.toJson(displayItems);
        entity.childConfig = JsonUtil.toJson("ONE_TO_MANY".equals(entity.relationType)
                ? normalizeItems(payload.get("childItems"), source, target, true) : List.of());
        entity.updateTime = Ids.now();
        relationMapper.updateById(entity);
        opLog.log("TABLE_ALTER", "TABLE", tableCode, current.id, "保存表关联字段配置 " + relationId);
        return summarize(entity, current.id);
    }

    public Map<String, Object> normalizeDetailRelationConfig(String relationId, Object displayRaw, Object childRaw) {
        SysTableRelation entity = relationMapper.selectById(relationId);
        if (entity == null) throw BizException.notFound("表关联不存在");
        SysDataTable source = tableService.requireTableById(entity.sourceTableId);
        SysDataTable target = tableService.requireTableById(entity.targetTableId);
        List<Map<String, Object>> displayItems = normalizeItems(displayRaw, source, target, false, true);
        if ("ONE_TO_MANY".equals(entity.relationType) && displayItems.stream()
                .anyMatch(item -> !source.tableCode.equals(item.get("tableCode")))) {
            throw BizException.badRequest("一对多关联的上方展示字段只能来自主表");
        }
        List<Map<String, Object>> childItems = "ONE_TO_MANY".equals(entity.relationType)
                ? normalizeItems(childRaw, source, target, true, true) : List.of();
        return Map.of("displayItems", displayItems, "childItems", childItems);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> applyDetailRelationConfig(Map<String, Object> summary, Object rawConfig) {
        if (!(rawConfig instanceof Map<?, ?> config)) return summary;
        SysDataTable source = tableService.requireTable((String) summary.get("sourceTableCode"));
        SysDataTable target = tableService.requireTable((String) summary.get("targetTableCode"));
        List<Map<String, Object>> displayItems = enrichItems(
                normalizeItems(config.get("displayItems"), source, target, false, true), source, target);
        List<Map<String, Object>> childItems = enrichItems(
                normalizeItems(config.get("childItems"), source, target, true, true), source, target);
        Map<String, Object> result = new LinkedHashMap<>(summary);
        result.put("displayItems", displayItems);
        result.put("childItems", childItems);
        return result;
    }

    @Transactional
    public void delete(String tableCode, String relationId) {
        SysDataTable current = tableService.requireTable(tableCode);
        SysTableRelation entity = requireRelation(relationId, current.id);
        if (Integer.valueOf(1).equals(entity.managedField)) {
            SysDataTable owner = tableService.requireTableById("ONE_TO_ONE".equals(entity.relationType)
                    ? entity.sourceTableId : entity.targetTableId);
            SysDataField field = tableService.fieldsOf(owner.id).stream()
                    .filter(f -> f.id.equals(entity.ownerFieldId)).findFirst()
                    .orElseThrow(() -> BizException.conflict("关联维护字段不存在，无法删除表关联"));
            Long used = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote(owner.physicalName)
                    + " WHERE is_deleted=0 AND " + SqlNames.quote(field.fieldCode) + " IS NOT NULL", Long.class);
            if (used != null && used > 0) {
                throw BizException.conflict("关联字段已有 " + used + " 条数据，请先清空后再删除表关联");
            }
            relationMapper.deleteById(entity.id);
            fieldService.delete(owner.tableCode, field.fieldCode, true);
        } else {
            relationMapper.deleteById(entity.id);
        }
        opLog.log("TABLE_ALTER", "TABLE", tableCode, current.id, "删除表关联 " + relationId);
    }

    public Map<String, Object> summarize(SysTableRelation entity, String currentTableId) {
        SysDataTable source = tableService.requireTableById(entity.sourceTableId);
        SysDataTable target = tableService.requireTableById(entity.targetTableId);
        SysDataTable owner = tableService.requireTableById("ONE_TO_ONE".equals(entity.relationType)
                ? entity.sourceTableId : entity.targetTableId);
        SysDataField ownerField = tableService.fieldsOf(owner.id).stream()
                .filter(f -> f.id.equals(entity.ownerFieldId)).findFirst().orElse(null);
        SysDataTable related = "ONE_TO_ONE".equals(entity.relationType) ? target : source;
        Map<String, Object> ownerRelation = ownerField == null ? null : tableService.relationDetail(ownerField.id);
        String targetFieldCode = ownerRelation == null ? "id"
                : Objects.toString(ownerRelation.get("targetFieldCode"), "id");
        SysDataField targetField = tableService.fieldsOf(related.id).stream()
                .filter(field -> field.fieldCode.equals(targetFieldCode)).findFirst().orElse(null);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", entity.id);
        result.put("sourceTableCode", source.tableCode);
        result.put("sourceTableName", source.tableName);
        result.put("targetTableCode", target.tableCode);
        result.put("targetTableName", target.tableName);
        result.put("relationType", entity.relationType);
        result.put("direction", source.id.equals(currentTableId) ? "OUTGOING" : "INCOMING");
        result.put("ownerTableCode", owner.tableCode);
        result.put("ownerFieldCode", ownerField == null ? null : ownerField.fieldCode);
        result.put("relatedTableCode", related.tableCode);
        result.put("relatedTableName", related.tableName);
        result.put("targetFieldCode", targetFieldCode);
        result.put("targetFieldName", targetField == null ? targetFieldCode : targetField.fieldName);
        result.put("managedField", Integer.valueOf(1).equals(entity.managedField));
        result.put("displayItems", enrichItems(parseItems(entity.displayConfig), source, target));
        result.put("childItems", enrichItems(parseItems(entity.childConfig), source, target));
        return result;
    }

    private SysTableRelation requireRelation(String id, String currentTableId) {
        SysTableRelation entity = relationMapper.selectById(id);
        if (entity == null || (!entity.sourceTableId.equals(currentTableId) && !entity.targetTableId.equals(currentTableId))) {
            throw BizException.notFound("表关联不存在");
        }
        return entity;
    }

    private void validateOwnerField(SysDataField field, SysDataTable other, SysDataField targetField,
                                    String relationType, String currentOwnerFieldId) {
        if (!Integer.valueOf(1).equals(field.status) || Integer.valueOf(1).equals(field.isSystem)) {
            throw BizException.badRequest("关联维护字段不可用: " + field.fieldCode);
        }
        if (FieldType.of(field.fieldType) != FieldType.RELATION) {
            throw BizException.badRequest("关联维护字段必须是关联类型: " + field.fieldCode);
        }
        Map<String, Object> relation = tableService.relationDetail(field.id);
        if (relation == null || !other.tableCode.equals(relation.get("targetTableCode"))
                || !targetField.fieldCode.equals(relation.get("targetFieldCode"))) {
            throw BizException.badRequest("关联维护字段必须指向 " + other.tableCode + "." + targetField.fieldCode
                    + ": " + field.fieldCode);
        }
        boolean unique = Integer.valueOf(1).equals(field.isUnique);
        if ("ONE_TO_ONE".equals(relationType) != unique) {
            throw BizException.badRequest("ONE_TO_ONE".equals(relationType)
                    ? "一对一关联维护字段必须设置为唯一: " + field.fieldCode
                    : "一对多关联维护字段不能设置为唯一: " + field.fieldCode);
        }
        if (isManagedField(field) && !field.id.equals(currentOwnerFieldId)) {
            throw BizException.badRequest("该字段由其他表关联自动维护，不能选择: " + field.fieldCode);
        }
        Long occupied = relationMapper.selectCount(new QueryWrapper<SysTableRelation>()
                .eq("owner_field_id", field.id));
        if (occupied != null && occupied > 0) {
            throw BizException.conflict("该字段已被其他表关联使用: " + field.fieldCode);
        }
    }

    private SysDataField requireTargetField(SysDataTable table, String fieldCode) {
        String code = SqlNames.normalizeFieldCode(fieldCode);
        SysDataField field = tableService.fieldsOf(table.id).stream()
                .filter(item -> item.fieldCode.equals(code)).findFirst()
                .orElseThrow(() -> BizException.badRequest("关联目标字段不存在: " + table.tableCode + "." + code));
        boolean unique = Integer.valueOf(1).equals(field.isUnique) || "id".equals(field.fieldCode);
        if (!Integer.valueOf(1).equals(field.status) || !Integer.valueOf(1).equals(field.isRequired) || !unique) {
            throw BizException.badRequest("关联目标字段必须为启用、必填且唯一: " + table.tableCode + "." + code);
        }
        return field;
    }

    private void releasePreviousManagedField(SysDataTable owner, SysDataField previous) {
        if (!isManagedField(previous)) return;
        Long used = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote(owner.physicalName)
                + " WHERE " + SqlNames.quote(previous.fieldCode) + " IS NOT NULL", Long.class);
        Integer refs = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_data_relation WHERE target_field_id=? OR display_field_ids LIKE ?",
                Integer.class, previous.id, "%\"" + previous.fieldCode + "\"%");
        if ((used == null || used == 0) && (refs == null || refs == 0)) {
            fieldService.delete(owner.tableCode, previous.fieldCode, true);
            return;
        }
        Map<String, Object> config = new LinkedHashMap<>(JsonUtil.toMap(previous.config));
        config.remove("tableRelationManaged");
        jdbc.update("UPDATE sys_data_field SET config=?, update_time=? WHERE id=?",
                JsonUtil.toJson(config), Ids.now(), previous.id);
    }

    private List<SysDataField> selectableFields(SysDataTable table) {
        List<SysDataField> fields = tableService.fieldsOf(table.id).stream()
                .filter(f -> Integer.valueOf(1).equals(f.status) && !"is_deleted".equals(f.fieldCode) && !isManagedField(f))
                .toList();
        if (fields.isEmpty()) {
            return tableService.fieldsOf(table.id).stream()
                    .filter(f -> List.of("id", "create_time", "update_time").contains(f.fieldCode)).toList();
        }
        return fields;
    }

    private Map<String, Object> defaultItem(SysDataTable table, SysDataField field) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("key", table.tableCode + "." + field.fieldCode);
        item.put("tableCode", table.tableCode);
        item.put("fieldCode", field.fieldCode);
        item.put("label", field.fieldName);
        return item;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> normalizeItems(Object raw, SysDataTable source, SysDataTable target,
                                                     boolean requireTargetField) {
        return normalizeItems(raw, source, target, requireTargetField, false);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> normalizeItems(Object raw, SysDataTable source, SysDataTable target,
                                                     boolean requireTargetField, boolean allowEmpty) {
        if (raw == null) return List.of();
        if (!(raw instanceof List<?> list)) throw BizException.badRequest("字段配置格式不正确");
        if (allowEmpty && list.isEmpty()) return List.of();
        List<Map<String, Object>> result = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (Object value : list) {
            if (!(value instanceof Map<?, ?> map)) continue;
            String tableCode = Objects.toString(map.get("tableCode"), "");
            String fieldCode = Objects.toString(map.get("fieldCode"), "");
            SysDataTable table = source.tableCode.equals(tableCode) ? source : target.tableCode.equals(tableCode) ? target : null;
            if (table == null) throw BizException.badRequest("关联字段配置包含无关数据表: " + tableCode);
            SysDataField field = tableService.fieldsOf(table.id).stream()
                    .filter(f -> f.fieldCode.equals(fieldCode)).findFirst()
                    .orElseThrow(() -> BizException.badRequest("关联字段不存在: " + tableCode + "." + fieldCode));
            if ("is_deleted".equals(field.fieldCode) || isManagedField(field)) {
                throw BizException.badRequest("该字段不能用于表关联展示: " + fieldCode);
            }
            String key = tableCode + "." + fieldCode;
            if (!keys.add(key)) continue;
            Map<String, Object> item = defaultItem(table, field);
            String label = Objects.toString(map.get("label"), "").trim();
            if (!label.isEmpty()) item.put("label", label);
            result.add(item);
        }
        if (requireTargetField && result.stream().noneMatch(i -> target.tableCode.equals(i.get("tableCode")))) {
            throw BizException.badRequest("子表列表至少需要配置一个子表字段");
        }
        return result;
    }

    private List<Map<String, Object>> enrichItems(List<Map<String, Object>> items, SysDataTable source, SysDataTable target) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> item : items) {
            String tableCode = Objects.toString(item.get("tableCode"), "");
            String fieldCode = Objects.toString(item.get("fieldCode"), "");
            SysDataTable table = source.tableCode.equals(tableCode) ? source : target.tableCode.equals(tableCode) ? target : null;
            if (table == null) continue;
            SysDataField field = tableService.fieldsOf(table.id).stream()
                    .filter(f -> f.fieldCode.equals(fieldCode)).findFirst().orElse(null);
            if (field == null) continue;
            Map<String, Object> enriched = new LinkedHashMap<>(item);
            enriched.put("fieldName", field.fieldName);
            enriched.put("fieldType", field.fieldType);
            enriched.put("tableName", table.tableName);
            result.add(enriched);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> parseItems(String json) {
        if (json == null || json.isBlank()) return List.of();
        return (List<Map<String, Object>>) JsonUtil.fromJson(json, List.class);
    }

    private String generatedFieldCode(SysDataTable owner, String otherTableCode) {
        String base = otherTableCode.toLowerCase() + "_id";
        if (base.length() > 31) base = base.substring(0, 28) + "_id";
        Set<String> used = tableService.fieldsOf(owner.id).stream().map(f -> f.fieldCode).collect(java.util.stream.Collectors.toSet());
        String candidate = base;
        int index = 2;
        while (used.contains(candidate) || SqlNames.RESERVED.contains(candidate.toUpperCase())) {
            String suffix = "_" + index++;
            candidate = base.substring(0, Math.min(base.length(), 31 - suffix.length())) + suffix;
        }
        return candidate;
    }

    private String defaultDisplayField(SysDataTable table) {
        return selectableFields(table).stream()
                .filter(f -> List.of("TEXT", "TEXTAREA", "SERIAL", "ENUM").contains(f.fieldType))
                .map(f -> f.fieldCode).findFirst().orElse("id");
    }

    public static boolean isManagedField(SysDataField field) {
        return Boolean.TRUE.equals(JsonUtil.toMap(field.config).get("tableRelationManaged"));
    }
}
