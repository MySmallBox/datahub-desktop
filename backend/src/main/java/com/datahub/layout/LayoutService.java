package com.datahub.layout;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.engine.FieldType;
import com.datahub.layout.entity.*;
import com.datahub.layout.mapper.*;
import com.datahub.metadata.DataTableService;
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
    private final OperationLogService opLog;
    private final ButtonService buttonService;

    public LayoutService(DataTableService tableService, FormLayoutMapper formMapper,
                         FormLayoutItemMapper formItemMapper, ListLayoutMapper listMapper,
                         ListLayoutItemMapper listItemMapper, DetailLayoutMapper detailMapper,
                         OperationLogService opLog, ButtonService buttonService) {
        this.tableService = tableService;
        this.formMapper = formMapper;
        this.formItemMapper = formItemMapper;
        this.listMapper = listMapper;
        this.listItemMapper = listItemMapper;
        this.detailMapper = detailMapper;
        this.opLog = opLog;
        this.buttonService = buttonService;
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
        return buttonService.list(tableService.list().stream()
                .filter(x -> x.id.equals(tableId)).findFirst().map(x -> x.tableCode).orElse(""))
                .stream().filter(b -> formCode.equals(b.formCode)).mapToInt(b -> 1).sum();
    }

    private List<SysDataField> userFields(SysDataTable t) {
        return tableService.fieldsOf(t.id).stream()
                .filter(f -> Integer.valueOf(0).equals(f.isSystem) && Integer.valueOf(1).equals(f.status))
                .toList();
    }

    public Map<String, Object> getForm(String tableCode) {
        return getForm(tableCode, "DEFAULT");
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
    public void saveForm(String tableCode, Map<String, Object> payload) {
        saveForm(tableCode, "DEFAULT", payload);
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

    public Map<String, Object> getList(String tableCode) {
        SysDataTable t = tableService.requireTable(tableCode);
        SysListLayout layout = listMapper.selectOne(new QueryWrapper<SysListLayout>().eq("table_id", t.id));
        List<SysDataField> fields = userFields(t);
        Map<String, SysListLayoutItem> itemMap = new HashMap<>();
        if (layout != null) {
            for (SysListLayoutItem item : listItemMapper.selectList(
                    new QueryWrapper<SysListLayoutItem>().eq("layout_id", layout.id).orderByAsc("sort_no"))) {
                itemMap.put(item.fieldId, item);
            }
        }
        List<Map<String, Object>> items = new ArrayList<>();
        int sort = 10;
        int querySort = 10;
        int colIndex = 0;
        for (SysDataField f : fields) {
            SysListLayoutItem item = itemMap.get(f.id);
            boolean defaultVisible = colIndex < 8;
            boolean defaultQuery = colIndex < 4 && FieldType.of(f.fieldType).isTextLike();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("fieldCode", f.fieldCode);
            m.put("field", f);
            m.put("relation", FieldType.of(f.fieldType) == FieldType.RELATION ? tableService.relationDetail(f.id) : null);
            m.put("sortNo", item != null ? item.sortNo : sort);
            m.put("width", item == null ? null : item.width);
            m.put("align", item != null ? item.align : "left");
            m.put("fixed", item == null ? null : item.fixed);
            m.put("sortable", item != null && Integer.valueOf(1).equals(item.sortable));
            m.put("visible", item != null ? Integer.valueOf(1).equals(item.visible) : defaultVisible);
            m.put("isQuery", item != null ? Integer.valueOf(1).equals(item.isQuery) : defaultQuery);
            m.put("queryOperator", item != null && item.queryOperator != null ? item.queryOperator : defaultOperator(f));
            m.put("querySortNo", item != null ? item.querySortNo : querySort);
            m.put("queryWidth", item == null ? null : item.queryWidth);
            m.put("defaultQueryValue", item == null ? null : item.defaultQueryValue);
            m.put("displayFieldCode", item == null ? null : item.displayFieldCode);
            items.add(m);
            sort += 10;
            querySort += 10;
            colIndex++;
        }
        items.sort(Comparator.comparingInt(a -> ((Number) a.get("sortNo")).intValue()));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pageSize", layout == null ? 20 : layout.pageSize);
        result.put("defaultSort", layout == null || layout.defaultSort == null
                ? List.of(Map.of("fieldCode", "update_time", "dir", "DESC")) : JsonUtil.fromJson(layout.defaultSort, List.class));
        result.put("keywordFields", layout == null || layout.keywordFields == null ? List.of() : JsonUtil.toStringList(layout.keywordFields));
        result.put("buttonConfig", buttonService.toConfig(tableCode));
        result.put("items", items);
        return result;
    }

    private String defaultOperator(SysDataField f) {
        FieldType type = FieldType.of(f.fieldType);
        if (type.isNumeric() || type.isDateLike()) {
            return "EQ";
        }
        if (type == FieldType.ENUM || type == FieldType.RELATION) {
            return "EQ";
        }
        return "LIKE";
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public void saveList(String tableCode, Map<String, Object> payload) {
        SysDataTable t = tableService.requireTable(tableCode);
        String now = Ids.now();
        SysListLayout layout = listMapper.selectOne(new QueryWrapper<SysListLayout>().eq("table_id", t.id));
        boolean isNew = layout == null;
        if (isNew) {
            layout = new SysListLayout();
            layout.id = Ids.uuid();
            layout.tableId = t.id;
            layout.createTime = now;
        }
        layout.pageSize = payload.get("pageSize") instanceof Number n ? n.intValue() : 20;
        layout.defaultSort = payload.get("defaultSort") == null ? null : JsonUtil.toJson(payload.get("defaultSort"));
        layout.keywordFields = payload.get("keywordFields") == null ? null : JsonUtil.toJson(payload.get("keywordFields"));
        layout.buttonConfig = payload.get("buttonConfig") == null ? null : JsonUtil.toJson(payload.get("buttonConfig"));
        layout.updateTime = now;
        if (isNew) {
            listMapper.insert(layout);
        } else {
            listMapper.updateById(layout);
        }
        listItemMapper.delete(new QueryWrapper<SysListLayoutItem>().eq("layout_id", layout.id));
        List<Map<String, Object>> items = (List<Map<String, Object>>) payload.getOrDefault("items", List.of());
        int sort = 10;
        for (Map<String, Object> m : items) {
            String fieldCode = (String) m.get("fieldCode");
            SysDataField f = tableService.requireField(t.id, fieldCode);
            SysListLayoutItem item = new SysListLayoutItem();
            item.id = Ids.uuid();
            item.layoutId = layout.id;
            item.fieldId = f.id;
            item.sortNo = m.get("sortNo") instanceof Number n ? n.intValue() : sort;
            item.width = m.get("width") instanceof Number n ? n.intValue() : null;
            item.align = m.get("align") == null ? "left" : m.get("align").toString();
            item.fixed = (String) m.get("fixed");
            item.sortable = boolInt(m.get("sortable"), true);
            item.visible = boolInt(m.get("visible"), true);
            item.isQuery = boolInt(m.get("isQuery"), false);
            item.queryOperator = (String) m.get("queryOperator");
            item.querySortNo = m.get("querySortNo") instanceof Number n ? n.intValue() : sort;
            item.queryWidth = m.get("queryWidth") instanceof Number n ? n.intValue() : null;
            Object dqv = m.get("defaultQueryValue");
            item.defaultQueryValue = dqv == null ? null : (dqv instanceof String s ? s : JsonUtil.toJson(dqv));
            item.displayFieldCode = (String) m.get("displayFieldCode");
            listItemMapper.insert(item);
            sort += 10;
        }
        opLog.log("LIST_ALTER", "TABLE", tableCode, t.id, "保存列表布局");
    }

    public Map<String, Object> getDetail(String tableCode) {
        SysDataTable t = tableService.requireTable(tableCode);
        SysDetailLayout layout = detailMapper.selectOne(new QueryWrapper<SysDetailLayout>().eq("table_id", t.id));
        if (layout != null) {
            return JsonUtil.toMap(layout.config);
        }
        List<String> codes = userFields(t).stream().map(f -> f.fieldCode).toList();
        Map<String, Object> def = new LinkedHashMap<>();
        def.put("columns", 2);
        def.put("groups", List.of(Map.of("title", "基本信息", "fields", codes)));
        return def;
    }

    @Transactional
    public void saveDetail(String tableCode, Map<String, Object> config) {
        SysDataTable t = tableService.requireTable(tableCode);
        String now = Ids.now();
        SysDetailLayout layout = detailMapper.selectOne(new QueryWrapper<SysDetailLayout>().eq("table_id", t.id));
        boolean isNew = layout == null;
        if (isNew) {
            layout = new SysDetailLayout();
            layout.id = Ids.uuid();
            layout.tableId = t.id;
            layout.createTime = now;
        }
        layout.config = JsonUtil.toJson(config);
        layout.updateTime = now;
        if (isNew) {
            detailMapper.insert(layout);
        } else {
            detailMapper.updateById(layout);
        }
        opLog.log("FORM_ALTER", "TABLE", tableCode, t.id, "保存详情布局");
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