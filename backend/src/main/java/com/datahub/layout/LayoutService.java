package com.datahub.layout;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.engine.FieldType;
import com.datahub.engine.FieldValidator;
import com.datahub.layout.entity.*;
import com.datahub.layout.mapper.*;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.TableRelationService;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.metadata.entity.SysDataTable;
import com.datahub.system.OperationLogService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class LayoutService {

    private final DataTableService tableService;
    private final FormLayoutMapper formMapper;
    private final FormLayoutItemMapper formItemMapper;
    private final ListLayoutMapper listMapper;
    private final ListLayoutItemMapper listItemMapper;
    private final DetailLayoutMapper detailMapper;
    private final TableRelationService relationService;
    private final OperationLogService opLog;
    private final ButtonService buttonService;
    private final FieldValidator fieldValidator;

    public LayoutService(DataTableService tableService, FormLayoutMapper formMapper,
                         FormLayoutItemMapper formItemMapper, ListLayoutMapper listMapper,
                         ListLayoutItemMapper listItemMapper, DetailLayoutMapper detailMapper,
                         TableRelationService relationService, OperationLogService opLog, ButtonService buttonService,
                         FieldValidator fieldValidator) {
        this.tableService = tableService;
        this.formMapper = formMapper;
        this.formItemMapper = formItemMapper;
        this.listMapper = listMapper;
        this.listItemMapper = listItemMapper;
        this.detailMapper = detailMapper;
        this.relationService = relationService;
        this.opLog = opLog;
        this.buttonService = buttonService;
        this.fieldValidator = fieldValidator;
    }

    public List<Map<String, Object>> listForms(String tableCode) {
        SysDataTable t = tableService.requireTable(tableCode);
        List<Map<String, Object>> result = new ArrayList<>();
        for (SysFormLayout l : formMapper.selectList(new QueryWrapper<SysFormLayout>()
                .eq("table_id", t.id).orderByAsc("create_time"))) {
            result.add(Map.of("formCode", l.formCode, "formName", l.formName,
                    "columns", l.columns, "createMode", l.createMode));
        }
        if (result.isEmpty()) {
            result.add(Map.of("formCode", "DEFAULT", "formName", "默认表单", "columns", 2, "createMode", "SINGLE"));
        }
        return result;
    }

    @Transactional
    public void createForm(String tableCode, String formCode, String formName) {
        SysDataTable t = tableService.requireTable(tableCode);
        if (formCode == null || !formCode.matches("^[a-z][a-z0-9_]{0,30}$")) {
            throw BizException.badRequest("表单编码必须为小写字母开头，仅含小写字母/数字/下划线");
        }
        if (formMapper.selectCount(new QueryWrapper<SysFormLayout>()
                .eq("table_id", t.id).eq("form_code", formCode)) > 0) {
            throw BizException.conflict("表单编码已存在: " + formCode);
        }
        String now = Ids.now();
        SysFormLayout l = new SysFormLayout();
        l.id = Ids.uuid();
        l.tableId = t.id;
        l.formCode = formCode;
        l.formName = formName == null || formName.isBlank() ? formCode : formName;
        l.columns = 2;
        l.createMode = "SINGLE";
        l.createTime = now;
        l.updateTime = now;
        formMapper.insert(l);
        opLog.log("FORM_ALTER", "TABLE", tableCode, t.id, "新建表单 " + formCode);
    }

    @Transactional
    public void deleteForm(String tableCode, String formCode) {
        SysDataTable t = tableService.requireTable(tableCode);
        if ("DEFAULT".equals(formCode)) {
            throw BizException.forbidden("默认表单不可删除");
        }
        SysFormLayout l = formMapper.selectOne(new QueryWrapper<SysFormLayout>()
                .eq("table_id", t.id).eq("form_code", formCode));
        if (l == null) {
            throw BizException.notFound("表单不存在: " + formCode);
        }
        Integer refs = jdbcCountButtons(t.id, formCode);
        if (refs > 0) {
            throw BizException.conflict("表单被 " + refs + " 个自定义按钮关联，无法删除");
        }
        formItemMapper.delete(new QueryWrapper<SysFormLayoutItem>().eq("layout_id", l.id));
        formMapper.deleteById(l.id);
        opLog.log("FORM_ALTER", "TABLE", tableCode, t.id, "删除表单 " + formCode);
    }

    private Integer jdbcCountButtons(String tableId, String formCode) {
        return buttonService.listAll(tableService.list().stream()
                .filter(x -> x.id.equals(tableId)).findFirst().map(x -> x.tableCode).orElse(""))
                .stream().filter(b -> formCode.equals(b.formCode)).mapToInt(b -> 1).sum();
    }

    private List<SysDataField> userFields(SysDataTable t) {
        return tableService.fieldsOf(t.id).stream()
                .filter(f -> Integer.valueOf(0).equals(f.isSystem) && Integer.valueOf(1).equals(f.status))
                .toList();
    }

    public Map<String, Object> getForm(String tableCode, String formCode) {
        SysDataTable t = tableService.requireTable(tableCode);
        SysFormLayout layout = formMapper.selectOne(new QueryWrapper<SysFormLayout>()
                .eq("table_id", t.id).eq("form_code", formCode));
        Map<String, SysDataField> fieldMap = new HashMap<>();
        tableService.fieldsOf(t.id).forEach(f -> fieldMap.put(f.id, f));
        List<Map<String, Object>> items = new ArrayList<>();
        int columns = layout == null ? 2 : layout.columns;
        if (layout != null) {
            List<SysFormLayoutItem> saved = formItemMapper.selectList(
                    new QueryWrapper<SysFormLayoutItem>().eq("layout_id", layout.id).orderByAsc("sort_no"));
            for (SysFormLayoutItem item : saved) {
                SysDataField f = fieldMap.get(item.fieldId);
                if (f == null || Integer.valueOf(1).equals(f.isSystem) || !Integer.valueOf(1).equals(f.status)) {
                    continue;
                }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("fieldCode", f.fieldCode);
                m.put("field", f);
                m.put("relation", FieldType.of(f.fieldType) == FieldType.RELATION ? tableService.relationDetail(f.id) : null);
                m.put("label", item.label != null ? item.label : f.fieldName);
                m.put("span", item.span);
                m.put("sortNo", item.sortNo);
                m.put("visible", Integer.valueOf(1).equals(item.visible));
                m.put("readonly", Integer.valueOf(1).equals(item.readonly));
                m.put("required", item.required != null ? Integer.valueOf(1).equals(item.required)
                        : Integer.valueOf(1).equals(f.isRequired));
                m.put("disabled", Integer.valueOf(1).equals(item.disabled));
                m.put("placeholder", item.placeholder);
                m.put("defaultValue", item.defaultValue != null ? item.defaultValue : f.defaultValue);
                m.put("validationMessage", item.validationMessage);
                m.put("sceneConfig", JsonUtil.toMap(item.sceneConfig));
                m.put("linkageConfig", JsonUtil.toMap(item.linkageConfig));
                items.add(m);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("columns", columns);
        result.put("createMode", layout == null ? "SINGLE" : layout.createMode);
        result.put("items", items);
        return result;
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public void saveForm(String tableCode, String formCode, Map<String, Object> payload) {
        SysDataTable t = tableService.requireTable(tableCode);
        int columns = payload.get("columns") instanceof Number n ? n.intValue() : 2;
        if (columns < 1 || columns > 4) {
            throw BizException.badRequest("布局列数必须为 1-4");
        }
        String now = Ids.now();
        SysFormLayout layout = formMapper.selectOne(new QueryWrapper<SysFormLayout>()
                .eq("table_id", t.id).eq("form_code", formCode));
        boolean isNew = layout == null;
        if (isNew) {
            layout = new SysFormLayout();
            layout.id = Ids.uuid();
            layout.tableId = t.id;
            layout.formCode = formCode;
            layout.formName = formCode;
            layout.createTime = now;
        }
        if (payload.get("formName") instanceof String fn && !fn.isBlank()) {
            layout.formName = fn;
        }
        layout.columns = columns;
        String createMode = (String) payload.getOrDefault("createMode", "SINGLE");
        if (!List.of("SINGLE", "BATCH").contains(createMode)) {
            throw BizException.badRequest("新增模式必须为 SINGLE/BATCH");
        }
        layout.createMode = createMode;
        layout.updateTime = now;
        if (isNew) {
            formMapper.insert(layout);
        } else {
            formMapper.updateById(layout);
        }
        formItemMapper.delete(new QueryWrapper<SysFormLayoutItem>().eq("layout_id", layout.id));
        List<Map<String, Object>> items = (List<Map<String, Object>>) payload.getOrDefault("items", List.of());
        int sort = 10;
        for (Map<String, Object> m : items) {
            String fieldCode = (String) m.get("fieldCode");
            SysDataField f = tableService.requireField(t.id, fieldCode);
            SysFormLayoutItem item = new SysFormLayoutItem();
            item.id = Ids.uuid();
            item.layoutId = layout.id;
            item.fieldId = f.id;
            item.label = (String) m.get("label");
            item.span = m.get("span") instanceof Number n ? n.intValue() : 1;
            item.sortNo = m.get("sortNo") instanceof Number n ? n.intValue() : sort;
            item.visible = boolInt(m.get("visible"), true);
            item.readonly = boolInt(m.get("readonly"), false);
            item.required = m.get("required") == null ? null : boolInt(m.get("required"), false);
            item.disabled = boolInt(m.get("disabled"), false);
            item.placeholder = (String) m.get("placeholder");
            item.defaultValue = (String) m.get("defaultValue");
            item.validationMessage = (String) m.get("validationMessage");
            item.sceneConfig = m.get("sceneConfig") == null ? null : JsonUtil.toJson(m.get("sceneConfig"));
            item.linkageConfig = m.get("linkageConfig") == null ? null : JsonUtil.toJson(m.get("linkageConfig"));
            formItemMapper.insert(item);
            sort += 10;
        }
        opLog.log("FORM_ALTER", "TABLE", tableCode, t.id, "保存表单布局");
    }

    public List<Map<String, Object>> listLists(String tableCode) {
        SysDataTable t = tableService.requireTable(tableCode);
        List<Map<String, Object>> result = new ArrayList<>();
        for (SysListLayout layout : listMapper.selectList(new QueryWrapper<SysListLayout>()
                .eq("table_id", t.id).orderByAsc("create_time"))) {
            result.add(Map.of("listCode", layout.listCode, "listName", layout.listName));
        }
        if (result.stream().noneMatch(item -> "DEFAULT".equals(item.get("listCode")))) {
            result.add(0, Map.of("listCode", "DEFAULT", "listName", "默认列表"));
        }
        return result;
    }

    @Transactional
    public void createList(String tableCode, String listCode, String listName, String sourceListCode) {
        validateListCode(listCode);
        if ("DEFAULT".equals(listCode)) {
            throw BizException.conflict("默认列表已存在");
        }
        SysDataTable t = tableService.requireTable(tableCode);
        if (listMapper.selectCount(new QueryWrapper<SysListLayout>()
                .eq("table_id", t.id).eq("list_code", listCode)) > 0) {
            throw BizException.conflict("列表编码已存在: " + listCode);
        }
        String sourceCode = sourceListCode == null || sourceListCode.isBlank() ? "DEFAULT" : sourceListCode;
        SysListLayout source = findListLayout(t.id, sourceCode);
        if (source == null && !"DEFAULT".equals(sourceCode)) {
            throw BizException.notFound("源列表不存在: " + sourceCode);
        }
        String now = Ids.now();
        SysListLayout layout = new SysListLayout();
        layout.id = Ids.uuid();
        layout.tableId = t.id;
        layout.listCode = listCode;
        layout.listName = listName == null || listName.isBlank() ? listCode : listName.trim();
        layout.pageSize = source == null ? 10 : source.pageSize;
        layout.defaultSearchExpanded = source == null ? 0 : source.defaultSearchExpanded;
        layout.searchColumns = source == null || source.searchColumns == null ? 2 : source.searchColumns;
        layout.keywordSearchEnabled = source == null ? 0 : source.keywordSearchEnabled;
        layout.defaultSort = source == null ? null : source.defaultSort;
        layout.keywordFields = source == null ? null : source.keywordFields;
        layout.createTime = now;
        layout.updateTime = now;
        listMapper.insert(layout);
        if (source != null) {
            List<SysListLayoutItem> sourceItems = listItemMapper.selectList(new QueryWrapper<SysListLayoutItem>()
                    .eq("layout_id", source.id).orderByAsc("sort_no"));
            for (SysListLayoutItem sourceItem : sourceItems) {
                SysListLayoutItem item = new SysListLayoutItem();
                item.id = Ids.uuid();
                item.layoutId = layout.id;
                item.fieldId = sourceItem.fieldId;
                item.relationId = sourceItem.relationId;
                item.sortNo = sourceItem.sortNo;
                item.width = sourceItem.width;
                item.align = sourceItem.align;
                item.fixed = sourceItem.fixed;
                item.sortable = sourceItem.sortable;
                item.visible = sourceItem.visible;
                item.isQuery = sourceItem.isQuery;
                item.queryOperator = sourceItem.queryOperator;
                item.querySortNo = sourceItem.querySortNo;
                item.queryWidth = sourceItem.queryWidth;
                item.defaultQueryValue = sourceItem.defaultQueryValue;
                item.relationFieldCode = sourceItem.relationFieldCode;
                listItemMapper.insert(item);
            }
        }
        buttonService.copy(tableCode, sourceCode, listCode);
        opLog.log("LIST_ALTER", "TABLE", tableCode, t.id, "新建列表 " + listCode);
    }

    @Transactional
    public void deleteList(String tableCode, String listCode) {
        validateListCode(listCode);
        if ("DEFAULT".equals(listCode)) {
            throw BizException.forbidden("默认列表不可删除");
        }
        SysDataTable t = tableService.requireTable(tableCode);
        SysListLayout layout = findListLayout(t.id, listCode);
        if (layout == null) {
            throw BizException.notFound("列表不存在: " + listCode);
        }
        int refs = countListReferences(t.id, listCode);
        if (refs > 0) {
            throw BizException.conflict("列表被 " + refs + " 个详情关联列表引用，无法删除");
        }
        listItemMapper.delete(new QueryWrapper<SysListLayoutItem>().eq("layout_id", layout.id));
        listMapper.deleteById(layout.id);
        buttonService.saveAll(tableCode, listCode, List.of());
        opLog.log("LIST_ALTER", "TABLE", tableCode, t.id, "删除列表 " + listCode);
    }

    public Map<String, Object> getList(String tableCode, String listCode) {
        validateListCode(listCode);
        SysDataTable t = tableService.requireTable(tableCode);
        SysListLayout layout = findListLayout(t.id, listCode);
        if (layout == null && !"DEFAULT".equals(listCode)) {
            throw BizException.notFound("列表不存在: " + listCode);
        }
        Map<String, SysDataField> currentFields = tableService.fieldsOf(t.id).stream()
                .filter(f -> Integer.valueOf(1).equals(f.status))
                .collect(java.util.stream.Collectors.toMap(f -> f.id, f -> f));
        Map<String, com.datahub.metadata.entity.SysTableRelation> relations = oneToOneRelations(t);
        List<Map<String, Object>> items = new ArrayList<>();
        if (layout == null) {
            int index = 0;
            for (SysDataField field : userFields(t)) {
                items.add(listColumn(field, null, t, null, true, index++));
            }
        } else {
            List<SysListLayoutItem> saved = listItemMapper.selectList(new QueryWrapper<SysListLayoutItem>()
                    .eq("layout_id", layout.id).orderByAsc("sort_no"));
            for (SysListLayoutItem item : saved) {
                SysDataField field = currentFields.get(item.fieldId);
                SysDataTable fieldTable = t;
                if (item.relationId != null) {
                    var relation = relations.get(item.relationId);
                    if (relation == null) continue;
                    String relatedTableId = t.id.equals(relation.sourceTableId)
                            ? relation.targetTableId : relation.sourceTableId;
                    fieldTable = tableService.requireTableById(relatedTableId);
                    field = tableService.fieldsOf(fieldTable.id).stream()
                            .filter(f -> f.id.equals(item.fieldId) && Integer.valueOf(1).equals(f.status)
                                    && !"is_deleted".equals(f.fieldCode)
                                    && !TableRelationService.isManagedField(f))
                            .findFirst().orElse(null);
                }
                if (field == null || !Integer.valueOf(1).equals(field.status)) continue;
                items.add(listColumn(field, item, fieldTable, item.relationId, false, items.size()));
            }
        }
        items.sort(Comparator.comparingInt(a -> ((Number) a.get("sortNo")).intValue()));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("listCode", layout == null ? "DEFAULT" : layout.listCode);
        result.put("listName", layout == null ? "默认列表" : layout.listName);
        result.put("pageSize", layout == null ? 10 : layout.pageSize);
        result.put("defaultSearchExpanded", layout != null && boolValue(layout.defaultSearchExpanded, false));
        result.put("searchColumns", layout == null || layout.searchColumns == null ? 2 : layout.searchColumns);
        result.put("keywordSearchEnabled", layout != null && boolValue(layout.keywordSearchEnabled, false));
        result.put("defaultSort", layout == null || layout.defaultSort == null
                ? List.of(Map.of("fieldCode", "update_time", "dir", "DESC")) : JsonUtil.fromJson(layout.defaultSort, List.class));
        result.put("keywordFields", layout == null || layout.keywordFields == null ? List.of() : JsonUtil.toStringList(layout.keywordFields));
        result.put("buttonConfig", buttonService.toConfig(tableCode, listCode));
        result.put("items", items);
        return result;
    }

    private Map<String, Object> listColumn(SysDataField field, SysListLayoutItem item, SysDataTable fieldTable,
                                           String relationId, boolean defaults, int index) {
        boolean related = relationId != null;
        FieldType fieldType = FieldType.of(field.fieldType);
        boolean searchable = fieldType != FieldType.FILE && fieldType != FieldType.IMAGE;
        boolean defaultVisible = index < 8;
        boolean defaultQuery = index < 4 && fieldType.isTextLike();
        int sort = (index + 1) * 10;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("columnKey", listColumnKey(relationId, field.fieldCode));
        result.put("fieldCode", field.fieldCode);
        result.put("field", field);
        result.put("tableCode", fieldTable.tableCode);
        result.put("tableName", fieldTable.tableName);
        result.put("relationId", relationId);
        result.put("relation", FieldType.of(field.fieldType) == FieldType.RELATION ? tableService.relationDetail(field.id) : null);
        result.put("sortNo", item == null ? sort : item.sortNo);
        result.put("width", item == null ? null : item.width);
        result.put("align", item == null ? "left" : item.align);
        result.put("fixed", item == null ? null : item.fixed);
        result.put("sortable", !related && (defaults ? false : item != null && Integer.valueOf(1).equals(item.sortable)));
        result.put("visible", item == null ? defaultVisible : Integer.valueOf(1).equals(item.visible));
        result.put("isQuery", searchable && !related && (item == null ? defaultQuery : Integer.valueOf(1).equals(item.isQuery)));
        result.put("queryOperator", related ? null : item != null && item.queryOperator != null
                ? item.queryOperator : defaultOperator(field));
        result.put("querySortNo", item == null || item.querySortNo == null ? sort : item.querySortNo);
        result.put("queryWidth", item == null ? null : item.queryWidth);
        result.put("defaultQueryValue", item == null ? null : item.defaultQueryValue);
        result.put("relationFieldCode", item == null ? null : item.relationFieldCode);
        return result;
    }

    private Map<String, com.datahub.metadata.entity.SysTableRelation> oneToOneRelations(SysDataTable table) {
        return relationService.relationsOf(table.tableCode).stream()
                .filter(relation -> "ONE_TO_ONE".equals(relation.relationType))
                .collect(java.util.stream.Collectors.toMap(relation -> relation.id, relation -> relation));
    }

    private SysDataField requireListColumnField(SysDataTable current,
                                                Map<String, com.datahub.metadata.entity.SysTableRelation> relations,
                                                String relationId, String fieldCode) {
        if (relationId == null) return tableService.requireField(current.id, fieldCode);
        var relation = relations.get(relationId);
        if (relation == null) throw BizException.badRequest("列表包含无关表关联: " + relationId);
        String relatedTableId = current.id.equals(relation.sourceTableId)
                ? relation.targetTableId : relation.sourceTableId;
        SysDataTable related = tableService.requireTableById(relatedTableId);
        return tableService.fieldsOf(related.id).stream()
                .filter(field -> field.fieldCode.equals(fieldCode) && Integer.valueOf(1).equals(field.status)
                        && !"is_deleted".equals(field.fieldCode) && !TableRelationService.isManagedField(field))
                .findFirst().orElseThrow(() -> BizException.badRequest(
                        "关联列表字段不存在或不可用: " + related.tableCode + "." + fieldCode));
    }

    private String listColumnKey(String relationId, String fieldCode) {
        return relationId == null ? fieldCode : relationId + ":" + fieldCode;
    }

    private String defaultOperator(SysDataField f) {
        FieldType type = FieldType.of(f.fieldType);
        if (type.isNumeric() || type.isDateLike()) {
            return "EQ";
        }
        if (type == FieldType.RELATION) {
            return "LIKE";
        }
        if (type == FieldType.ENUM) {
            return "EQ";
        }
        return "LIKE";
    }

    private Set<String> relationSearchOperators(FieldType type) {
        if (type.isTextLike()) {
            return Set.of("EQ", "NE", "LIKE", "IN", "IS_NULL", "IS_NOT_NULL");
        }
        if (type.isNumeric() || type.isDateLike()) {
            return Set.of("EQ", "NE", "IN", "IS_NULL", "IS_NOT_NULL");
        }
        return Set.of("IS_NULL", "IS_NOT_NULL");
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public void saveList(String tableCode, String listCode, Map<String, Object> payload) {
        validateListCode(listCode);
        SysDataTable t = tableService.requireTable(tableCode);
        String now = Ids.now();
        SysListLayout layout = findListLayout(t.id, listCode);
        boolean isNew = layout == null;
        if (isNew && !"DEFAULT".equals(listCode)) {
            throw BizException.notFound("列表不存在: " + listCode);
        }
        if (isNew) {
            layout = new SysListLayout();
            layout.id = Ids.uuid();
            layout.tableId = t.id;
            layout.listCode = listCode;
            layout.listName = "默认列表";
            layout.createTime = now;
        }
        if (payload.get("listName") instanceof String name && !name.isBlank()) {
            layout.listName = name.trim();
        }
        layout.pageSize = payload.get("pageSize") instanceof Number n ? n.intValue() : 10;
        layout.defaultSearchExpanded = boolInt(payload.get("defaultSearchExpanded"), false);
        layout.keywordSearchEnabled = boolInt(payload.get("keywordSearchEnabled"), false);
        if (payload.get("searchColumns") != null) {
            layout.searchColumns = validateSearchColumns(payload.get("searchColumns"));
        } else if (isNew) {
            layout.searchColumns = 2;
        }
        layout.defaultSort = payload.get("defaultSort") == null ? null : JsonUtil.toJson(payload.get("defaultSort"));
        layout.keywordFields = payload.get("keywordFields") == null ? null : JsonUtil.toJson(payload.get("keywordFields"));
        layout.updateTime = now;
        if (isNew) {
            listMapper.insert(layout);
        } else {
            listMapper.updateById(layout);
        }
        listItemMapper.delete(new QueryWrapper<SysListLayoutItem>().eq("layout_id", layout.id));
        List<Map<String, Object>> items = (List<Map<String, Object>>) payload.getOrDefault("items", List.of());
        Map<String, com.datahub.metadata.entity.SysTableRelation> relations = oneToOneRelations(t);
        Set<String> columnKeys = new HashSet<>();
        int sort = 10;
        for (Map<String, Object> m : items) {
            String fieldCode = Objects.toString(m.get("fieldCode"), "");
            String relationId = Objects.toString(m.get("relationId"), "").trim();
            if (relationId.isEmpty()) relationId = null;
            SysDataField f = requireListColumnField(t, relations, relationId, fieldCode);
            if (!columnKeys.add(listColumnKey(relationId, f.fieldCode))) {
                throw BizException.badRequest("列表列不能重复: " + f.fieldCode);
            }
            boolean related = relationId != null;
            boolean query = boolInt(m.get("isQuery"), false) == 1;
            if (related && query) {
                throw BizException.badRequest("关联表字段只能作为列表列，不能配置搜索项: " + f.fieldCode);
            }
            if (!related && query && (FieldType.of(f.fieldType) == FieldType.FILE || FieldType.of(f.fieldType) == FieldType.IMAGE)) {
                throw BizException.badRequest("文件、图像类字段不能配置为搜索项: " + f.fieldCode);
            }
            SysListLayoutItem item = new SysListLayoutItem();
            item.id = Ids.uuid();
            item.layoutId = layout.id;
            item.fieldId = f.id;
            item.relationId = relationId;
            item.sortNo = m.get("sortNo") instanceof Number n ? n.intValue() : sort;
            item.width = m.get("width") instanceof Number n ? n.intValue() : null;
            item.align = m.get("align") == null ? "left" : m.get("align").toString();
            item.fixed = (String) m.get("fixed");
            item.sortable = related ? 0 : boolInt(m.get("sortable"), true);
            item.visible = boolInt(m.get("visible"), true);
            item.isQuery = !related && query ? 1 : 0;
            item.queryOperator = related ? null : (String) m.get("queryOperator");
            item.querySortNo = m.get("querySortNo") instanceof Number n ? n.intValue() : sort;
            item.queryWidth = related ? null : m.get("queryWidth") instanceof Number n ? n.intValue() : null;
            Object dqv = m.get("defaultQueryValue");
            item.defaultQueryValue = related || dqv == null ? null : (dqv instanceof String s ? s : JsonUtil.toJson(dqv));
            String relationFieldCode = related ? null
                    : m.get("relationFieldCode") instanceof String code ? code.trim() : null;
            SysDataField defaultField = f;
            if (!related && FieldType.of(f.fieldType) == FieldType.RELATION && item.isQuery == 1) {
                Map<String, Object> relation = tableService.relationDetail(f.id);
                String targetTableCode = relation == null ? null : (String) relation.get("targetTableCode");
                if (targetTableCode == null || relationFieldCode == null || relationFieldCode.isBlank()) {
                    throw BizException.badRequest("关联搜索项必须选择被关联字段: " + f.fieldCode);
                }
                SysDataTable targetTable = tableService.requireTable(targetTableCode);
                SysDataField searchField = tableService.requireField(targetTable.id, relationFieldCode);
                defaultField = searchField;
                if ("is_deleted".equals(searchField.fieldCode)) {
                    throw BizException.badRequest("关联搜索字段不能为删除标记: " + f.fieldCode);
                }
                if (FieldType.of(searchField.fieldType) == FieldType.FILE || FieldType.of(searchField.fieldType) == FieldType.IMAGE) {
                    throw BizException.badRequest("文件、图像类字段不能配置为关联搜索字段: " + searchField.fieldCode);
                }
                String operator = item.queryOperator == null ? defaultOperator(f) : item.queryOperator.toUpperCase();
                if (!relationSearchOperators(FieldType.of(searchField.fieldType)).contains(operator)) {
                    throw BizException.badRequest("关联字段 " + searchField.fieldCode + " 不支持操作符 " + operator);
                }
                item.relationFieldCode = relationFieldCode;
            } else if (relationFieldCode != null && !relationFieldCode.isBlank()) {
                throw BizException.badRequest("仅关联字段可配置关联搜索字段: " + f.fieldCode);
            }
            if (item.isQuery == 1) {
                validateQueryDefault(defaultField, item.queryOperator, item.defaultQueryValue);
            }
            listItemMapper.insert(item);
            sort += 10;
        }
        opLog.log("LIST_ALTER", "TABLE", tableCode, t.id, "保存列表布局 " + listCode);
    }

    private int validateSearchColumns(Object value) {
        if (!(value instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())) {
            throw BizException.badRequest("搜索栏列数必须为 1-4 的整数");
        }
        int columns = number.intValue();
        if (columns < 1 || columns > 4) {
            throw BizException.badRequest("搜索栏列数必须为 1-4 的整数");
        }
        return columns;
    }

    private void validateQueryDefault(SysDataField field, String operator, String raw) {
        if (raw == null || raw.isBlank() || "IS_NULL".equals(operator) || "IS_NOT_NULL".equals(operator)) {
            return;
        }
        Object value;
        try {
            value = JsonUtil.mapper().readValue(raw, Object.class);
        } catch (Exception e) {
            value = raw;
        }
        if (value instanceof Map<?, ?> preset && preset.containsKey("preset")
                && (FieldType.of(field.fieldType) == FieldType.DATE || FieldType.of(field.fieldType) == FieldType.DATETIME)) {
            return;
        }
        if (value instanceof List<?> values) {
            for (Object item : values) {
                fieldValidator.validateSearchDefault(field, Objects.toString(item, ""));
            }
            return;
        }
        if ("IN".equals(operator)) {
            for (String item : raw.split("[,，]", -1)) {
                fieldValidator.validateSearchDefault(field, item);
            }
            return;
        }
        fieldValidator.validateSearchDefault(field, Objects.toString(value, ""));
    }

    private SysListLayout findListLayout(String tableId, String listCode) {
        return listMapper.selectOne(new QueryWrapper<SysListLayout>()
                .eq("table_id", tableId).eq("list_code", listCode));
    }

    private int countListReferences(String tableId, String listCode) {
        int count = 0;
        for (SysDetailLayout detail : detailMapper.selectList(null)) {
            Map<String, Object> config = JsonUtil.toMap(detail.config);
            Map<String, com.datahub.metadata.entity.SysTableRelation> relations = relationService
                    .relationsOf(tableService.requireTableById(detail.tableId).tableCode).stream()
                    .collect(java.util.stream.Collectors.toMap(relation -> relation.id, relation -> relation));
            List<Map<String, Object>> lists = new ArrayList<>();
            collectDetailRelationLists(config.get("structure"), lists);
            for (Map<String, Object> item : lists) {
                var relation = relations.get(item.get("relationId"));
                if (relation == null) continue;
                String relatedTableId = detail.tableId.equals(relation.sourceTableId)
                        ? relation.targetTableId : relation.sourceTableId;
                if (tableId.equals(relatedTableId) && listCode.equals(item.get("listCode"))) count++;
            }
        }
        return count;
    }

    @SuppressWarnings("unchecked")
    private static void collectDetailRelationLists(Object raw, List<Map<String, Object>> target) {
        if (!(raw instanceof List<?> nodes)) return;
        for (Object value : nodes) {
            if (!(value instanceof Map<?, ?> node)) continue;
            String type = Objects.toString(node.get("type"), "");
            if ("RELATION_LIST".equals(type)) {
                target.add((Map<String, Object>) node);
            } else if ("CONTAINER".equals(type)) {
                collectDetailRelationLists(node.get("children"), target);
            } else if ("TABS".equals(type) && node.get("tabs") instanceof List<?> tabs) {
                for (Object rawTab : tabs) {
                    if (rawTab instanceof Map<?, ?> tab) collectDetailRelationLists(tab.get("nodes"), target);
                }
            }
        }
    }

    private void validateListCode(String listCode) {
        if (!"DEFAULT".equals(listCode)
                && (listCode == null || !listCode.matches("^[a-z][a-z0-9_]{0,30}$"))) {
            throw BizException.badRequest("列表编码必须为小写字母开头，仅含小写字母/数字/下划线");
        }
    }

    public List<Map<String, Object>> listDetails(String tableCode) {
        SysDataTable table = tableService.requireTable(tableCode);
        List<SysDetailLayout> layouts = detailMapper.selectList(new QueryWrapper<SysDetailLayout>()
                .eq("table_id", table.id).orderByAsc("create_time"));
        List<Map<String, Object>> result = new ArrayList<>();
        for (SysDetailLayout layout : layouts) {
            result.add(Map.of("detailCode", layout.detailCode, "detailName", layout.detailName));
        }
        if (result.stream().noneMatch(item -> "DEFAULT".equals(item.get("detailCode")))) {
            result.add(0, Map.of("detailCode", "DEFAULT", "detailName", "默认详情"));
        }
        return result;
    }

    @Transactional
    public void createDetail(String tableCode, String detailCode, String detailName) {
        validateDetailCode(detailCode);
        if ("DEFAULT".equals(detailCode)) {
            throw BizException.conflict("默认详情已存在");
        }
        SysDataTable table = tableService.requireTable(tableCode);
        if (detailMapper.selectCount(new QueryWrapper<SysDetailLayout>()
                .eq("table_id", table.id).eq("detail_code", detailCode)) > 0) {
            throw BizException.conflict("详情编码已存在: " + detailCode);
        }
        String now = Ids.now();
        SysDetailLayout layout = new SysDetailLayout();
        layout.id = Ids.uuid();
        layout.tableId = table.id;
        layout.detailCode = detailCode;
        layout.detailName = detailName == null || detailName.isBlank() ? detailCode : detailName.trim();
        layout.config = JsonUtil.toJson(defaultDetailConfig());
        layout.createTime = now;
        layout.updateTime = now;
        detailMapper.insert(layout);
        opLog.log("FORM_ALTER", "TABLE", tableCode, table.id, "新建详情 " + detailCode);
    }

    @Transactional
    public void deleteDetail(String tableCode, String detailCode) {
        if ("DEFAULT".equals(detailCode)) {
            throw BizException.forbidden("默认详情不可删除");
        }
        SysDataTable table = tableService.requireTable(tableCode);
        SysDetailLayout layout = findDetailLayout(table.id, detailCode);
        if (layout == null) {
            throw BizException.notFound("详情不存在: " + detailCode);
        }
        if (buttonService.countByDetail(table.id, detailCode) > 0) {
            throw BizException.conflict("该详情已被按钮引用，无法删除");
        }
        detailMapper.deleteById(layout.id);
        opLog.log("FORM_ALTER", "TABLE", tableCode, table.id, "删除详情 " + detailCode);
    }

    public Map<String, Object> getDetail(String tableCode, String detailCode) {
        validateDetailCode(detailCode);
        SysDataTable table = tableService.requireTable(tableCode);
        SysDetailLayout layout = findDetailLayout(table.id, detailCode);
        if (layout == null) {
            if (!"DEFAULT".equals(detailCode)) {
                throw BizException.notFound("详情不存在: " + detailCode);
            }
            return defaultDetailConfig();
        }
        Map<String, Object> result = new LinkedHashMap<>(JsonUtil.toMap(layout.config));
        result.put("detailCode", layout.detailCode);
        result.put("detailName", layout.detailName);
        return result;
    }

    @Transactional
    public void saveDetail(String tableCode, String detailCode, Map<String, Object> config) {
        validateDetailCode(detailCode);
        SysDataTable table = tableService.requireTable(tableCode);
        Map<String, Object> normalized = normalizeDetailConfig(table, config);
        String now = Ids.now();
        SysDetailLayout layout = findDetailLayout(table.id, detailCode);
        if (layout == null && !"DEFAULT".equals(detailCode)) {
            throw BizException.notFound("详情不存在: " + detailCode);
        }
        boolean isNew = layout == null;
        if (isNew) {
            layout = new SysDetailLayout();
            layout.id = Ids.uuid();
            layout.tableId = table.id;
            layout.detailCode = detailCode;
            layout.detailName = "默认详情";
            layout.createTime = now;
        }
        if (config.get("detailName") instanceof String name && !name.isBlank()) {
            layout.detailName = name.trim();
        }
        layout.config = JsonUtil.toJson(normalized);
        layout.updateTime = now;
        if (isNew) {
            detailMapper.insert(layout);
        } else {
            detailMapper.updateById(layout);
        }
        opLog.log("FORM_ALTER", "TABLE", tableCode, table.id, "保存详情布局 " + detailCode);
    }

    private SysDetailLayout findDetailLayout(String tableId, String detailCode) {
        return detailMapper.selectOne(new QueryWrapper<SysDetailLayout>()
                .eq("table_id", tableId).eq("detail_code", detailCode));
    }

    private void validateDetailCode(String detailCode) {
        if (!"DEFAULT".equals(detailCode)
                && (detailCode == null || !detailCode.matches("^[a-z][a-z0-9_]{0,30}$"))) {
            throw BizException.badRequest("详情编码必须为小写字母开头，仅含小写字母/数字/下划线");
        }
    }

    private Map<String, Object> defaultDetailConfig() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("detailCode", "DEFAULT");
        result.put("detailName", "默认详情");
        result.put("structure", List.of());
        result.put("relations", Map.of());
        result.put("relationLists", List.of());
        return result;
    }

    private Map<String, Object> normalizeDetailConfig(SysDataTable table, Map<String, Object> config) {
        if (!(config.get("structure") instanceof List<?> structure)) {
            throw BizException.badRequest("详情结构必须是组件列表");
        }
        Map<String, SysDataField> available = new HashMap<>();
        for (SysDataField field : userFields(table)) {
            if (!TableRelationService.isManagedField(field)) {
                available.put(field.fieldCode, field);
            }
        }
        Map<String, com.datahub.metadata.entity.SysTableRelation> relationById = relationService.relationsOf(table.tableCode).stream()
                .collect(java.util.stream.Collectors.toMap(relation -> relation.id, relation -> relation));
        DetailNormalization context = new DetailNormalization(table, available, relationById);
        List<Map<String, Object>> nodes = normalizeDetailNodes(structure, context, false);
        context.structure.addAll(nodes);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("structure", nodes);
        result.put("relations", normalizeDetailRelations(config.get("relations"), context));
        result.put("relationLists", context.relationLists());
        return result;
    }

    private List<Map<String, Object>> normalizeDetailNodes(Object raw, DetailNormalization context,
                                                            boolean tabContent) {
        if (!(raw instanceof List<?> list)) {
            throw BizException.badRequest("详情组件格式不正确");
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object value : list) {
            if (!(value instanceof Map<?, ?> node)) {
                throw BizException.badRequest("详情组件格式不正确");
            }
            String type = Objects.toString(node.get("type"), "");
            if (!List.of("CONTAINER", "BASIC_DATA", "RELATION_LIST", "TABS").contains(type)) {
                throw BizException.badRequest("未知详情组件类型: " + type);
            }
            if (tabContent && !List.of("BASIC_DATA", "RELATION_LIST").contains(type)) {
                throw BizException.badRequest("多标签内容仅支持基础数据或关联列表");
            }
            String id = Objects.toString(node.get("id"), "").trim();
            if (id.isEmpty() || !context.nodeIds.add(id)) {
                throw BizException.badRequest("详情组件 ID 不能为空或重复");
            }
            String title = Objects.toString(node.get("title"), "").trim();
            if (title.length() > 50) {
                throw BizException.badRequest("详情组件标题不能超过 50 个字符");
            }
            Map<String, Object> normalized = new LinkedHashMap<>();
            normalized.put("id", id);
            normalized.put("type", type);
            normalized.put("title", title);
            normalized.put("height", normalizeDetailHeight(node.get("height")));
            if ("CONTAINER".equals(type)) {
                normalized.put("children", normalizeDetailNodes(node.get("children"), context, false));
            } else if ("BASIC_DATA".equals(type)) {
                normalized.putAll(normalizeBasicData(node, context));
            } else if ("RELATION_LIST".equals(type)) {
                normalized.putAll(normalizeRelationList(node, context));
            } else {
                normalized.put("tabs", normalizeDetailTabs(node.get("tabs"), context));
            }
            result.add(normalized);
        }
        return result;
    }

    private Map<String, Object> normalizeDetailHeight(Object raw) {
        if (raw != null && !(raw instanceof Map<?, ?>)) {
            throw BizException.badRequest("详情组件高度配置格式不正确");
        }
        String mode = raw instanceof Map<?, ?> height
                ? Objects.toString(height.get("mode"), "AUTO") : "AUTO";
        if (!List.of("FULL", "FIXED", "AUTO").contains(mode)) {
            throw BizException.badRequest("详情组件高度模式必须为撑满、固定像素或适应内容");
        }
        Map<String, Object> height = new LinkedHashMap<>();
        height.put("mode", mode);
        if ("FIXED".equals(mode)) {
            Object value = raw instanceof Map<?, ?> config ? config.get("px") : null;
            int px = value instanceof Number n ? n.intValue() : 0;
            if (px < 1 || px > 10000) {
                throw BizException.badRequest("详情组件固定高度必须为 1-10000 像素");
            }
            height.put("px", px);
        }
        return height;
    }

    private Map<String, Object> normalizeBasicData(Map<?, ?> node, DetailNormalization context) {
        int columns = node.get("columns") instanceof Number n ? n.intValue() : 2;
        if (columns < 1 || columns > 7) {
            throw BizException.badRequest("基础数据组件列数必须为 1-7");
        }
        if (!(node.get("items") instanceof List<?> rawItems)) {
            throw BizException.badRequest("基础数据组件字段必须是列表");
        }
        List<Map<String, Object>> items = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (Object value : rawItems) {
            if (!(value instanceof Map<?, ?> item)) {
                throw BizException.badRequest("基础数据组件字段格式不正确");
            }
            String kind = Objects.toString(item.get("kind"), "FIELD");
            int span = item.get("span") instanceof Number n ? n.intValue() : 1;
            if (span < 1 || span > columns) {
                throw BizException.badRequest("基础数据字段占用列数必须为 1-" + columns);
            }
            String fieldCode = Objects.toString(item.get("fieldCode"), "");
            String uniqueKey;
            if ("FIELD".equals(kind)) {
                if (!context.available.containsKey(fieldCode)) {
                    throw BizException.badRequest("详情字段不存在或不可用: " + fieldCode);
                }
                uniqueKey = context.table.tableCode + "." + fieldCode;
            } else if ("RELATION_FIELD".equals(kind)) {
                String relationId = Objects.toString(item.get("relationId"), "");
                String tableCode = Objects.toString(item.get("tableCode"), "");
                if (!context.relationById.containsKey(relationId) || tableCode.isBlank() || fieldCode.isBlank()) {
                    throw BizException.badRequest("关联详情字段格式不正确: " + relationId);
                }
                uniqueKey = tableCode + "." + fieldCode;
                context.addRelationItem(relationId, tableCode, fieldCode,
                        Objects.toString(item.get("label"), "").trim());
            } else {
                throw BizException.badRequest("未知详情字段类型: " + kind);
            }
            if (!used.add(uniqueKey)) {
                throw BizException.badRequest("同一基础数据组件内字段不能重复: " + fieldCode);
            }
            Map<String, Object> normalized = new LinkedHashMap<>();
            normalized.put("kind", kind);
            normalized.put("fieldCode", fieldCode);
            normalized.put("span", span);
            if ("RELATION_FIELD".equals(kind)) {
                normalized.put("relationId", item.get("relationId"));
                normalized.put("tableCode", item.get("tableCode"));
            }
            String label = Objects.toString(item.get("label"), "").trim();
            if (!label.isEmpty()) normalized.put("label", label);
            items.add(normalized);
        }
        return Map.of("columns", columns, "items", items);
    }

    private Map<String, Object> normalizeRelationList(Map<?, ?> node, DetailNormalization context) {
        String relationId = Objects.toString(node.get("relationId"), "");
        if (!context.relationById.containsKey(relationId)) {
            throw BizException.badRequest("关联列表包含无关表关联: " + relationId);
        }
        if (!context.usedRelationLists.add(relationId)) {
            throw BizException.badRequest("同一表关联不能重复配置列表: " + relationId);
        }
        String listCode = Objects.toString(node.get("listCode"), "DEFAULT");
        validateListCode(listCode);
        var relation = context.relationById.get(relationId);
        String relatedTableId = context.table.id.equals(relation.sourceTableId)
                ? relation.targetTableId : relation.sourceTableId;
        if (findListLayout(relatedTableId, listCode) == null && !"DEFAULT".equals(listCode)) {
            throw BizException.badRequest("关联列表设计不存在: " + listCode);
        }
        Map<String, Object> normalized = new LinkedHashMap<>();
        normalized.put("relationId", relationId);
        normalized.put("listCode", listCode);
        normalized.put("visible", boolValue(node.get("visible"), true));
        return normalized;
    }

    private List<Map<String, Object>> normalizeDetailTabs(Object raw, DetailNormalization context) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw BizException.badRequest("多标签栏至少需要一个标签");
        }
        List<Map<String, Object>> tabs = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (Object value : list) {
            if (!(value instanceof Map<?, ?> tab)) {
                throw BizException.badRequest("多标签栏标签格式不正确");
            }
            String id = Objects.toString(tab.get("id"), "").trim();
            String title = Objects.toString(tab.get("title"), "").trim();
            if (id.isEmpty() || !ids.add(id)) {
                throw BizException.badRequest("多标签栏标签 ID 不能为空或重复");
            }
            if (title.length() > 50) {
                throw BizException.badRequest("多标签栏标签标题不能超过 50 个字符");
            }
            Object rawNodes = tab.get("nodes");
            List<Map<String, Object>> nodes = rawNodes == null ? List.of()
                    : normalizeDetailNodes(rawNodes, context, true);
            if (nodes.size() > 1) {
                throw BizException.badRequest("每个标签只能配置一个内容组件");
            }
            tabs.add(Map.of("id", id, "title", title, "nodes", nodes));
        }
        return tabs;
    }

    private Map<String, Object> normalizeDetailRelations(Object raw, DetailNormalization context) {
        if (raw != null && !(raw instanceof Map<?, ?>)) {
            throw BizException.badRequest("关联详情配置格式不正确");
        }
        Map<?, ?> relationConfigs = raw instanceof Map<?, ?> m ? m : Map.of();
        Set<String> configuredRelationIds = new LinkedHashSet<>(context.derivedRelationItems.keySet());
        context.relationLists().forEach(node -> configuredRelationIds.add(Objects.toString(node.get("relationId"), "")));
        for (Object relationId : relationConfigs.keySet()) {
            String id = Objects.toString(relationId, "");
            if (!context.relationById.containsKey(id)) {
                throw BizException.badRequest("关联详情配置包含无关表关联: " + id);
            }
        }
        Map<String, Object> normalizedRelations = new LinkedHashMap<>();
        for (String relationId : configuredRelationIds) {
            if (!context.relationById.containsKey(relationId)) {
                throw BizException.badRequest("关联详情配置包含无关表关联: " + relationId);
            }
            Object rawConfig = relationConfigs.get(relationId);
            if (rawConfig != null && !(rawConfig instanceof Map<?, ?>)) {
                throw BizException.badRequest("关联详情配置格式不正确: " + relationId);
            }
            Map<?, ?> relationConfig = rawConfig instanceof Map<?, ?> m ? m : Map.of();
            Object displayItems = context.derivedRelationItems.containsKey(relationId)
                    ? new ArrayList<>(context.derivedRelationItems.get(relationId).values())
                    : List.of();
            normalizedRelations.put(relationId, relationService.normalizeDetailRelationConfig(
                    relationId, displayItems, relationConfig.get("childItems")));
        }
        return normalizedRelations;
    }

    private static final class DetailNormalization {
        private final SysDataTable table;
        private final Map<String, SysDataField> available;
        private final Map<String, com.datahub.metadata.entity.SysTableRelation> relationById;
        private final List<Map<String, Object>> structure = new ArrayList<>();
        private final Set<String> nodeIds = new HashSet<>();
        private final Set<String> usedRelationLists = new HashSet<>();
        private final Map<String, Map<String, Map<String, Object>>> derivedRelationItems = new LinkedHashMap<>();

        private DetailNormalization(SysDataTable table, Map<String, SysDataField> available,
                                    Map<String, com.datahub.metadata.entity.SysTableRelation> relationById) {
            this.table = table;
            this.available = available;
            this.relationById = relationById;
        }

        private void addRelationItem(String relationId, String tableCode, String fieldCode, String label) {
            String key = tableCode + "." + fieldCode;
            Map<String, Map<String, Object>> items = derivedRelationItems.computeIfAbsent(relationId,
                    ignored -> new LinkedHashMap<>());
            if (items.containsKey(key)) return;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("tableCode", tableCode);
            item.put("fieldCode", fieldCode);
            if (!label.isEmpty()) item.put("label", label);
            items.put(key, item);
        }

        private List<Map<String, Object>> relationLists() {
            List<Map<String, Object>> lists = new ArrayList<>();
            collectDetailRelationLists(structure, lists);
            return lists;
        }
    }

    private boolean boolValue(Object v, boolean def) {
        return v == null ? def : boolInt(v, def) == 1;
    }

    private Integer boolInt(Object v, boolean def) {
        if (v == null) {
            return def ? 1 : 0;
        }
        if (v instanceof Boolean b) {
            return b ? 1 : 0;
        }
        if (v instanceof Number n) {
            return n.intValue() != 0 ? 1 : 0;
        }
        return Boolean.parseBoolean(v.toString()) ? 1 : 0;
    }
}