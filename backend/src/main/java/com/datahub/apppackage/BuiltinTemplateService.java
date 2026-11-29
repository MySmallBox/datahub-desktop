package com.datahub.apppackage;

import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class BuiltinTemplateService {

    private static final List<Map<String, Object>> CATALOG = List.of(
            Map.of("code", "CUSTOMER_CONTRACT", "name", "客户合同",
                    "description", "客户档案、合同明细、到期状态、关联子表与合同统计，适合销售和服务团队。",
                    "tableCodes", List.of("CUSTOMER", "CONTRACT"), "tableCount", 2),
            Map.of("code", "ASSET_LEDGER", "name", "资产台账",
                    "description", "资产档案、入库领用流转、资产状态和资产统计，适合行政和设备管理。",
                    "tableCodes", List.of("ASSET", "ASSET_FLOW"), "tableCount", 2),
            Map.of("code", "PROJECT_TASK", "name", "项目任务",
                    "description", "项目档案、任务分派、进度与优先级、项目关联任务，适合轻量项目协作。",
                    "tableCodes", List.of("PROJECT", "TASK"), "tableCount", 2));

    private final AppPackageService appPackages;
    private final JdbcTemplate jdbc;

    public BuiltinTemplateService(AppPackageService appPackages, JdbcTemplate jdbc) {
        this.appPackages = appPackages;
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> list() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> template : CATALOG) {
            Map<String, Object> item = new LinkedHashMap<>(template);
            @SuppressWarnings("unchecked")
            List<String> codes = (List<String>) template.get("tableCodes");
            boolean installed = codes.stream().allMatch(code -> {
                Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM sys_data_table WHERE table_code=?", Integer.class, code);
                return count != null && count > 0;
            });
            item.put("installed", installed);
            result.add(item);
        }
        return result;
    }

    public Map<String, Object> install(String code, String conflict) {
        Builder builder = switch (code) {
            case "CUSTOMER_CONTRACT" -> customerContract();
            case "ASSET_LEDGER" -> assetLedger();
            case "PROJECT_TASK" -> projectTask();
            default -> throw BizException.notFound("业务模板不存在: " + code);
        };
        AppPackageCodec.PackageData data = new AppPackageCodec.PackageData(
                builder.name, builder.description, Ids.now(), builder.tables);
        return appPackages.importData(data, conflict);
    }

    private Builder customerContract() {
        Builder b = new Builder("客户合同", "客户与合同协同管理模板");
        b.dictionary("CUSTOMER_LEVEL", "客户级别", Map.of("NORMAL", "普通客户", "IMPORTANT", "重要客户", "KEY", "重点客户"));
        b.dictionary("CONTRACT_STATUS", "合同状态", Map.of("DRAFT", "草拟", "ACTIVE", "履行中", "COMPLETED", "已完成", "EXPIRED", "已到期"));
        b.table("CUSTOMER", "客户", "客户基础档案", List.of(
                FieldSpec.text("customer_name", "客户名称", true, true),
                FieldSpec.enumField("level", "客户级别", "CUSTOMER_LEVEL"),
                FieldSpec.text("contact", "联系人"),
                FieldSpec.text("phone", "联系电话"),
                FieldSpec.text("email", "电子邮箱"),
                FieldSpec.textarea("address", "地址")));
        b.table("CONTRACT", "合同", "客户合同及回款概况", List.of(
                FieldSpec.serial("contract_no", "合同编号", "HT"),
                FieldSpec.relation("customer_id", "客户", "CUSTOMER", "id", List.of("customer_name", "phone")),
                FieldSpec.number("amount", "合同金额", true),
                FieldSpec.date("sign_date", "签订日期"),
                FieldSpec.date("start_date", "开始日期"),
                FieldSpec.date("end_date", "结束日期"),
                FieldSpec.enumField("status", "合同状态", "CONTRACT_STATUS"),
                FieldSpec.text("owner_name", "负责人"),
                FieldSpec.textarea("remark", "备注")));
        b.linkRelations();
        b.tableRelation("rel-customer-contracts", "CUSTOMER", "CONTRACT", "ONE_TO_MANY", "CONTRACT.customer_id");
        b.layout("CUSTOMER", List.of("customer_name", "phone", "level", "contact"));
        b.layout("CONTRACT", List.of("contract_no", "amount", "status", "end_date"));
        b.report("REPORT_CONTRACT", "合同统计", "CONTRACT", "status");
        b.menuGroup("TPL_CUSTOMER_CONTRACT", "客户合同", List.of("CUSTOMER", "CONTRACT"), "REPORT_CONTRACT");
        return b;
    }

    private Builder assetLedger() {
        Builder b = new Builder("资产台账", "资产档案与流转管理模板");
        b.dictionary("ASSET_STATUS", "资产状态", Map.of("IN_USE", "在用", "IDLE", "闲置", "REPAIR", "维修中", "SCRAP", "已报废"));
        b.dictionary("ASSET_CATEGORY", "资产类别", Map.of("EQUIPMENT", "设备", "FURNITURE", "家具", "IT", "IT 设备", "OTHER", "其他"));
        b.dictionary("ASSET_FLOW_TYPE", "流转类型", Map.of("IN", "入库", "OUT", "领用"), Map.of("TRANSFER", "转移"));
        b.table("ASSET", "资产", "资产基础档案", List.of(
                FieldSpec.serial("asset_no", "资产编号", "ZC"),
                FieldSpec.text("asset_name", "资产名称", true),
                FieldSpec.enumField("category", "资产类别", "ASSET_CATEGORY"),
                FieldSpec.number("price", "购置金额"),
                FieldSpec.date("purchase_date", "购置日期"),
                FieldSpec.enumField("status", "资产状态", "ASSET_STATUS"),
                FieldSpec.text("location", "存放地点"),
                FieldSpec.text("manager", "管理员"),
                FieldSpec.textarea("remark", "备注")));
        b.table("ASSET_FLOW", "资产流转", "资产入库、领用和转移记录", List.of(
                FieldSpec.relation("asset_id", "资产", "ASSET", "id", List.of("asset_no", "asset_name")),
                FieldSpec.enumField("flow_type", "流转类型", "ASSET_FLOW_TYPE"),
                FieldSpec.date("flow_date", "流转日期"),
                FieldSpec.number("quantity", "数量"),
                FieldSpec.text("operator", "经办人"),
                FieldSpec.textarea("remark", "备注")));
        b.linkRelations();
        b.tableRelation("rel-asset-flows", "ASSET", "ASSET_FLOW", "ONE_TO_MANY", "ASSET_FLOW.asset_id");
        b.layout("ASSET", List.of("asset_no", "asset_name", "status", "location"));
        b.layout("ASSET_FLOW", List.of("asset_id", "flow_type", "flow_date", "quantity"));
        b.report("REPORT_ASSET", "资产统计", "ASSET", "status");
        b.menuGroup("TPL_ASSET_LEDGER", "资产台账", List.of("ASSET", "ASSET_FLOW"), "REPORT_ASSET");
        return b;
    }

    private Builder projectTask() {
        Builder b = new Builder("项目任务", "轻量项目与任务协作模板");
        b.dictionary("PROJECT_STATUS", "项目状态", Map.of("PLANNING", "筹备中", "ACTIVE", "进行中", "COMPLETED", "已完成", "ON_HOLD", "已暂停"));
        b.dictionary("TASK_STATUS", "任务状态", Map.of("TODO", "待开始", "DOING", "进行中", "DONE", "已完成"));
        b.dictionary("TASK_PRIORITY", "任务优先级", Map.of("LOW", "低", "MEDIUM", "中", "HIGH", "高"));
        b.table("PROJECT", "项目", "项目计划与总体概况", List.of(
                FieldSpec.serial("project_no", "项目编号", "XM"),
                FieldSpec.text("project_name", "项目名称", true),
                FieldSpec.text("manager", "负责人"),
                FieldSpec.date("start_date", "开始日期"),
                FieldSpec.date("end_date", "计划结束日期"),
                FieldSpec.number("budget", "预算"),
                FieldSpec.enumField("status", "项目状态", "PROJECT_STATUS"),
                FieldSpec.textarea("description", "项目说明")));
        b.table("TASK", "任务", "项目任务分派与进度", List.of(
                FieldSpec.relation("project_id", "所属项目", "PROJECT", "id", List.of("project_no", "project_name")),
                FieldSpec.serial("task_no", "任务编号", "RW"),
                FieldSpec.text("title", "任务标题", true),
                FieldSpec.text("assignee", "执行人"),
                FieldSpec.enumField("priority", "优先级", "TASK_PRIORITY"),
                FieldSpec.enumField("status", "任务状态", "TASK_STATUS"),
                FieldSpec.date("due_date", "截止日期"),
                FieldSpec.number("progress", "进度百分比"),
                FieldSpec.textarea("description", "任务说明")));
        b.linkRelations();
        b.tableRelation("rel-project-tasks", "PROJECT", "TASK", "ONE_TO_MANY", "TASK.project_id");
        b.layout("PROJECT", List.of("project_no", "project_name", "manager", "status"));
        b.layout("TASK", List.of("task_no", "title", "assignee", "priority", "status"));
        b.report("REPORT_TASK", "任务统计", "TASK", "status");
        b.menuGroup("TPL_PROJECT_TASK", "项目任务", List.of("PROJECT", "TASK"), "REPORT_TASK");
        return b;
    }

    private record FieldSpec(String code, String name, String type, boolean required, boolean unique,
                             Map<String, Object> config, RelationSpec relation, SerialSpec serial,
                             String defaultValue) {
        static FieldSpec text(String code, String name) {
            return text(code, name, false, false);
        }

        static FieldSpec text(String code, String name, boolean required) {
            return text(code, name, required, false);
        }

        static FieldSpec text(String code, String name, boolean required, boolean unique) {
            return new FieldSpec(code, name, "TEXT", required, unique, Map.of("maxLength", 255), null, null, null);
        }

        static FieldSpec textarea(String code, String name) {
            return new FieldSpec(code, name, "TEXTAREA", false, false,
                    Map.of("maxLength", 2000, "allowLineBreak", true), null, null, null);
        }

        static FieldSpec number(String code, String name) {
            return number(code, name, false);
        }

        static FieldSpec number(String code, String name, boolean required) {
            return new FieldSpec(code, name, "NUMBER", required, false,
                    Map.of("decimal", false, "scale", 0, "allowNegative", true), null, null, null);
        }

        static FieldSpec date(String code, String name) {
            return new FieldSpec(code, name, "DATE", false, false, Map.of(), null, null, null);
        }

        static FieldSpec enumField(String code, String name, String dictCode) {
            return new FieldSpec(code, name, "ENUM", false, false,
                    Map.of("dictCode", dictCode, "allowClear", true), null, null, null);
        }

        static FieldSpec serial(String code, String name, String prefix) {
            return new FieldSpec(code, name, "SERIAL", true, true, Map.of(), null,
                    new SerialSpec(prefix, "yyyyMMdd", 4, "DAILY", false), null);
        }

        static FieldSpec relation(String code, String name, String targetTable, String targetField,
                                  List<String> displayFields) {
            return new FieldSpec(code, name, "RELATION", false, false,
                    Map.of("tableRelationManaged", true),
                    new RelationSpec(targetTable, targetField, displayFields, "RESTRICT"), null, null);
        }
    }

    private record RelationSpec(String targetTable, String targetField, List<String> displayFields, String onDelete) {
    }

    private record SerialSpec(String prefix, String dateFormat, int seqDigits, String resetRule, boolean allowManual) {
    }

    private static final class Builder {
        private final String name;
        private final String description;
        private final Map<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
        private final Map<String, String> tableIds = new LinkedHashMap<>();
        private final Map<String, String> fieldIds = new LinkedHashMap<>();
        private final Map<String, List<FieldSpec>> specsByTable = new LinkedHashMap<>();
        private final List<Map<String, Object>> relationRows = new ArrayList<>();
        private final List<Runnable> pendingRelations = new ArrayList<>();

        private Builder(String name, String description) {
            this.name = name;
            this.description = description;
            for (String table : AppPackageCodec.TABLES) tables.put(table, new ArrayList<>());
        }

        private void dictionary(String code, String name, Map<String, String> items) {
            dictionary(code, name, items, Map.of());
        }

        private void dictionary(String code, String name, Map<String, String> items, Map<String, String> extraItems) {
            String id = "dict-" + code.toLowerCase();
            rows("sys_data_dictionary").add(baseRow(id, Map.of(
                    "dict_name", name, "dict_code", code, "description", name, "status", 1)));
            Map<String, String> all = new LinkedHashMap<>(items);
            all.putAll(extraItems);
            int sort = 10;
            for (Map.Entry<String, String> item : all.entrySet()) {
                rows("sys_data_dictionary_item").add(baseRow("dict-item-" + code.toLowerCase() + "-" + item.getKey().toLowerCase(), Map.of(
                        "dictionary_id", id, "item_name", item.getValue(), "item_code", item.getKey(),
                        "sort_no", sort, "status", 1, "description", item.getValue())));
                sort += 10;
            }
        }

        private void table(String code, String name, String description, List<FieldSpec> specs) {
            String id = "table-" + code.toLowerCase();
            tableIds.put(code, id);
            specsByTable.put(code, specs);
            rows("sys_data_table").add(baseRow(id, Map.of(
                    "table_name", name, "table_code", code, "physical_name", "data_" + code.toLowerCase(),
                    "description", description, "status", 1)));
            systemField(id, "id", "主键", "TEXT", 1, 1, null);
            systemField(id, "create_time", "创建时间", "DATETIME", 1, 0, null);
            systemField(id, "update_time", "修改时间", "DATETIME", 1, 0, null);
            systemField(id, "create_by", "创建人", "TEXT", 0, 0, null);
            systemField(id, "update_by", "修改人", "TEXT", 0, 0, null);
            systemField(id, "is_deleted", "删除标记", "NUMBER", 1, 0, "0");
            fieldIds.put(code + ".id", "field-" + code.toLowerCase() + "-id");
            int sort = 10;
            for (FieldSpec spec : specs) {
                String fieldId = "field-" + code.toLowerCase() + "-" + spec.code();
                fieldIds.put(code + "." + spec.code(), fieldId);
                rows("sys_data_field").add(baseRow(fieldId, values(
                        "table_id", id, "field_name", spec.name(), "field_code", spec.code(),
                        "description", spec.name(), "field_type", spec.type(), "is_required", spec.required() ? 1 : 0,
                        "is_unique", spec.unique() || "SERIAL".equals(spec.type()) ? 1 : 0,
                        "default_value", spec.defaultValue(), "status", 1, "sort_no", sort,
                        "is_system", 0, "config", JsonUtil.toJson(spec.config()))));
                if (spec.serial() != null) {
                    SerialSpec serial = spec.serial();
                    rows("sys_serial_rule").add(baseRow("serial-" + code.toLowerCase() + "-" + spec.code(), Map.of(
                            "field_id", fieldId, "prefix", serial.prefix(), "date_format", serial.dateFormat(),
                            "seq_digits", serial.seqDigits(), "reset_rule", serial.resetRule(),
                            "allow_manual", serial.allowManual() ? 1 : 0)));
                }
                if (spec.relation() != null) {
                    RelationSpec relation = spec.relation();
                    pendingRelations.add(() -> rows("sys_data_relation").add(baseRow(
                            "relation-" + code.toLowerCase() + "-" + spec.code(), Map.of(
                                    "field_id", fieldId, "target_table_id", tableIds.get(relation.targetTable()),
                                    "target_field_id", fieldIds.get(relation.targetTable() + "." + relation.targetField()),
                                    "display_field_ids", JsonUtil.toJson(relation.displayFields()),
                                    "search_field_ids", "[]", "on_delete", relation.onDelete()))));
                }
                sort += 10;
            }
        }

        private void systemField(String tableId, String code, String name, String type, int required, int unique,
                                 String defaultValue) {
            rows("sys_data_field").add(baseRow("field-" + tableId.substring(6) + "-" + code, values(
                    "table_id", tableId, "field_name", name, "field_code", code, "description", name,
                    "field_type", type, "is_required", required, "is_unique", unique, "default_value", defaultValue,
                    "status", 1, "sort_no", 900 + rows("sys_data_field").size(), "is_system", 1,
                    "config", "is_deleted".equals(code) ? "{\"scale\":0}" : null)));
        }

        private void linkRelations() {
            pendingRelations.forEach(Runnable::run);
        }

        private void tableRelation(String id, String source, String target, String type, String owner) {
            rows("sys_table_relation").add(baseRow(id, Map.of(
                    "source_table_id", tableIds.get(source), "target_table_id", tableIds.get(target),
                    "relation_type", type, "owner_field_id", fieldIds.get(owner))));
        }

        private void layout(String tableCode, List<String> keywordFields) {
            String tableId = tableIds.get(tableCode);
            List<FieldSpec> specs = specsByTable.get(tableCode);
            String formId = "form-" + tableCode.toLowerCase();
            rows("sys_form_layout").add(baseRow(formId, Map.of(
                    "table_id", tableId, "form_code", "DEFAULT", "form_name", "默认表单",
                    "columns", 2, "create_mode", "SINGLE")));
            String listId = "list-" + tableCode.toLowerCase();
            rows("sys_list_layout").add(baseRow(listId, Map.of(
                    "table_id", tableId, "list_code", "DEFAULT", "list_name", "默认列表", "page_size", 10,
                    "default_sort", "[{\"fieldCode\":\"update_time\",\"dir\":\"DESC\"}]",
                    "keyword_fields", JsonUtil.toJson(keywordFields))));
            List<Map<String, Object>> basicItems = new ArrayList<>();
            int sort = 10;
            for (FieldSpec spec : specs) {
                String fieldId = fieldIds.get(tableCode + "." + spec.code());
                rows("sys_form_layout_item").add(baseRow("form-item-" + tableCode.toLowerCase() + "-" + spec.code(), values(
                        "layout_id", formId, "field_id", fieldId, "label", spec.name(), "span", 1,
                        "sort_no", sort, "visible", 1, "readonly", 0, "required", null,
                        "disabled", 0, "placeholder", null, "default_value", null,
                        "validation_message", null, "scene_config", null, "linkage_config", null)));
                boolean query = sort <= 40 && !"IMAGE".equals(spec.type()) && !"FILE".equals(spec.type());
                String relationFieldCode = spec.relation() == null ? null : spec.relation().displayFields().get(0);
                rows("sys_list_layout_item").add(baseRow("list-item-" + tableCode.toLowerCase() + "-" + spec.code(), values(
                        "layout_id", listId, "field_id", fieldId, "sort_no", sort, "width", null,
                        "align", "left", "fixed", null, "sortable", 1, "visible", 1, "is_query", query ? 1 : 0,
                        "query_operator", "RELATION".equals(spec.type()) ? "LIKE" : "ENUM".equals(spec.type()) ? "EQ"
                                : "TEXT".equals(spec.type()) || "TEXTAREA".equals(spec.type()) ? "LIKE" : "EQ",
                        "query_sort_no", sort, "query_width", null, "default_query_value", null,
                        "relation_field_code", relationFieldCode)));
                basicItems.add(Map.of("kind", "FIELD", "fieldCode", spec.code(), "span", 1));
                sort += 10;
            }
            addDetail(tableCode, basicItems);
            addButtons(tableCode);
            addExcelTemplates(tableCode, specs);
        }

        private void addDetail(String tableCode, List<Map<String, Object>> basicItems) {
            List<Map<String, Object>> children = new ArrayList<>();
            children.add(Map.of("id", "basic-" + tableCode.toLowerCase(), "type", "BASIC_DATA", "title", "基础数据",
                    "height", Map.of("mode", "AUTO"), "columns", 2, "items", basicItems));
            List<Map<String, Object>> relationLists = new ArrayList<>();
            Map<String, Object> relationConfigs = new LinkedHashMap<>();
            List<Map<String, Object>> tabs = new ArrayList<>();
            int index = 0;
            for (Map<String, Object> relation : rows("sys_table_relation")) {
                if (!tableIds.get(tableCode).equals(relation.get("source_table_id"))
                        && !tableIds.get(tableCode).equals(relation.get("target_table_id"))) continue;
                String relationId = string(relation, "id");
                String sourceCode = codeOfTable(string(relation, "source_table_id"));
                String targetCode = codeOfTable(string(relation, "target_table_id"));
                String relatedCode = tableCode.equals(sourceCode) ? targetCode : sourceCode;
                Map<String, Object> listNode = Map.of("relationId", relationId, "listCode", "DEFAULT", "visible", true);
                relationLists.add(listNode);
                tabs.add(Map.of("id", "tab-" + tableCode.toLowerCase() + "-" + index, "title", tableName(relatedCode),
                        "nodes", List.of(listNode)));
                relationConfigs.put(relationId, Map.of(
                        "displayItems", specsByTable.get(sourceCode).stream().limit(3)
                                .map(spec -> Map.of("tableCode", sourceCode, "fieldCode", spec.code())).toList(),
                        "childItems", "ONE_TO_MANY".equals(relation.get("relation_type"))
                                ? specsByTable.get(targetCode).stream().limit(4)
                                .map(spec -> Map.of("tableCode", targetCode, "fieldCode", spec.code())).toList()
                                : List.of()));
                index++;
            }
            if (!tabs.isEmpty()) {
                children.add(Map.of("id", "tabs-" + tableCode.toLowerCase(), "type", "TABS", "title", "关联数据",
                        "height", Map.of("mode", "AUTO"), "tabs", tabs));
            }
            Map<String, Object> config = Map.of("structure", List.of(Map.of(
                    "id", "container-" + tableCode.toLowerCase(), "type", "CONTAINER", "title", "数据详情",
                    "height", Map.of("mode", "AUTO"), "children", children)),
                    "relations", relationConfigs, "relationLists", relationLists);
            rows("sys_detail_layout").add(baseRow("detail-" + tableCode.toLowerCase(), Map.of(
                    "table_id", tableIds.get(tableCode), "detail_code", "DEFAULT", "detail_name", "默认详情",
                    "config", JsonUtil.toJson(config))));
        }

        private void addButtons(String tableCode) {
            String tableId = tableIds.get(tableCode);
            button(tableId, "create", "新增", "TOP", "solid", "primary", null, null, null, 10);
            button(tableId, "import", "导入", "TOP", "plain", "success", null, null, null, 20);
            button(tableId, "export", "导出", "TOP", "plain", "primary", null, null, null, 30);
            button(tableId, "edit", "编辑", "ROW", "link", "primary", "EDIT", "DEFAULT", null, 10);
            button(tableId, "detail", "详情", "ROW", "link", "info", "DETAIL", null, "DEFAULT", 20);
            button(tableId, "c:full_detail", "完整档案", "ROW", "link", "primary", "DETAIL", null, "DEFAULT", 30);
            button(tableId, "delete", "删除", "ROW", "link", "danger", null, null, null, 40);
        }

        private void button(String tableId, String key, String label, String zone, String style, String color,
                            String action, String formCode, String detailCode, int sort) {
            rows("sys_table_button").add(baseRow("button-" + tableId.substring(6) + "-" + key.replace(":", "-"), values(
                    "table_id", tableId, "list_code", "DEFAULT", "button_key", key, "label", label,
                    "zone", zone, "style", style, "color", color, "sort_no", sort, "enable_when", null,
                    "action", action, "form_code", formCode, "detail_code", detailCode)));
        }

        private void addExcelTemplates(String tableCode, List<FieldSpec> specs) {
            List<Map<String, Object>> fields = specs.stream().<Map<String, Object>>map(spec -> Map.of(
                    "fieldCode", spec.code(), "header", spec.name())).toList();
            for (String type : List.of("IMPORT", "EXPORT")) {
                rows("sys_import_export_template").add(baseRow("excel-" + tableCode.toLowerCase() + "-" + type.toLowerCase(), Map.of(
                        "table_id", tableIds.get(tableCode), "template_name", "默认" + ("IMPORT".equals(type) ? "导入" : "导出") + "模板",
                        "template_type", type, "template_code", "DEFAULT", "is_default", 1,
                        "config", JsonUtil.toJson(Map.of("fields", fields)))));
            }
        }

        private void report(String code, String name, String tableCode, String groupField) {
            rows("sys_report").add(baseRow("report-" + code.toLowerCase(), values(
                    "report_name", name, "report_code", code, "description", name + "模板",
                    "source_type", "TABLE", "source_id", tableIds.get(tableCode), "filter_config", null,
                    "group_config", JsonUtil.toJson(List.of(Map.of("fieldCode", groupField))),
                    "metric_config", "[{\"fieldCode\":\"id\",\"agg\":\"COUNT\",\"alias\":\"数量\"}]",
                    "sort_config", null, "chart_type", "TABLE", "chart_config", null, "status", 1)));
        }

        private void menuGroup(String code, String name, List<String> tableCodes, String reportCode) {
            String rootId = "menu-" + code.toLowerCase();
            rows("sys_menu").add(baseRow(rootId, values(
                    "menu_name", name, "menu_code", code, "icon", "Folder", "menu_type", "DIR",
                    "target_type", null, "target_id", null, "parent_id", null, "sort_no", 900, "status", 1)));
            int sort = 10;
            for (String tableCode : tableCodes) {
                rows("sys_menu").add(baseRow("menu-" + code.toLowerCase() + "-" + tableCode.toLowerCase(), Map.of(
                        "menu_name", tableName(tableCode), "menu_code", code + "_" + tableCode, "icon", "Document",
                        "menu_type", "DATA", "target_type", "TABLE", "target_id", tableIds.get(tableCode),
                        "parent_id", rootId, "sort_no", sort, "status", 1)));
                sort += 10;
            }
            Map<String, Object> report = rows("sys_report").stream().filter(row -> code.equals(row.get("report_code"))
                    || reportCode.equals(row.get("report_code"))).findFirst().orElseThrow();
            rows("sys_menu").add(baseRow("menu-" + code.toLowerCase() + "-report", Map.of(
                    "menu_name", string(report, "report_name"), "menu_code", code + "_REPORT", "icon", "PieChart",
                    "menu_type", "REPORT", "target_type", "REPORT", "target_id", report.get("id"),
                    "parent_id", rootId, "sort_no", sort, "status", 1)));
        }

        private String codeOfTable(String id) {
            return tableIds.entrySet().stream().filter(entry -> entry.getValue().equals(id))
                    .map(Map.Entry::getKey).findFirst().orElseThrow();
        }

        private String tableName(String code) {
            return string(rows("sys_data_table").stream().filter(row -> tableIds.get(code).equals(row.get("id")))
                    .findFirst().orElseThrow(), "table_name");
        }

        private List<Map<String, Object>> rows(String table) {
            return tables.get(table);
        }

        private static Map<String, Object> baseRow(String id, Map<String, Object> values) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", id);
            row.putAll(values);
            return row;
        }

        private static Map<String, Object> values(Object... entries) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (int i = 0; i < entries.length; i += 2) {
                result.put(String.valueOf(entries[i]), entries[i + 1]);
            }
            return result;
        }

        private static String string(Map<String, Object> row, String key) {
            return String.valueOf(row.get(key));
        }
    }
}
