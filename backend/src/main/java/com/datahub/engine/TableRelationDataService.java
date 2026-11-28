package com.datahub.engine;

import com.datahub.common.BizException;
import com.datahub.common.PageResult;
import com.datahub.engine.dto.QueryRequest;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.TableRelationService;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.metadata.entity.SysDataTable;
import com.datahub.metadata.entity.SysTableRelation;
import com.datahub.layout.LayoutService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class TableRelationDataService {

    private static final int CHILD_LIMIT = 200;

    private final DataTableService tableService;
    private final TableRelationService relationService;
    private final RelationHandler relationHandler;
    private final LayoutService layoutService;
    private final DynamicDataService dataService;
    private final JdbcTemplate jdbc;

    public TableRelationDataService(DataTableService tableService, TableRelationService relationService,
                                    RelationHandler relationHandler, LayoutService layoutService,
                                    DynamicDataService dataService, JdbcTemplate jdbc) {
        this.tableService = tableService;
        this.relationService = relationService;
        this.relationHandler = relationHandler;
        this.layoutService = layoutService;
        this.dataService = dataService;
        this.jdbc = jdbc;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> detail(String tableCode, String id) {
        return detail(tableCode, id, "DEFAULT");
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> detail(String tableCode, String id, String detailCode) {
        SysDataTable current = tableService.requireTable(tableCode);
        Map<String, Object> currentRecord = findById(current, id);
        relationHandler.fillDisplays(tableService.fieldsOf(current.id), List.of(currentRecord));
        Map<String, Object> detailLayout = layoutService.getDetail(tableCode, detailCode);
        Map<String, Object> relationConfigs = detailLayout.get("relations") instanceof Map<?, ?>
                ? (Map<String, Object>) detailLayout.get("relations") : Map.of();
        Map<String, Object> listConfigs = relationListConfigs(detailLayout);
        List<Map<String, Object>> sections = new ArrayList<>();
        List<String> listOrder = new ArrayList<>(listConfigs.keySet());
        List<SysTableRelation> orderedRelations = new ArrayList<>(relationService.relationsOf(tableCode));
        orderedRelations.sort(Comparator.comparingInt(relation -> {
            int index = listOrder.indexOf(relation.id);
            return index < 0 ? Integer.MAX_VALUE : index;
        }));
        for (SysTableRelation relation : orderedRelations) {
            Map<String, Object> summary = relationService.summarize(relation, current.id);
            if (relationConfigs.containsKey(relation.id)) {
                summary = relationService.applyDetailRelationConfig(summary, relationConfigs.get(relation.id));
            }
            Map<String, Object> listConfig = (Map<String, Object>) listConfigs.get(relation.id);
            if (listConfig != null) {
                summary = new LinkedHashMap<>(summary);
                summary.put("listConfig", listConfig);
            }
            SysDataTable source = tableService.requireTableById(relation.sourceTableId);
            SysDataTable target = tableService.requireTableById(relation.targetTableId);
            SysDataField ownerField = tableService.fieldsOf("ONE_TO_ONE".equals(relation.relationType)
                            ? source.id : target.id).stream()
                    .filter(f -> f.id.equals(relation.ownerFieldId)).findFirst()
                    .orElseThrow(() -> BizException.conflict("表关联维护字段不存在: " + relation.id));
            if ("ONE_TO_ONE".equals(relation.relationType)) {
                sections.add(attachList(oneToOneSection(current, currentRecord, source, target, ownerField,
                        targetFieldCode(ownerField), summary), current, currentRecord, relation, ownerField,
                        targetFieldCode(ownerField)));
            } else {
                sections.add(attachList(oneToManySection(current, currentRecord, source, target, ownerField,
                        targetFieldCode(ownerField), summary), current, currentRecord, relation, ownerField,
                        targetFieldCode(ownerField)));
            }
        }
        return Map.of("sections", sections);
    }

    private Map<String, Object> oneToOneSection(SysDataTable current, Map<String, Object> currentRecord,
                                                SysDataTable source, SysDataTable target,
                                                SysDataField ownerField, String targetFieldCode,
                                                Map<String, Object> summary) {
        boolean outgoing = current.id.equals(source.id);
        SysDataTable relatedTable = outgoing ? target : source;
        Object relatedKey = outgoing ? currentRecord.get(ownerField.fieldCode) : currentRecord.get(targetFieldCode);
        Map<String, Object> relatedRecord = null;
        if (relatedKey != null && !relatedKey.toString().isBlank()) {
            if (outgoing) {
                relatedRecord = findByIdentifier(relatedTable, targetFieldCode, relatedKey.toString());
            } else {
                List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM " + SqlNames.quote(relatedTable.physicalName)
                        + " WHERE is_deleted=0 AND " + SqlNames.quote(ownerField.fieldCode)
                        + "=? ORDER BY update_time DESC LIMIT 1", relatedKey);
                if (!rows.isEmpty()) {
                    relatedRecord = rows.get(0);
                }
            }
        }
        if (relatedRecord != null) {
            relationHandler.fillDisplays(tableService.fieldsOf(relatedTable.id), List.of(relatedRecord));
        }
        Map<String, Object> section = baseSection(summary, "ONE_TO_ONE",
                outgoing ? "关联表：" + target.tableName : "关联表：" + source.tableName);
        section.put("relatedTableCode", relatedTable.tableCode);
        section.put("relatedTableName", relatedTable.tableName);
        section.put("relatedRecordId", relatedRecord == null ? null : relatedRecord.get("id"));
        section.put("empty", relatedRecord == null);
        section.put("displayItems", displayItems(summary, current.tableCode, currentRecord, relatedRecord));
        return section;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> oneToManySection(SysDataTable current, Map<String, Object> currentRecord,
                                                 SysDataTable source, SysDataTable target,
                                                 SysDataField ownerField, String targetFieldCode,
                                                 Map<String, Object> summary) {
        if (!current.id.equals(source.id)) {
            Object parentKey = currentRecord.get(ownerField.fieldCode);
            Map<String, Object> parent = parentKey == null ? null
                    : findByIdentifier(source, targetFieldCode, parentKey.toString());
            if (parent != null) {
                relationHandler.fillDisplays(tableService.fieldsOf(source.id), List.of(parent));
            }
            Map<String, Object> section = baseSection(summary, "PARENT", "主表：" + source.tableName);
            section.put("relatedTableCode", source.tableCode);
            section.put("relatedTableName", source.tableName);
            section.put("relatedRecordId", parent == null ? null : parent.get("id"));
            section.put("empty", parent == null);
            section.put("displayItems", displayItems(summary, current.tableCode, currentRecord, parent));
            return section;
        }

        Object parentKey = currentRecord.get(targetFieldCode);
        String where = "is_deleted=0 AND " + SqlNames.quote(ownerField.fieldCode) + "=?";
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote(target.physicalName)
                + " WHERE " + where, Long.class, parentKey);
        List<Map<String, Object>> children = jdbc.queryForList("SELECT * FROM " + SqlNames.quote(target.physicalName)
                + " WHERE " + where + " ORDER BY update_time DESC LIMIT ?", parentKey, CHILD_LIMIT + 1);
        boolean truncated = children.size() > CHILD_LIMIT;
        if (truncated) {
            children = children.subList(0, CHILD_LIMIT);
        }
        relationHandler.fillDisplays(tableService.fieldsOf(target.id), children);
        List<Map<String, Object>> columns = (List<Map<String, Object>>) summary.get("childItems");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> child : children) {
            Map<String, Object> values = new LinkedHashMap<>();
            Map<String, Object> displays = new LinkedHashMap<>();
            for (Map<String, Object> column : columns) {
                String key = Objects.toString(column.get("key"));
                Map<String, Object> record = source.tableCode.equals(column.get("tableCode")) ? currentRecord : child;
                Object value = record.get(column.get("fieldCode"));
                values.put(key, value);
                displays.put(key, displayValue(record, Objects.toString(column.get("fieldCode"))));
            }
            rows.add(Map.of("id", child.get("id"), "values", values, "displays", displays));
        }
        Map<String, Object> section = baseSection(summary, "CHILD_LIST", "子表：" + target.tableName);
        section.put("childTableCode", target.tableCode);
        section.put("relatedTableCode", target.tableCode);
        section.put("relatedTableName", target.tableName);
        section.put("columns", columns);
        section.put("rows", rows);
        section.put("total", total == null ? 0 : total);
        section.put("truncated", truncated);
        section.put("empty", rows.isEmpty());
        section.put("displayItems", displayItems(summary, current.tableCode, currentRecord, null));
        return section;
    }

    private Map<String, Object> baseSection(Map<String, Object> summary, String kind, String title) {
        Map<String, Object> section = new LinkedHashMap<>();
        section.put("id", summary.get("id"));
        section.put("relationType", summary.get("relationType"));
        section.put("direction", summary.get("direction"));
        section.put("kind", kind);
        section.put("title", title);
        if (summary.get("listConfig") instanceof Map<?, ?> listConfig) {
            section.put("listConfig", listConfig);
        }
        return section;
    }

    private boolean listVisible(Object value) {
        if (value == null) return true;
        if (value instanceof Boolean b) return b;
        if (value instanceof Number n) return n.intValue() != 0;
        return !List.of("false", "0").contains(value.toString().trim().toLowerCase(Locale.ROOT));
    }

    private Map<String, Object> attachList(Map<String, Object> section, SysDataTable current,
                                           Map<String, Object> currentRecord, SysTableRelation relation,
                                           SysDataField ownerField, String targetFieldCode) {
        if (!(section.get("listConfig") instanceof Map<?, ?> config) || !listVisible(config.get("visible"))) {
            return section;
        }
        String relatedTableCode = Objects.toString(section.get("relatedTableCode"), "");
        if (relatedTableCode.isBlank()) return section;
        boolean ownerOnRelated = ownerField.tableId.equals(tableService.requireTable(relatedTableCode).id);
        Object filterValue = ownerOnRelated ? currentRecord.get(targetFieldCode)
                : currentRecord.get(ownerField.fieldCode);
        Map<String, Object> filter = new LinkedHashMap<>();
        filter.put("fieldCode", ownerOnRelated ? ownerField.fieldCode : targetFieldCode);
        filter.put("op", "EQ");
        filter.put("value", filterValue);
        section.put("listFilter", filter);
        String listCode = Objects.toString(config.get("listCode"), "DEFAULT");
        section.put("listLayout", layoutService.getList(relatedTableCode, listCode));
        return section;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> relationListConfigs(Map<String, Object> detailLayout) {
        if (!(detailLayout.get("relationLists") instanceof List<?> list)) return Map.of();
        Map<String, Object> result = new LinkedHashMap<>();
        for (Object value : list) {
            if (value instanceof Map<?, ?> item && item.get("relationId") != null) {
                result.put(Objects.toString(item.get("relationId")), (Map<String, Object>) item);
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> displayItems(Map<String, Object> summary, String currentTableCode,
                                                     Map<String, Object> currentRecord, Map<String, Object> relatedRecord) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> item : (List<Map<String, Object>>) summary.get("displayItems")) {
            Map<String, Object> enriched = new LinkedHashMap<>(item);
            Map<String, Object> record = currentTableCode.equals(item.get("tableCode")) ? currentRecord : relatedRecord;
            String fieldCode = Objects.toString(item.get("fieldCode"));
            enriched.put("value", record == null ? null : record.get(fieldCode));
            enriched.put("displayValue", record == null ? null : displayValue(record, fieldCode));
            result.add(enriched);
        }
        return result;
    }

    private Object displayValue(Map<String, Object> record, String fieldCode) {
        Object display = record.get("_display");
        if (display instanceof Map<?, ?> values && values.containsKey(fieldCode)) {
            return values.get(fieldCode);
        }
        return record.get(fieldCode);
    }

    public PageResult<Map<String, Object>> queryList(String tableCode, String id, String relationId, QueryRequest request) {
        RelationListContext context = listContext(tableCode, id, relationId);
        if (context.filterValue() == null || context.filterValue().toString().isBlank()) {
            long page = request.page == null || request.page < 1 ? 1 : request.page;
            long size = request.size == null || request.size < 1 ? 20 : Math.min(request.size, 1000);
            return PageResult.of(List.of(), 0, page, size);
        }
        QueryRequest scoped = new QueryRequest();
        scoped.keyword = request.keyword;
        scoped.keywordFields = request.keywordFields;
        scoped.sorts = request.sorts;
        scoped.page = request.page;
        scoped.size = request.size;
        QueryRequest.Condition relationCondition = new QueryRequest.Condition();
        relationCondition.fieldCode = context.filterFieldCode();
        relationCondition.op = "EQ";
        relationCondition.value = context.filterValue();
        scoped.conditions = new ArrayList<>();
        scoped.conditions.add(relationCondition);
        if (request.conditions != null) scoped.conditions.addAll(request.conditions);
        return dataService.query(context.relatedTable().tableCode, scoped);
    }

    public Map<String, Object> createContext(String tableCode, String id, String relationId) {
        RelationListContext context = listContext(tableCode, id, relationId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tableCode", context.relatedTable().tableCode);
        Map<String, Object> initial = new LinkedHashMap<>();
        Map<String, Object> initialDisplay = new LinkedHashMap<>();
        if (context.ownerOnRelated()) {
            Object currentKey = context.currentRecord().get(context.targetFieldCode());
            initial.put(context.ownerField().fieldCode, currentKey);
            Map<String, Object> relation = tableService.relationDetail(context.ownerField().id);
            List<String> displayFields = relation == null ? List.of()
                    : ((List<?>) relation.getOrDefault("displayFieldCodes", List.of())).stream()
                    .map(Object::toString).toList();
            if (displayFields.isEmpty()) displayFields = List.of("id");
            String display = RelationHandler.joinDisplay(context.currentRecord(), displayFields);
            if (!display.isBlank()) initialDisplay.put(context.ownerField().fieldCode, display);
        }
        result.put("initial", initial);
        result.put("initialDisplay", initialDisplay);
        result.put("lockedFields", context.ownerOnRelated() ? List.of(context.ownerField().fieldCode) : List.of());
        result.putAll(creationState(context));
        return result;
    }

    @Transactional
    public Map<String, Object> createRelated(String tableCode, String id, String relationId, Map<String, Object> values) {
        RelationListContext context = listContext(tableCode, id, relationId);
        Map<String, Object> state = creationState(context);
        if (!Boolean.TRUE.equals(state.get("canCreate"))) {
            throw BizException.conflict(Objects.toString(state.get("reason"), "当前关联上下文不允许新增"));
        }
        Map<String, Object> input = values == null ? new LinkedHashMap<>() : new LinkedHashMap<>(values);
        if (context.ownerOnRelated()) {
            input.put(context.ownerField().fieldCode, context.currentRecord().get(context.targetFieldCode()));
            return dataService.create(context.relatedTable().tableCode, input);
        }
        Map<String, Object> created = dataService.create(context.relatedTable().tableCode, input);
        Map<String, Object> createdRecord = dataService.get(context.relatedTable().tableCode,
                Objects.toString(created.get("id")));
        dataService.update(context.currentTable().tableCode, id,
                Map.of(context.ownerField().fieldCode, createdRecord.get(context.targetFieldCode())));
        return created;
    }

    private Map<String, Object> creationState(RelationListContext context) {
        if (context.ownerOnRelated()) {
            if ("ONE_TO_ONE".equals(context.relation().relationType) && !context.outgoing()) {
                Long count = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote(context.relatedTable().physicalName)
                        + " WHERE is_deleted=0 AND " + SqlNames.quote(context.ownerField().fieldCode) + "=?",
                        Long.class, context.currentRecord().get(context.targetFieldCode()));
                if (count != null && count > 0) {
                    return Map.of("canCreate", false, "reason", "当前记录已有关联数据，不能重复新增");
                }
            }
            return Map.of("canCreate", true, "reason", "");
        }
        if (context.filterValue() != null && !context.filterValue().toString().isBlank()) {
            return Map.of("canCreate", false, "reason", "当前记录已关联，不能重复新增");
        }
        return Map.of("canCreate", true, "reason", "保存后会自动关联到当前记录");
    }

    private RelationListContext listContext(String tableCode, String id, String relationId) {
        SysDataTable current = tableService.requireTable(tableCode);
        Map<String, Object> currentRecord = dataService.get(tableCode, id);
        SysTableRelation relation = relationService.relationsOf(tableCode).stream()
                .filter(item -> item.id.equals(relationId)).findFirst()
                .orElseThrow(() -> BizException.notFound("表关联不存在"));
        SysDataTable source = tableService.requireTableById(relation.sourceTableId);
        SysDataTable target = tableService.requireTableById(relation.targetTableId);
        boolean outgoing = current.id.equals(source.id);
        SysDataTable ownerTable = "ONE_TO_ONE".equals(relation.relationType) ? source : target;
        SysDataTable relatedTable = outgoing ? target : source;
        SysDataField ownerField = tableService.fieldsOf(ownerTable.id).stream()
                .filter(field -> field.id.equals(relation.ownerFieldId)).findFirst()
                .orElseThrow(() -> BizException.conflict("表关联维护字段不存在: " + relation.id));
        String targetFieldCode = targetFieldCode(ownerField);
        boolean ownerOnRelated = ownerField.tableId.equals(relatedTable.id);
        Object filterValue = ownerOnRelated ? currentRecord.get(targetFieldCode)
                : currentRecord.get(ownerField.fieldCode);
        String filterFieldCode = ownerOnRelated ? ownerField.fieldCode : targetFieldCode;
        return new RelationListContext(current, currentRecord, relation, outgoing, relatedTable, ownerField,
                targetFieldCode, filterValue, filterFieldCode);
    }

    private String targetFieldCode(SysDataField ownerField) {
        Map<String, Object> relation = tableService.relationDetail(ownerField.id);
        if (relation == null || relation.get("targetFieldCode") == null) {
            throw BizException.conflict("关联维护字段未配置目标字段: " + ownerField.fieldCode);
        }
        return Objects.toString(relation.get("targetFieldCode"));
    }

    private record RelationListContext(SysDataTable currentTable, Map<String, Object> currentRecord,
                                       SysTableRelation relation, boolean outgoing, SysDataTable relatedTable,
                                       SysDataField ownerField, String targetFieldCode, Object filterValue,
                                       String filterFieldCode) {
        private boolean ownerOnRelated() {
            return ownerField.tableId.equals(relatedTable.id);
        }
    }

    private Map<String, Object> findByIdentifier(SysDataTable table, String fieldCode, String value) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM " + SqlNames.quote(table.physicalName)
                + " WHERE " + SqlNames.quote(fieldCode) + "=? AND is_deleted=0", value);
        if (rows.isEmpty()) {
            throw BizException.notFound("关联数据不存在: " + table.tableCode + "." + fieldCode + "=" + value);
        }
        return rows.get(0);
    }

    private Map<String, Object> findById(SysDataTable table, String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM " + SqlNames.quote(table.physicalName)
                + " WHERE id=? AND is_deleted=0", id);
        if (rows.isEmpty()) {
            throw BizException.notFound("数据不存在: " + id);
        }
        return rows.get(0);
    }
}
