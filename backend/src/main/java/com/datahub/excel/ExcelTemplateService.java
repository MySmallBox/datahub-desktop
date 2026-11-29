package com.datahub.excel;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.engine.FieldType;
import com.datahub.excel.entity.SysImportExportTemplate;
import com.datahub.excel.mapper.ExcelTemplateMapper;
import com.datahub.layout.entity.SysTableButton;
import com.datahub.layout.mapper.TableButtonMapper;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.metadata.entity.SysDataTable;
import com.datahub.system.OperationLogService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ExcelTemplateService {

    public static final String DEFAULT_CODE = "DEFAULT";
    private static final List<String> TYPES = List.of("IMPORT", "EXPORT");

    private final ExcelTemplateMapper mapper;
    private final TableButtonMapper buttonMapper;
    private final DataTableService tableService;
    private final OperationLogService opLog;

    public ExcelTemplateService(ExcelTemplateMapper mapper, TableButtonMapper buttonMapper,
                                DataTableService tableService, OperationLogService opLog) {
        this.mapper = mapper;
        this.buttonMapper = buttonMapper;
        this.tableService = tableService;
        this.opLog = opLog;
    }

    @Transactional
    public List<Map<String, Object>> listTemplates(String tableCode) {
        SysDataTable table = tableService.requireTable(tableCode);
        ensureDefault(table, "IMPORT");
        ensureDefault(table, "EXPORT");
        List<SysImportExportTemplate> rows = mapper.selectList(new QueryWrapper<SysImportExportTemplate>()
                .eq("table_id", table.id)
                .orderByDesc("is_default")
                .orderByAsc("create_time"));
        List<Map<String, Object>> result = new ArrayList<>();
        for (SysImportExportTemplate row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", row.id);
            item.put("templateCode", row.templateCode);
            item.put("templateName", row.templateName);
            item.put("templateType", row.templateType);
            item.put("isDefault", Integer.valueOf(1).equals(row.isDefault));
            item.put("fieldCount", fieldsOfTemplate(table, row).size());
            result.add(item);
        }
        return result;
    }

    @Transactional
    public Map<String, Object> getTemplate(String tableCode, String type, String templateCode) {
        SysDataTable table = tableService.requireTable(tableCode);
        validateType(type);
        ensureDefault(table, type);
        SysImportExportTemplate template = resolveTemplate(table, type, templateCode);
        Map<String, Object> result = metadata(template);
        result.put("fields", fieldsOfTemplate(table, template).stream()
                .map(field -> Map.of("fieldCode", field.field().fieldCode, "header", field.header()))
                .toList());
        return result;
    }

    @Transactional
    public void createTemplate(String tableCode, String type, String templateCode,
                               String templateName, String sourceTemplateCode) {
        SysDataTable table = tableService.requireTable(tableCode);
        validateType(type);
        validateCode(templateCode);
        if (DEFAULT_CODE.equals(templateCode)) {
            throw BizException.conflict("默认模板已存在");
        }
        if (find(table.id, type, templateCode) != null) {
            throw BizException.conflict("模板编码已存在: " + templateCode);
        }
        ensureDefault(table, type);
        SysImportExportTemplate source = resolveTemplate(table, type, sourceTemplateCode);
        String now = Ids.now();
        SysImportExportTemplate template = new SysImportExportTemplate();
        template.id = Ids.uuid();
        template.tableId = table.id;
        template.templateType = type;
        template.templateCode = templateCode;
        template.templateName = templateName == null || templateName.isBlank() ? templateCode : templateName.trim();
        template.isDefault = 0;
        template.config = JsonUtil.toJson(Map.of("fields", fieldsOfTemplate(table, source).stream()
                .map(field -> Map.of("fieldCode", field.field().fieldCode, "header", field.header()))
                .toList()));
        template.createTime = now;
        template.updateTime = now;
        mapper.insert(template);
        opLog.log("TEMPLATE_ALTER", "TABLE", tableCode, table.id,
                "新建" + typeName(type) + "模板 " + templateCode);
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public void saveTemplate(String tableCode, String type, String templateCode, Map<String, Object> payload) {
        SysDataTable table = tableService.requireTable(tableCode);
        validateType(type);
        validateCode(templateCode);
        ensureDefault(table, type);
        SysImportExportTemplate template = resolveTemplate(table, type, templateCode);
        String name = payload.get("templateName") instanceof String value ? value.trim() : "";
        if (name.isEmpty()) {
            throw BizException.badRequest("模板名称不能为空");
        }
        List<Map<String, Object>> rawFields = payload.get("fields") instanceof List<?> values
                ? (List<Map<String, Object>>) values : List.of();
        template.templateName = name;
        template.config = JsonUtil.toJson(Map.of("fields", validateFields(table, type, rawFields)));
        template.updateTime = Ids.now();
        mapper.updateById(template);
        opLog.log("TEMPLATE_ALTER", "TABLE", tableCode, table.id,
                "保存" + typeName(type) + "模板 " + templateCode);
    }

    @Transactional
    public void setDefault(String tableCode, String type, String templateCode) {
        SysDataTable table = tableService.requireTable(tableCode);
        validateType(type);
        ensureDefault(table, type);
        SysImportExportTemplate template = resolveTemplate(table, type, templateCode);
        mapper.update(null, new UpdateWrapper<SysImportExportTemplate>()
                .eq("table_id", table.id)
                .eq("template_type", type)
                .set("is_default", 0));
        template.isDefault = 1;
        template.updateTime = Ids.now();
        mapper.updateById(template);
        opLog.log("TEMPLATE_ALTER", "TABLE", tableCode, table.id,
                "设置默认" + typeName(type) + "模板 " + templateCode);
    }

    @Transactional
    public void deleteTemplate(String tableCode, String type, String templateCode) {
        SysDataTable table = tableService.requireTable(tableCode);
        validateType(type);
        validateCode(templateCode);
        if (DEFAULT_CODE.equals(templateCode)) {
            throw BizException.forbidden("系统默认模板不可删除");
        }
        SysImportExportTemplate template = find(table.id, type, templateCode);
        if (template == null) {
            throw BizException.notFound("模板不存在: " + templateCode);
        }
        if (Integer.valueOf(1).equals(template.isDefault)) {
            throw BizException.forbidden("默认模板不可删除，请先设置其他模板为默认");
        }
        if (buttonMapper.selectCount(new QueryWrapper<SysTableButton>()
                .eq("table_id", table.id).eq("template_code", templateCode).eq("action", type)) > 0) {
            throw BizException.conflict("模板已被自定义按钮引用，无法删除");
        }
        mapper.deleteById(template.id);
        opLog.log("TEMPLATE_ALTER", "TABLE", tableCode, table.id,
                "删除" + typeName(type) + "模板 " + templateCode);
    }

    @Transactional
    public List<ResolvedField> resolveFields(String tableCode, String type, String templateCode) {
        SysDataTable table = tableService.requireTable(tableCode);
        validateType(type);
        ensureDefault(table, type);
        return fieldsOfTemplate(table, resolveTemplate(table, type, templateCode));
    }

    private void ensureDefault(SysDataTable table, String type) {
        SysImportExportTemplate defaultTemplate = find(table.id, type, DEFAULT_CODE);
        Long defaultCount = mapper.selectCount(new QueryWrapper<SysImportExportTemplate>()
                .eq("table_id", table.id)
                .eq("template_type", type)
                .eq("is_default", 1));
        if (defaultTemplate == null) {
            String now = Ids.now();
            defaultTemplate = new SysImportExportTemplate();
            defaultTemplate.id = Ids.uuid();
            defaultTemplate.tableId = table.id;
            defaultTemplate.templateType = type;
            defaultTemplate.templateCode = DEFAULT_CODE;
            defaultTemplate.templateName = "默认" + typeName(type) + "模板";
            defaultTemplate.isDefault = defaultCount == 0 ? 1 : 0;
            defaultTemplate.config = JsonUtil.toJson(Map.of("fields", List.of()));
            defaultTemplate.createTime = now;
            defaultTemplate.updateTime = now;
            mapper.insert(defaultTemplate);
        } else if (defaultCount == 0) {
            defaultTemplate.isDefault = 1;
            defaultTemplate.updateTime = Ids.now();
            mapper.updateById(defaultTemplate);
        }
    }

    private SysImportExportTemplate resolveTemplate(SysDataTable table, String type, String templateCode) {
        if (templateCode != null && !templateCode.isBlank()) {
            SysImportExportTemplate template = find(table.id, type, templateCode);
            if (template == null) {
                throw BizException.notFound("模板不存在: " + templateCode);
            }
            return template;
        }
        SysImportExportTemplate template = mapper.selectOne(new QueryWrapper<SysImportExportTemplate>()
                .eq("table_id", table.id)
                .eq("template_type", type)
                .eq("is_default", 1)
                .last("LIMIT 1"));
        if (template == null) {
            template = find(table.id, type, DEFAULT_CODE);
        }
        if (template == null) {
            throw BizException.notFound("模板不存在");
        }
        return template;
    }

    private SysImportExportTemplate find(String tableId, String type, String templateCode) {
        return mapper.selectOne(new QueryWrapper<SysImportExportTemplate>()
                .eq("table_id", tableId)
                .eq("template_type", type)
                .eq("template_code", templateCode)
                .last("LIMIT 1"));
    }

    private List<ResolvedField> fieldsOfTemplate(SysDataTable table, SysImportExportTemplate template) {
        List<SysDataField> candidates = candidateFields(table, template.templateType);
        Map<String, SysDataField> fieldMap = new LinkedHashMap<>();
        candidates.forEach(field -> fieldMap.put(field.fieldCode, field));
        List<Map<String, Object>> saved = savedFields(template);
        if (saved.isEmpty()) {
            List<ResolvedField> result = new ArrayList<>();
            Set<String> usedHeaders = new HashSet<>();
            for (SysDataField field : candidates) {
                String header = field.fieldName;
                if (!usedHeaders.add(header)) {
                    header = field.fieldName + "（" + field.fieldCode + "）";
                    while (!usedHeaders.add(header)) {
                        header = header + "_";
                    }
                }
                result.add(new ResolvedField(field, header));
            }
            return result;
        }
        List<ResolvedField> result = new ArrayList<>();
        for (Map<String, Object> item : saved) {
            String fieldCode = item.get("fieldCode") instanceof String value ? value : "";
            SysDataField field = fieldMap.get(fieldCode);
            if (field == null) {
                continue;
            }
            String header = item.get("header") instanceof String value && !value.isBlank()
                    ? value.trim() : field.fieldName;
            result.add(new ResolvedField(field, header));
        }
        return result;
    }

    private List<Map<String, Object>> validateFields(SysDataTable table, String type,
                                                     List<Map<String, Object>> rawFields) {
        if (rawFields.isEmpty()) {
            throw BizException.badRequest("模板至少选择一个字段");
        }
        Map<String, SysDataField> fieldMap = new LinkedHashMap<>();
        candidateFields(table, type).forEach(field -> fieldMap.put(field.fieldCode, field));
        Set<String> fieldCodes = new HashSet<>();
        Set<String> headers = new HashSet<>();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> raw : rawFields) {
            String fieldCode = raw.get("fieldCode") instanceof String value ? value.trim() : "";
            SysDataField field = fieldMap.get(fieldCode);
            if (field == null) {
                throw BizException.badRequest("模板字段无效或不可用于" + typeName(type) + ": " + fieldCode);
            }
            String header = raw.get("header") instanceof String value ? value.trim() : "";
            if (header.isEmpty()) {
                header = field.fieldName;
            }
            if (!fieldCodes.add(fieldCode)) {
                throw BizException.badRequest("模板字段重复: " + field.fieldName);
            }
            if (!headers.add(header)) {
                throw BizException.badRequest("模板表头重复: " + header);
            }
            result.add(Map.of("fieldCode", fieldCode, "header", header));
        }
        return result;
    }

    private List<SysDataField> candidateFields(SysDataTable table, String type) {
        return tableService.fieldsOf(table.id).stream()
                .filter(field -> Integer.valueOf(0).equals(field.isSystem))
                .filter(field -> Integer.valueOf(1).equals(field.status))
                .filter(field -> !"IMPORT".equals(type) || FieldType.of(field.fieldType) != FieldType.SERIAL)
                .toList();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> savedFields(SysImportExportTemplate template) {
        Object value = JsonUtil.toMap(template.config).get("fields");
        return value instanceof List<?> items ? (List<Map<String, Object>>) items : List.of();
    }

    private Map<String, Object> metadata(SysImportExportTemplate template) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", template.id);
        result.put("templateCode", template.templateCode);
        result.put("templateName", template.templateName);
        result.put("templateType", template.templateType);
        result.put("isDefault", Integer.valueOf(1).equals(template.isDefault));
        return result;
    }

    private void validateType(String type) {
        if (!TYPES.contains(type)) {
            throw BizException.badRequest("模板类型必须为 IMPORT/EXPORT");
        }
    }

    private void validateCode(String templateCode) {
        if (!DEFAULT_CODE.equals(templateCode)
                && (templateCode == null || !templateCode.matches("^[a-z][a-z0-9_]{0,30}$"))) {
            throw BizException.badRequest("模板编码必须为小写字母开头，仅含小写字母/数字/下划线");
        }
    }

    private String typeName(String type) {
        return "IMPORT".equals(type) ? "导入" : "导出";
    }

    public record ResolvedField(SysDataField field, String header) {
    }
}
