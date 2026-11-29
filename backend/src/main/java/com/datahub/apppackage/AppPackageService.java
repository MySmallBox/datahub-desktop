package com.datahub.apppackage;

import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.engine.FieldType;
import com.datahub.engine.SqlNames;
import com.datahub.metadata.DdlService;
import com.datahub.metadata.TableRelationService;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.system.OperationLogService;
import com.datahub.view.SqlSafetyValidator;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.LateralSubSelect;
import net.sf.jsqlparser.statement.select.ParenthesedSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SelectVisitor;
import net.sf.jsqlparser.statement.select.SetOperationList;
import net.sf.jsqlparser.statement.select.WithItem;
import net.sf.jsqlparser.util.TablesNamesFinder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class AppPackageService {

    private static final Set<String> SYSTEM_FIELDS = Set.of(
            "id", "create_time", "update_time", "create_by", "update_by", "is_deleted");
    private static final Pattern UPPER_CODE = Pattern.compile("^[A-Z][A-Z0-9_]{0,30}$");
    private static final Pattern LAYOUT_CODE = Pattern.compile("^[a-z][a-z0-9_]{0,30}$");

    private final JdbcTemplate jdbc;
    private final DdlService ddl;
    private final SqlSafetyValidator sqlSafety;
    private final OperationLogService opLog;

    public AppPackageService(JdbcTemplate jdbc, DdlService ddl, SqlSafetyValidator sqlSafety,
                             OperationLogService opLog) {
        this.jdbc = jdbc;
        this.ddl = ddl;
        this.sqlSafety = sqlSafety;
        this.opLog = opLog;
    }

    @Transactional(readOnly = true)
    public byte[] export() {
        Map<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
        for (String table : AppPackageCodec.TABLES) {
            tables.put(table, jdbc.queryForList("SELECT * FROM " + quote(table) + " ORDER BY rowid"));
        }
        String timestamp = Ids.now().replace("-", "").replace(":", "").replace(" ", "-");
        AppPackageCodec.PackageData data = new AppPackageCodec.PackageData(
                "DataHub 应用包 " + timestamp, "数据表、字段、关联、布局、按钮、字典、视图、报表、Excel 模板与菜单；不含业务数据和附件。",
                Ids.now(), tables);
        return AppPackageCodec.write(data);
    }

    public Map<String, Object> preview(MultipartFile file) {
        Plan plan = prepare(AppPackageCodec.read(file), "FAIL", true);
        List<Map<String, Object>> tableSummaries = new ArrayList<>();
        for (Map<String, Object> row : plan.tables().get("sys_data_table")) {
            tableSummaries.add(Map.of(
                    "tableName", row.get("table_name"),
                    "tableCode", row.get("table_code"),
                    "fieldCount", plan.tables().get("sys_data_field").stream()
                            .filter(field -> row.get("id").equals(field.get("table_id"))
                                    && Integer.valueOf(0).equals(number(field.get("is_system")))).count()));
        }
        Map<String, Object> counts = new LinkedHashMap<>();
        plan.tables().forEach((table, rows) -> {
            if (!rows.isEmpty()) counts.put(table, rows.size());
        });
        return Map.of(
                "name", plan.data().name(),
                "description", plan.data().description(),
                "exportedAt", plan.data().exportedAt(),
                "tables", tableSummaries,
                "counts", counts,
                "conflicts", plan.conflicts(),
                "totalRecords", counts.values().stream().mapToInt(value -> ((Number) value).intValue()).sum());
    }

    @Transactional
    public Map<String, Object> importPackage(MultipartFile file, String conflict) {
        return importData(AppPackageCodec.read(file), conflict);
    }

    @Transactional
    public Map<String, Object> importData(AppPackageCodec.PackageData data, String conflict) {
        String policy = normalizeConflict(conflict);
        Plan plan = prepare(data, policy, false);
        return apply(plan);
    }

    private Map<String, Object> apply(Plan plan) {
        String now = Ids.now();
        insertRows("sys_data_dictionary", plan.tables(), now);
        insertRows("sys_data_dictionary_item", plan.tables(), now);
        insertRows("sys_data_table", plan.tables(), now);
        insertRows("sys_data_field", plan.tables(), now);

        Map<String, List<SysDataField>> physicalFields = new HashMap<>();
        Map<String, String> tablePhysicalNames = new HashMap<>();
        for (Map<String, Object> table : plan.tables().get("sys_data_table")) {
            String tableId = string(table, "id");
            String physicalName = string(table, "physical_name");
            tablePhysicalNames.put(tableId, physicalName);
            List<SysDataField> fields = plan.tables().get("sys_data_field").stream()
                    .filter(field -> tableId.equals(field.get("table_id")))
                    .map(AppPackageService::toField).toList();
            physicalFields.put(tableId, fields);
            ddl.createPhysicalTable(physicalName, fields);
            for (SysDataField field : fields) {
                if (Integer.valueOf(1).equals(field.isUnique) && Integer.valueOf(0).equals(field.isSystem)) {
                    ddl.createIndex(physicalName, ddl.fieldIndexName(physicalName, field.fieldCode),
                            List.of(field.fieldCode), true);
                }
            }
        }

        insertRows("sys_data_relation", plan.tables(), now);
        insertRows("sys_serial_rule", plan.tables(), now);
        insertRows("sys_table_relation", plan.tables(), now);
        insertRows("sys_form_layout", plan.tables(), now);
        insertRows("sys_form_layout_item", plan.tables(), now);
        insertRows("sys_list_layout", plan.tables(), now);
        insertRows("sys_list_layout_item", plan.tables(), now);
        insertRows("sys_detail_layout", plan.tables(), now);
        insertRows("sys_table_button", plan.tables(), now);
        insertRows("sys_data_index", plan.tables(), now);
        for (Map<String, Object> index : plan.tables().get("sys_data_index")) {
            String tableId = string(index, "table_id");
            List<String> fields = JsonUtil.toStringList(string(index, "field_codes"));
            ddl.createIndex(tablePhysicalNames.get(tableId), string(index, "index_name"), fields,
                    Integer.valueOf(1).equals(number(index.get("is_unique"))));
        }
        insertRows("sys_view", plan.tables(), now);
        insertRows("sys_view_field", plan.tables(), now);
        insertRows("sys_view_write_mapping", plan.tables(), now);
        insertRows("sys_report", plan.tables(), now);
        insertRows("sys_import_export_template", plan.tables(), now);
        insertRows("sys_saved_filter", plan.tables(), now);
        insertMenus(plan.tables().get("sys_menu"), now);

        List<Map<String, Object>> violations = jdbc.queryForList("PRAGMA foreign_key_check");
        if (!violations.isEmpty()) {
            throw new IllegalStateException("应用包导入后外键校验失败");
        }
        for (String tableId : tablePhysicalNames.keySet()) {
            ddl.assertTableExists(tablePhysicalNames.get(tableId));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("imported", true);
        result.put("name", plan.data().name());
        result.put("tableCount", plan.tables().get("sys_data_table").size());
        result.put("renames", plan.renames());
        opLog.log("APP_IMPORT", "SYSTEM", "app-package", null,
                "导入应用包 " + plan.data().name() + "，数据表 " + result.get("tableCount") + " 张");
        return result;
    }

    private Plan prepare(AppPackageCodec.PackageData data, String conflict, boolean allowConflicts) {
        validateColumns(data);
        validatePackage(data);
        Map<String, Map<String, String>> ids = new LinkedHashMap<>();
        for (String table : AppPackageCodec.TABLES) {
            Map<String, String> map = new HashMap<>();
            for (Map<String, Object> row : data.tables().get(table)) {
                map.put(string(row, "id"), Ids.uuid());
            }
            ids.put(table, map);
        }
        List<Map<String, Object>> conflicts = new ArrayList<>();
        Map<String, String> renames = new LinkedHashMap<>();
        Map<String, String> tableCodes = resolveCodes(data, "sys_data_table", "table_code", "数据表", conflict,
                existingValues("sys_data_table", "table_code"), conflicts, renames, true);
        Map<String, String> dictionaryCodes = resolveCodes(data, "sys_data_dictionary", "dict_code", "字典", conflict,
                existingValues("sys_data_dictionary", "dict_code"), conflicts, renames, true);
        Map<String, String> viewCodes = resolveCodes(data, "sys_view", "view_code", "视图", conflict,
                existingValues("sys_view", "view_code"), conflicts, renames, true);
        Map<String, String> reportCodes = resolveCodes(data, "sys_report", "report_code", "报表", conflict,
                existingValues("sys_report", "report_code"), conflicts, renames, true);
        Map<String, String> menuCodes = resolveCodes(data, "sys_menu", "menu_code", "菜单", conflict,
                existingValues("sys_menu", "menu_code"), conflicts, renames, true);

        Set<String> physicalNames = new HashSet<>();
        jdbc.queryForList("SELECT name FROM sqlite_master WHERE type='table'", String.class)
                .forEach(name -> physicalNames.add(SqlNames.normalizeIdentifier(name)));
        Map<String, String> physicalTableCodes = new HashMap<>();
        jdbc.queryForList("SELECT table_code, physical_name FROM sys_data_table")
                .forEach(row -> physicalTableCodes.put(
                        SqlNames.normalizeIdentifier(string(row, "physical_name")), string(row, "table_code")));
        Set<String> packagePhysicalNames = new HashSet<>();
        for (Map<String, Object> table : data.tables().get("sys_data_table")) {
            String oldCode = string(table, "table_code");
            String newCode = tableCodes.get(oldCode);
            String physicalName = SqlNames.physicalTableName(newCode);
            String normalizedName = SqlNames.normalizeIdentifier(physicalName);
            if (!packagePhysicalNames.add(normalizedName)) {
                throw BizException.badRequest("物理表名冲突: " + physicalName);
            }
            if (physicalNames.contains(normalizedName)) {
                boolean previewingExistingTable = allowConflicts && oldCode.equals(newCode)
                        && oldCode.equals(physicalTableCodes.get(normalizedName));
                if (!previewingExistingTable) throw BizException.badRequest("物理表名冲突: " + physicalName);
            } else {
                physicalNames.add(normalizedName);
            }
        }

        Set<String> sqliteIndexNames = new HashSet<>();
        jdbc.queryForList("SELECT name FROM sqlite_master WHERE type='index' AND name IS NOT NULL", String.class)
                .forEach(name -> sqliteIndexNames.add(SqlNames.normalizeIdentifier(name)));
        Set<String> indexNames = new HashSet<>(sqliteIndexNames);
        existingValues("sys_data_index", "index_name")
                .forEach(name -> indexNames.add(SqlNames.normalizeIdentifier(name)));
        for (Map<String, Object> table : data.tables().get("sys_data_table")) {
            String tableId = string(table, "id");
            String oldCode = string(table, "table_code");
            String newCode = tableCodes.get(oldCode);
            String physicalName = SqlNames.physicalTableName(newCode);
            for (Map<String, Object> field : data.tables().get("sys_data_field")) {
                if (tableId.equals(field.get("table_id")) && Integer.valueOf(1).equals(number(field.get("is_unique")))
                        && Integer.valueOf(0).equals(number(field.get("is_system")))) {
                    String automaticName = ddl.fieldIndexName(physicalName, string(field, "field_code"));
                    String normalizedName = SqlNames.normalizeIdentifier(automaticName);
                    boolean previewingExistingIndex = allowConflicts && oldCode.equals(newCode)
                            && sqliteIndexNames.contains(normalizedName);
                    if (!previewingExistingIndex && !indexNames.add(normalizedName)) {
                        throw BizException.badRequest("自动唯一索引名冲突: " + automaticName);
                    }
                }
            }
        }
        Map<String, String> indexNameMap = resolveIndexNames(data, conflict, indexNames, conflicts, renames);

        if (!conflicts.isEmpty() && !allowConflicts && "FAIL".equals(conflict)) {
            throw BizException.conflict("应用包存在编码冲突，请选择自动重命名或先处理冲突");
        }
        Map<String, List<Map<String, Object>>> transformed = new LinkedHashMap<>();
        for (String table : AppPackageCodec.TABLES) {
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Map<String, Object> row : data.tables().get(table)) {
                rows.add(transform(table, row, ids, tableCodes, dictionaryCodes, viewCodes, reportCodes,
                        menuCodes, indexNameMap));
            }
            transformed.put(table, rows);
        }
        validateTransformed(transformed, ids);
        return new Plan(data, transformed, conflicts, renames);
    }

    private Map<String, String> resolveCodes(AppPackageCodec.PackageData data, String table, String column,
                                             String label, String conflict, Set<String> existing,
                                             List<Map<String, Object>> conflicts, Map<String, String> renames,
                                             boolean upper) {
        Map<String, String> result = new LinkedHashMap<>();
        Set<String> packageCodes = new HashSet<>();
        for (Map<String, Object> row : data.tables().get(table)) {
            String normalized = upper ? string(row, column).toUpperCase() : string(row, column);
            if (!packageCodes.add(normalized)) {
                throw BizException.badRequest("应用包包含重复" + label + "编码: " + normalized);
            }
        }
        Set<String> reserved = new HashSet<>(existing);
        reserved.addAll(packageCodes);
        for (Map<String, Object> row : data.tables().get(table)) {
            String original = string(row, column);
            String normalized = upper ? original.toUpperCase() : original;
            if (upper && !UPPER_CODE.matcher(normalized).matches()) {
                throw BizException.badRequest(label + "编码不合法: " + original);
            }
            if ("sys_data_table".equals(table)) SqlNames.validateTableCode(normalized);
            String target = normalized;
            if (existing.contains(target)) {
                addConflict(conflicts, label, original, conflict);
                if ("RENAME".equals(conflict)) {
                    target = allocate(normalized, reserved, 31, true);
                    renames.put(label + ":" + original, target);
                }
            }
            reserved.add(target);
            result.put(original, target);
        }
        return result;
    }

    private Map<String, String> resolveIndexNames(AppPackageCodec.PackageData data, String conflict,
                                                  Set<String> reserved, List<Map<String, Object>> conflicts,
                                                  Map<String, String> renames) {
        Map<String, String> result = new HashMap<>();
        Set<String> packageNames = new HashSet<>();
        for (Map<String, Object> row : data.tables().get("sys_data_index")) {
            String original = string(row, "index_name");
            String normalized = SqlNames.normalizeIdentifier(original);
            if (!packageNames.add(normalized)) {
                throw BizException.badRequest("应用包包含重复索引名: " + original);
            }
            String target = original;
            if (reserved.contains(normalized)) {
                addConflict(conflicts, "索引", original, conflict);
                if ("RENAME".equals(conflict)) {
                    target = allocate(original, reserved, 120, false);
                    renames.put("索引:" + original, target);
                }
            }
            reserved.add(SqlNames.normalizeIdentifier(target));
            result.put(original, target);
        }
        return result;
    }

    private Map<String, Object> transform(String table, Map<String, Object> source,
                                          Map<String, Map<String, String>> ids,
                                          Map<String, String> tableCodes, Map<String, String> dictionaryCodes,
                                          Map<String, String> viewCodes, Map<String, String> reportCodes,
                                          Map<String, String> menuCodes, Map<String, String> indexNames) {
        Map<String, Object> row = new LinkedHashMap<>(source);
        row.put("id", reference(ids, table, string(source, "id")));
        switch (table) {
            case "sys_data_dictionary_item" -> row.put("dictionary_id", reference(ids, "sys_data_dictionary", string(source, "dictionary_id")));
            case "sys_data_dictionary" -> row.put("dict_code", dictionaryCodes.get(string(source, "dict_code")));
            case "sys_data_table" -> {
                String code = tableCodes.get(string(source, "table_code"));
                row.put("table_code", code);
                row.put("physical_name", SqlNames.physicalTableName(code));
            }
            case "sys_data_field" -> {
                row.put("table_id", reference(ids, "sys_data_table", string(source, "table_id")));
                Object rawConfig = source.get("config");
                if (rawConfig != null) {
                    Map<String, Object> config = new LinkedHashMap<>(JsonUtil.toMap(rawConfig.toString()));
                    if (config.get("dictCode") instanceof String dictCode && dictionaryCodes.containsKey(dictCode)) {
                        config.put("dictCode", dictionaryCodes.get(dictCode));
                    }
                    row.put("config", JsonUtil.toJson(config));
                }
            }
            case "sys_data_relation" -> {
                row.put("field_id", reference(ids, "sys_data_field", string(source, "field_id")));
                row.put("target_table_id", reference(ids, "sys_data_table", string(source, "target_table_id")));
                row.put("target_field_id", reference(ids, "sys_data_field", string(source, "target_field_id")));
            }
            case "sys_data_index" -> {
                row.put("table_id", reference(ids, "sys_data_table", string(source, "table_id")));
                row.put("index_name", indexNames.get(string(source, "index_name")));
            }
            case "sys_table_relation" -> {
                row.put("source_table_id", reference(ids, "sys_data_table", string(source, "source_table_id")));
                row.put("target_table_id", reference(ids, "sys_data_table", string(source, "target_table_id")));
                row.put("owner_field_id", reference(ids, "sys_data_field", string(source, "owner_field_id")));
            }
            case "sys_serial_rule" -> row.put("field_id", reference(ids, "sys_data_field", string(source, "field_id")));
            case "sys_form_layout" -> row.put("table_id", reference(ids, "sys_data_table", string(source, "table_id")));
            case "sys_form_layout_item" -> {
                row.put("layout_id", reference(ids, "sys_form_layout", string(source, "layout_id")));
                row.put("field_id", reference(ids, "sys_data_field", string(source, "field_id")));
            }
            case "sys_list_layout" -> row.put("table_id", reference(ids, "sys_data_table", string(source, "table_id")));
            case "sys_list_layout_item" -> {
                row.put("layout_id", reference(ids, "sys_list_layout", string(source, "layout_id")));
                row.put("field_id", reference(ids, "sys_data_field", string(source, "field_id")));
                if (source.get("relation_id") != null) {
                    row.put("relation_id", reference(ids, "sys_table_relation", string(source, "relation_id")));
                }
            }
            case "sys_detail_layout" -> {
                row.put("table_id", reference(ids, "sys_data_table", string(source, "table_id")));
                row.put("config", JsonUtil.toJson(remapJson(JsonUtil.toMap(string(source, "config")), ids,
                        tableCodes, dictionaryCodes)));
            }
            case "sys_table_button" -> row.put("table_id", reference(ids, "sys_data_table", string(source, "table_id")));
            case "sys_view" -> {
                row.put("view_code", viewCodes.get(string(source, "view_code")));
                row.put("sql_text", remapSql(string(source, "sql_text"), tableCodes));
            }
            case "sys_view_field" -> row.put("view_id", reference(ids, "sys_view", string(source, "view_id")));
            case "sys_view_write_mapping" -> {
                row.put("view_id", reference(ids, "sys_view", string(source, "view_id")));
                row.put("target_table_id", reference(ids, "sys_data_table", string(source, "target_table_id")));
            }
            case "sys_report" -> {
                row.put("report_code", reportCodes.get(string(source, "report_code")));
                String type = string(source, "source_type");
                String sourceTable = "TABLE".equals(type) ? "sys_data_table" : "sys_view";
                row.put("source_id", reference(ids, sourceTable, string(source, "source_id")));
            }
            case "sys_import_export_template" -> row.put("table_id", reference(ids, "sys_data_table", string(source, "table_id")));
            case "sys_saved_filter" -> row.put("table_id", reference(ids, "sys_data_table", string(source, "table_id")));
            case "sys_menu" -> {
                row.put("menu_code", menuCodes.get(string(source, "menu_code")));
                if (source.get("parent_id") != null) {
                    row.put("parent_id", reference(ids, "sys_menu", string(source, "parent_id")));
                }
                String type = source.get("target_type") == null ? "" : string(source, "target_type");
                if (!type.isEmpty()) {
                    String targetTable = switch (type) {
                        case "TABLE" -> "sys_data_table";
                        case "VIEW" -> "sys_view";
                        case "REPORT" -> "sys_report";
                        default -> throw BizException.badRequest("菜单目标类型不合法: " + type);
                    };
                    row.put("target_id", reference(ids, targetTable, string(source, "target_id")));
                }
            }
            default -> {
            }
        }
        return row;
    }

    private Object remapJson(Object value, Map<String, Map<String, String>> ids,
                             Map<String, String> tableCodes, Map<String, String> dictionaryCodes) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, raw) -> {
                String name = String.valueOf(key);
                if ("relations".equals(name) && raw instanceof Map<?, ?> relationConfigs) {
                    Map<String, Object> mappedConfigs = new LinkedHashMap<>();
                    relationConfigs.forEach((relationKey, config) -> {
                        String relationId = String.valueOf(relationKey);
                        String mappedId = ids.get("sys_table_relation").containsKey(relationId)
                                ? reference(ids, "sys_table_relation", relationId) : relationId;
                        mappedConfigs.put(mappedId,
                                remapJson(config, ids, tableCodes, dictionaryCodes));
                    });
                    result.put(name, mappedConfigs);
                    return;
                }
                Object mapped;
                if ("relationId".equals(name) && raw instanceof String relationId) {
                    mapped = reference(ids, "sys_table_relation", relationId);
                } else if (Set.of("tableCode", "sourceTableCode", "targetTableCode", "ownerTableCode", "relatedTableCode").contains(name)
                        && raw instanceof String code) {
                    mapped = tableCodes.getOrDefault(code, code);
                } else if ("dictCode".equals(name) && raw instanceof String code) {
                    mapped = dictionaryCodes.getOrDefault(code, code);
                } else {
                    mapped = remapJson(raw, ids, tableCodes, dictionaryCodes);
                }
                result.put(name, mapped);
            });
            return result;
        }
        if (value instanceof List<?> list) {
            return list.stream().map(item -> remapJson(item, ids, tableCodes, dictionaryCodes)).toList();
        }
        return value;
    }

    private String remapSql(String sql, Map<String, String> tableCodes) {
        Map<String, String> physicalNames = new HashMap<>();
        tableCodes.forEach((oldCode, newCode) -> physicalNames.put(
                SqlNames.normalizeIdentifier(SqlNames.physicalTableName(oldCode)),
                SqlNames.physicalTableName(newCode)));
        try {
            Statement statement = CCJSqlParserUtil.parseStatements(sql).get(0);
            if (!(statement instanceof Select select)) {
                throw new IllegalArgumentException("视图 SQL 必须是 SELECT");
            }
            new PhysicalTableRemapper(physicalNames).remap(select);
            return statement.toString();
        } catch (Exception e) {
            throw new IllegalStateException("应用包视图表名重映射失败", e);
        }
    }

    private static final class PhysicalTableRemapper extends TablesNamesFinder {
        private final Map<String, String> physicalNames;
        private final Deque<Set<String>> cteScopes = new ArrayDeque<>();

        private PhysicalTableRemapper(Map<String, String> physicalNames) {
            this.physicalNames = physicalNames;
            init(true);
        }

        private void remap(Select select) {
            visit(select);
        }

        @Override
        public void visit(Select select) {
            pushScope();
            try {
                select.accept((SelectVisitor) this);
            } finally {
                cteScopes.pop();
            }
        }

        @Override
        public void visit(WithItem item) {
            Set<String> outerScope = currentScope();
            String alias = SqlNames.normalizeIdentifier(item.getAlias().getName());
            pushScope();
            try {
                if (item.isRecursive()) currentScope().add(alias);
                item.getSelect().accept((SelectVisitor) this);
            } finally {
                cteScopes.pop();
            }
            outerScope.add(alias);
        }

        @Override
        public void visit(ParenthesedSelect select) {
            pushScope();
            try {
                super.visit(select);
            } finally {
                cteScopes.pop();
            }
        }

        @Override
        public void visit(SetOperationList select) {
            pushScope();
            try {
                if (select.getWithItemsList() != null) {
                    for (WithItem item : select.getWithItemsList()) item.accept((SelectVisitor) this);
                }
                for (Select branch : select.getSelects()) {
                    pushScope();
                    try {
                        branch.accept((SelectVisitor) this);
                    } finally {
                        cteScopes.pop();
                    }
                }
            } finally {
                cteScopes.pop();
            }
        }

        @Override
        public void visit(LateralSubSelect select) {
            pushScope();
            try {
                super.visit(select);
            } finally {
                cteScopes.pop();
            }
        }

        @Override
        public void visit(Table table) {
            String name = SqlNames.normalizeIdentifier(table.getName());
            String databaseName = table.getDatabase() == null ? null : table.getDatabase().getDatabaseName();
            boolean qualified = hasText(table.getSchemaName()) || hasText(databaseName);
            if (!qualified && isCte(name)) {
                super.visit(table);
                return;
            }
            String replacement = physicalNames.get(name);
            if (replacement != null) table.setName(replacement);
            super.visit(table);
        }

        private boolean isCte(String name) {
            for (Set<String> scope : cteScopes) {
                if (scope.contains(name)) return true;
            }
            return false;
        }

        private void pushScope() {
            Set<String> scope = cteScopes.isEmpty() ? new HashSet<>() : new HashSet<>(currentScope());
            cteScopes.push(scope);
        }

        private Set<String> currentScope() {
            return cteScopes.peek();
        }

        private static boolean hasText(String value) {
            return value != null && !value.isBlank();
        }
    }

    private void validateColumns(AppPackageCodec.PackageData data) {
        Map<String, Set<String>> columns = new HashMap<>();
        for (String table : AppPackageCodec.TABLES) {
            Set<String> names = new HashSet<>();
            for (Map<String, Object> info : jdbc.queryForList("PRAGMA table_info(" + quote(table) + ")")) {
                names.add(string(info, "name"));
            }
            if (names.isEmpty()) throw BizException.badRequest("系统元数据表不存在: " + table);
            columns.put(table, names);
        }
        for (Map.Entry<String, List<Map<String, Object>>> entry : data.tables().entrySet()) {
            for (Map<String, Object> row : entry.getValue()) {
                Set<String> unknown = new HashSet<>(row.keySet());
                unknown.removeAll(columns.get(entry.getKey()));
                if (!unknown.isEmpty()) {
                    throw BizException.badRequest("应用包包含未知字段: " + entry.getKey() + " " + unknown,
                            Map.of("table", entry.getKey(), "fields", unknown));
                }
            }
        }
    }

    private void validatePackage(AppPackageCodec.PackageData data) {
        if (data.tables().get("sys_data_table").isEmpty()) {
            throw BizException.badRequest("应用包不包含数据表");
        }
        for (String table : AppPackageCodec.TABLES) {
            Set<String> ids = new HashSet<>();
            for (Map<String, Object> row : data.tables().get(table)) {
                String id = string(row, "id");
                if (!ids.add(id)) throw BizException.badRequest("应用包记录 ID 重复: " + table);
            }
        }
        Map<String, Map<String, Object>> tables = new HashMap<>();
        Map<String, Map<String, Object>> fields = new HashMap<>();
        Map<String, Set<String>> tableFields = new HashMap<>();
        for (Map<String, Object> table : data.tables().get("sys_data_table")) {
            String id = string(table, "id");
            String name = string(table, "table_name");
            if (name.isBlank() || name.length() > 100) throw BizException.badRequest("数据表名称不合法");
            tables.put(id, table);
            tableFields.put(id, new HashSet<>());
        }
        for (Map<String, Object> field : data.tables().get("sys_data_field")) {
            String tableId = string(field, "table_id");
            if (!tables.containsKey(tableId)) throw BizException.badRequest("字段所属数据表不存在");
            String code = string(field, "field_code");
            SqlNames.validateFieldCode(code);
            FieldType.of(string(field, "field_type"));
            if (!tableFields.get(tableId).add(code)) throw BizException.badRequest("数据表字段编码重复: " + code);
            if (field.get("config") != null) JsonUtil.toMap(string(field, "config"));
            fields.put(string(field, "id"), field);
        }
        for (String tableId : tables.keySet()) {
            if (!tableFields.get(tableId).containsAll(SYSTEM_FIELDS)) {
                throw BizException.badRequest("数据表缺少系统字段: " + tables.get(tableId).get("table_code"));
            }
        }
        validateRelations(data, tables, fields, tableFields);
        validateLayouts(data, tables, fields, data.tables().get("sys_table_relation"));
        validateJsonAndTargets(data, tables);
        validateMenus(data);
    }

    private void validateRelations(AppPackageCodec.PackageData data, Map<String, Map<String, Object>> tables,
                                   Map<String, Map<String, Object>> fields, Map<String, Set<String>> tableFields) {
        Set<String> relationFields = new HashSet<>();
        for (Map<String, Object> relation : data.tables().get("sys_data_relation")) {
            String fieldId = string(relation, "field_id");
            Map<String, Object> field = fields.get(fieldId);
            if (field == null || !"RELATION".equals(field.get("field_type")) || !relationFields.add(fieldId)) {
                throw BizException.badRequest("字段关联配置不合法");
            }
            Map<String, Object> targetTable = tables.get(string(relation, "target_table_id"));
            Map<String, Object> targetField = fields.get(string(relation, "target_field_id"));
            if (targetTable == null || targetField == null
                    || !targetTable.get("id").equals(targetField.get("table_id"))
                    || !Integer.valueOf(1).equals(number(targetField.get("is_required")))
                    || !(Integer.valueOf(1).equals(number(targetField.get("is_unique"))) || "id".equals(targetField.get("field_code")))) {
                throw BizException.badRequest("关联目标字段必须为对方表的必填唯一字段");
            }
            if (!List.of("RESTRICT", "SET_NULL", "CASCADE").contains(string(relation, "on_delete"))) {
                throw BizException.badRequest("关联删除策略不合法");
            }
            Set<String> targetFields = tableFields.get(string(targetTable, "id"));
            for (String fieldCode : fieldCodes(relation.get("display_field_ids"), "关联展示字段")) {
                if (!targetFields.contains(fieldCode)) {
                    throw BizException.badRequest("关联展示字段不存在: " + fieldCode);
                }
            }
            for (String fieldCode : fieldCodes(relation.get("search_field_ids"), "关联搜索字段")) {
                if (!targetFields.contains(fieldCode)) {
                    throw BizException.badRequest("关联搜索字段不存在: " + fieldCode);
                }
            }
        }
        for (Map<String, Object> field : fields.values()) {
            if ("RELATION".equals(field.get("field_type")) && !relationFields.contains(string(field, "id"))) {
                throw BizException.badRequest("关联字段缺少目标配置: " + field.get("field_code"));
            }
        }
        for (Map<String, Object> relation : data.tables().get("sys_table_relation")) {
            Map<String, Object> source = tables.get(string(relation, "source_table_id"));
            Map<String, Object> target = tables.get(string(relation, "target_table_id"));
            Map<String, Object> owner = fields.get(string(relation, "owner_field_id"));
            String type = string(relation, "relation_type");
            if (source == null || target == null || source.get("id").equals(target.get("id"))
                    || !List.of("ONE_TO_ONE", "ONE_TO_MANY").contains(type) || owner == null) {
                throw BizException.badRequest("表关联配置不合法");
            }
            String ownerTableId = "ONE_TO_ONE".equals(type) ? string(source, "id") : string(target, "id");
            if (!ownerTableId.equals(owner.get("table_id")) || !relationFields.contains(string(owner, "id"))) {
                throw BizException.badRequest("表关联维护字段不合法");
            }
        }
    }

    private static List<String> fieldCodes(Object raw, String label) {
        if (raw == null) return List.of();
        if (!(raw instanceof String json)) throw BizException.badRequest(label + "必须是字段编码 JSON 数组");
        return JsonUtil.toStringList(json);
    }

    private void validateLayouts(AppPackageCodec.PackageData data, Map<String, Map<String, Object>> tables,
                                 Map<String, Map<String, Object>> fields,
                                 List<Map<String, Object>> tableRelations) {
        Set<String> formIds = new HashSet<>();
        Set<String> formCodes = new HashSet<>();
        Set<String> listIds = new HashSet<>();
        Map<String, Map<String, Object>> listLayouts = new HashMap<>();
        Map<String, Map<String, Object>> relationsById = new HashMap<>();
        tableRelations.forEach(relation -> relationsById.put(string(relation, "id"), relation));
        Set<String> detailCodes = new HashSet<>();
        Set<String> templateCodes = new HashSet<>();
        for (Map<String, Object> template : data.tables().get("sys_import_export_template")) {
            String tableId = string(template, "table_id");
            String type = string(template, "template_type");
            String code = string(template, "template_code");
            if (!tables.containsKey(tableId) || !"IMPORT".equals(type) && !"EXPORT".equals(type)
                    || !validLayoutCode(code, true) || !templateCodes.add(tableId + ":" + type + ":" + code)) {
                throw BizException.badRequest("Excel 模板配置不合法");
            }
        }
        for (Map<String, Object> layout : data.tables().get("sys_form_layout")) {
            String id = string(layout, "id");
            String code = string(layout, "form_code");
            if (!tables.containsKey(string(layout, "table_id")) || !formIds.add(id)
                    || !validLayoutCode(code, true)
                    || !formCodes.add(string(layout, "table_id") + ":" + code)) {
                throw BizException.badRequest("表单布局配置不合法");
            }
        }
        for (Map<String, Object> layout : data.tables().get("sys_list_layout")) {
            String id = string(layout, "id");
            if (!tables.containsKey(string(layout, "table_id")) || !listIds.add(id)
                    || !validLayoutCode(string(layout, "list_code"), true)) {
                throw BizException.badRequest("列表布局配置不合法");
            }
            listLayouts.put(id, layout);
        }
        for (Map<String, Object> layout : data.tables().get("sys_detail_layout")) {
            String id = string(layout, "id");
            String code = string(layout, "detail_code");
            if (!tables.containsKey(string(layout, "table_id")) || !validLayoutCode(code, true)
                    || !detailCodes.add(string(layout, "table_id") + ":" + code)) {
                throw BizException.badRequest("详情布局配置不合法");
            }
            validateDetailReferences(JsonUtil.toMap(string(layout, "config")), tableRelations);
        }
        for (Map<String, Object> item : data.tables().get("sys_form_layout_item")) {
            if (!formIds.contains(string(item, "layout_id")) || !fields.containsKey(string(item, "field_id"))) {
                throw BizException.badRequest("表单布局字段引用不合法");
            }
        }
        for (Map<String, Object> item : data.tables().get("sys_list_layout_item")) {
            Map<String, Object> layout = listLayouts.get(string(item, "layout_id"));
            Map<String, Object> field = fields.get(string(item, "field_id"));
            if (layout == null || field == null) {
                throw BizException.badRequest("列表布局字段引用不合法");
            }
            String tableId = string(layout, "table_id");
            String relationId = sourceString(item, "relation_id");
            if (relationId == null) {
                if (!tableId.equals(field.get("table_id"))) {
                    throw BizException.badRequest("列表字段必须属于当前数据表");
                }
                continue;
            }
            Map<String, Object> relation = relationsById.get(relationId);
            if (relation == null || !"ONE_TO_ONE".equals(relation.get("relation_type"))) {
                throw BizException.badRequest("列表关联列必须引用一对一表关联");
            }
            String sourceTableId = string(relation, "source_table_id");
            String targetTableId = string(relation, "target_table_id");
            if (!tableId.equals(sourceTableId) && !tableId.equals(targetTableId)) {
                throw BizException.badRequest("列表关联列与当前数据表不匹配");
            }
            String relatedTableId = tableId.equals(sourceTableId) ? targetTableId : sourceTableId;
            if (!relatedTableId.equals(field.get("table_id"))
                    || !Integer.valueOf(1).equals(number(field.get("status")))
                    || "is_deleted".equals(field.get("field_code"))
                    || TableRelationService.isManagedField(toField(field))) {
                throw BizException.badRequest("列表关联列字段不存在或不可用");
            }
            if (Integer.valueOf(1).equals(number(item.get("is_query")))
                    || Integer.valueOf(1).equals(number(item.get("sortable")))) {
                throw BizException.badRequest("列表关联列只能展示，不能配置搜索或排序");
            }
        }
        for (Map<String, Object> button : data.tables().get("sys_table_button")) {
            String tableId = string(button, "table_id");
            String zone = string(button, "zone");
            String key = sourceString(button, "button_key");
            String action = sourceString(button, "action");
            String detailCode = sourceString(button, "detail_code");
            String formCode = sourceString(button, "form_code");
            String templateCode = sourceString(button, "template_code");
            boolean invalidForm = ("CREATE".equals(action) || "EDIT".equals(action)) && (formCode == null
                    || !validLayoutCode(formCode, true)
                    || !formCodes.contains(tableId + ":" + formCode));
            boolean invalidDetail = "DETAIL".equals(action) && (detailCode == null
                    || !validLayoutCode(detailCode, true)
                    || !"DEFAULT".equals(detailCode) && !detailCodes.contains(tableId + ":" + detailCode));
            boolean templateAction = "IMPORT".equals(action) || "EXPORT".equals(action);
            boolean invalidTemplate = templateAction && (templateCode == null
                    || !validLayoutCode(templateCode, true)
                    || !templateCodes.contains(tableId + ":" + action + ":" + templateCode));
            boolean invalidAction = key != null && key.startsWith("c:")
                    && !("TOP".equals(zone) ? List.of("CREATE", "IMPORT", "EXPORT") : List.of("EDIT", "DETAIL")).contains(action);
            if (!tables.containsKey(tableId)
                    || !List.of("TOP", "ROW").contains(zone)
                    || !validLayoutCode(string(button, "list_code"), true)
                    || invalidForm || invalidDetail || invalidTemplate || invalidAction) {
                throw BizException.badRequest("按钮配置不合法");
            }
        }
        for (Map<String, Object> index : data.tables().get("sys_data_index")) {
            String tableId = string(index, "table_id");
            if (!tables.containsKey(tableId)) throw BizException.badRequest("索引所属数据表不存在");
            for (String code : JsonUtil.toStringList(string(index, "field_codes"))) {
                boolean exists = fields.values().stream().anyMatch(field -> tableId.equals(field.get("table_id"))
                        && code.equals(field.get("field_code")));
                if (!exists) throw BizException.badRequest("索引字段不存在: " + code);
            }
        }
    }

    private void validateDetailReferences(Object value, List<Map<String, Object>> tableRelations) {
        if (value instanceof Map<?, ?> map) {
            if (map.get("relationId") instanceof String relationId
                    && tableRelations.stream().noneMatch(relation -> relationId.equals(relation.get("id")))) {
                throw BizException.badRequest("详情组件引用的表关联不存在: " + relationId);
            }
            map.values().forEach(item -> validateDetailReferences(item, tableRelations));
        } else if (value instanceof List<?> list) {
            list.forEach(item -> validateDetailReferences(item, tableRelations));
        }
    }

    private void validateJsonAndTargets(AppPackageCodec.PackageData data, Map<String, Map<String, Object>> tables) {
        for (Map<String, Object> row : data.tables().get("sys_view")) {
            sqlSafety.validate(string(row, "sql_text"));
        }
        for (Map<String, Object> row : data.tables().get("sys_report")) {
            String type = string(row, "source_type");
            if (!List.of("TABLE", "VIEW").contains(type)) throw BizException.badRequest("报表来源类型不合法");
            validateJson(string(row, "metric_config"), "报表指标配置");
        }
        for (Map<String, Object> row : data.tables().get("sys_import_export_template")) {
            if (!tables.containsKey(string(row, "table_id")) || !List.of("IMPORT", "EXPORT").contains(string(row, "template_type"))) {
                throw BizException.badRequest("Excel 模板配置不合法");
            }
            JsonUtil.toMap(string(row, "config"));
        }
        for (Map<String, Object> row : data.tables().get("sys_saved_filter")) {
            if (!tables.containsKey(string(row, "table_id"))) throw BizException.badRequest("筛选方案所属数据表不存在");
            JsonUtil.toMap(string(row, "request_json"));
        }
    }

    private void validateJson(String raw, String label) {
        try {
            JsonUtil.mapper().readTree(raw);
        } catch (Exception e) {
            throw BizException.badRequest(label + "不是合法 JSON");
        }
    }

    private void validateMenus(AppPackageCodec.PackageData data) {
        Map<String, Map<String, Object>> menus = new HashMap<>();
        for (Map<String, Object> menu : data.tables().get("sys_menu")) {
            menus.put(string(menu, "id"), menu);
            if (!List.of("DIR", "DATA", "REPORT").contains(string(menu, "menu_type"))) {
                throw BizException.badRequest("菜单类型不合法");
            }
        }
        for (Map<String, Object> menu : menus.values()) {
            String parentId = sourceString(menu, "parent_id");
            int depth = 0;
            while (parentId != null) {
                if (++depth > menus.size()) throw BizException.badRequest("菜单层级存在循环");
                Map<String, Object> parent = menus.get(parentId);
                if (parent == null || !"DIR".equals(parent.get("menu_type"))) {
                    throw BizException.badRequest("菜单父级不合法");
                }
                parentId = sourceString(parent, "parent_id");
            }
        }
    }

    private void validateTransformed(Map<String, List<Map<String, Object>>> tables,
                                     Map<String, Map<String, String>> ids) {
        for (Map<String, Object> view : tables.get("sys_view")) {
            sqlSafety.validate(string(view, "sql_text"));
        }
        for (Map<String, Object> layout : tables.get("sys_detail_layout")) {
            Set<String> idsInPackage = new HashSet<>(ids.get("sys_table_relation").values());
            validateRemappedDetailReferences(JsonUtil.toMap(string(layout, "config")), idsInPackage);
        }
        for (Map<String, Object> menu : tables.get("sys_menu")) {
            String type = sourceString(menu, "target_type");
            String target = sourceString(menu, "target_id");
            if (!"DIR".equals(menu.get("menu_type"))) {
                String targetTable = switch (type) {
                    case "TABLE" -> "sys_data_table";
                    case "VIEW" -> "sys_view";
                    case "REPORT" -> "sys_report";
                    default -> throw BizException.badRequest("菜单目标类型不合法");
                };
                if (!ids.get(targetTable).containsValue(target)) throw BizException.badRequest("菜单目标不存在");
            }
        }
    }

    private void validateRemappedDetailReferences(Object value, Set<String> relationIds) {
        if (value instanceof Map<?, ?> map) {
            if (map.get("relationId") instanceof String id && !relationIds.contains(id)) {
                throw BizException.badRequest("详情关联 ID 重映射失败");
            }
            map.values().forEach(item -> validateRemappedDetailReferences(item, relationIds));
        } else if (value instanceof List<?> list) {
            list.forEach(item -> validateRemappedDetailReferences(item, relationIds));
        }
    }

    private void insertRows(String table, Map<String, List<Map<String, Object>>> tables, String now) {
        Set<String> tableColumns = jdbc.queryForList("PRAGMA table_info(" + quote(table) + ")").stream()
                .map(info -> String.valueOf(info.get("name"))).collect(java.util.stream.Collectors.toSet());
        for (Map<String, Object> row : tables.get(table)) {
            Map<String, Object> values = new LinkedHashMap<>(row);
            if (tableColumns.contains("create_time")) values.put("create_time", now);
            if (tableColumns.contains("update_time")) values.put("update_time", now);
            String columns = values.keySet().stream().map(AppPackageService::quote).reduce((a, b) -> a + "," + b).orElseThrow();
            String placeholders = values.keySet().stream().map(x -> "?").reduce((a, b) -> a + "," + b).orElseThrow();
            jdbc.update("INSERT INTO " + quote(table) + " (" + columns + ") VALUES (" + placeholders + ")",
                    values.values().toArray());
        }
    }

    private void insertMenus(List<Map<String, Object>> menus, String now) {
        Map<String, Integer> depths = new HashMap<>();
        for (Map<String, Object> menu : menus) depths.put(string(menu, "id"), menuDepth(menu, menus));
        menus.stream().sorted(Comparator.comparingInt(menu -> depths.get(string(menu, "id"))))
                .forEach(menu -> insertRows("sys_menu", Map.of("sys_menu", List.of(menu)), now));
    }

    private int menuDepth(Map<String, Object> menu, List<Map<String, Object>> menus) {
        int depth = 0;
        String parentId = sourceString(menu, "parent_id");
        while (parentId != null) {
            depth++;
            String current = parentId;
            parentId = menus.stream().filter(item -> string(item, "id").equals(current))
                    .map(item -> sourceString(item, "parent_id"))
                    .filter(java.util.Objects::nonNull).findFirst().orElse(null);
        }
        return depth;
    }

    private static SysDataField toField(Map<String, Object> row) {
        SysDataField field = new SysDataField();
        field.id = string(row, "id");
        field.tableId = string(row, "table_id");
        field.fieldName = string(row, "field_name");
        field.fieldCode = string(row, "field_code");
        field.description = sourceString(row, "description");
        field.fieldType = string(row, "field_type");
        field.isRequired = number(row.get("is_required"));
        field.isUnique = number(row.get("is_unique"));
        field.defaultValue = sourceString(row, "default_value");
        field.status = number(row.get("status"));
        field.sortNo = number(row.get("sort_no"));
        field.isSystem = number(row.get("is_system"));
        field.config = sourceString(row, "config");
        return field;
    }

    private static String reference(Map<String, Map<String, String>> ids, String table, String id) {
        String mapped = ids.get(table).get(id);
        if (mapped == null) throw BizException.badRequest("应用包引用不存在: " + table + "/" + id);
        return mapped;
    }

    private Set<String> existingValues(String table, String column) {
        return new HashSet<>(jdbc.queryForList("SELECT " + quote(column) + " FROM " + quote(table)
                + " WHERE " + quote(column) + " IS NOT NULL", String.class));
    }

    private static void addConflict(List<Map<String, Object>> conflicts, String type, String code, String policy) {
        conflicts.add(Map.of("type", type, "code", code,
                "resolution", "RENAME".equals(policy) ? "RENAME" : "STOP"));
    }

    private static String allocate(String base, Set<String> reserved, int maxLength, boolean upper) {
        for (int i = 2; ; i++) {
            String suffix = "_" + i;
            String stem = base.substring(0, Math.min(base.length(), maxLength - suffix.length()));
            String candidate = stem + suffix;
            if (upper) candidate = candidate.toUpperCase(Locale.ROOT);
            String normalized = upper ? candidate : SqlNames.normalizeIdentifier(candidate);
            if (!reserved.contains(normalized)) return candidate;
        }
    }

    private static boolean validLayoutCode(String code, boolean allowDefault) {
        return (allowDefault && "DEFAULT".equals(code)) || LAYOUT_CODE.matcher(code).matches();
    }

    private static String normalizeConflict(String conflict) {
        String policy = conflict == null ? "FAIL" : conflict.trim().toUpperCase();
        if (!List.of("FAIL", "RENAME").contains(policy)) throw BizException.badRequest("冲突策略必须为 FAIL/RENAME");
        return policy;
    }

    private static String quote(String value) {
        return SqlNames.quote(value);
    }

    private static String string(Map<String, Object> row, String key) {
        Object value = row.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw BizException.badRequest("应用包字段不能为空: " + key);
        }
        return text;
    }

    private static String sourceString(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value == null ? null : value.toString();
    }

    private static Integer number(Object value) {
        if (value instanceof Number number) return number.intValue();
        if (value instanceof String text && text.matches("-?\\d+")) return Integer.parseInt(text);
        return null;
    }

    private record Plan(AppPackageCodec.PackageData data, Map<String, List<Map<String, Object>>> tables,
                        List<Map<String, Object>> conflicts, Map<String, String> renames) {
    }
}
