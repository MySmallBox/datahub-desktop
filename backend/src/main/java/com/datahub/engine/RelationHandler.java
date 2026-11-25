package com.datahub.engine;

import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.dictionary.DictionaryService;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.metadata.entity.SysDataTable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class RelationHandler {

    private final JdbcTemplate jdbc;
    private final DictionaryService dictionaryService;

    public RelationHandler(JdbcTemplate jdbc, DictionaryService dictionaryService) {
        this.jdbc = jdbc;
        this.dictionaryService = dictionaryService;
    }

    /**
     * 删除目标记录前处理所有引用（RESTRICT/SET_NULL/CASCADE）。
     */
    public void handleDelete(SysDataTable targetTable, String targetId, Set<String> visited) {
        if (!visited.add(targetTable.id + ":" + targetId)) {
            return;
        }
        List<Map<String, Object>> refs = jdbc.queryForList(
                "SELECT r.on_delete, f.field_code, f.is_required, t.physical_name, t.table_code, t.id AS table_id " +
                        "FROM sys_data_relation r " +
                        "JOIN sys_data_field f ON r.field_id = f.id " +
                        "JOIN sys_data_table t ON f.table_id = t.id " +
                        "WHERE r.target_table_id = ?", targetTable.id);
        for (Map<String, Object> ref : refs) {
            String physical = (String) ref.get("physical_name");
            String fieldCode = (String) ref.get("field_code");
            String strategy = (String) ref.get("on_delete");
            String col = SqlNames.quote(fieldCode);
            Long count = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote(physical)
                    + " WHERE is_deleted=0 AND " + col + " = ?", Long.class, targetId);
            long n = count == null ? 0 : count;
            if (n == 0) {
                continue;
            }
            switch (strategy) {
                case "RESTRICT" -> throw BizException.conflict("数据被 " + ref.get("table_code") + " 的 "
                        + fieldCode + " 字段引用（" + n + " 条），禁止删除");
                case "SET_NULL" -> {
                    if (Integer.valueOf(1).equals(ref.get("is_required"))) {
                        throw BizException.conflict("引用字段 " + fieldCode + " 为必填，无法置空，禁止删除");
                    }
                    jdbc.update("UPDATE " + SqlNames.quote(physical) + " SET " + col + " = NULL, update_time=? " +
                            "WHERE is_deleted=0 AND " + col + " = ?", Ids.now(), targetId);
                }
                case "CASCADE" -> {
                    List<String> ids = jdbc.queryForList("SELECT id FROM " + SqlNames.quote(physical)
                            + " WHERE is_deleted=0 AND " + col + " = ?", String.class, targetId);
                    jdbc.update("UPDATE " + SqlNames.quote(physical) + " SET is_deleted=1, update_time=? " +
                            "WHERE is_deleted=0 AND " + col + " = ?", Ids.now(), targetId);
                    SysDataTable srcTable = new SysDataTable();
                    srcTable.id = (String) ref.get("table_id");
                    srcTable.physicalName = physical;
                    srcTable.tableCode = (String) ref.get("table_code");
                    for (String id : ids) {
                        handleDelete(srcTable, id, visited);
                    }
                }
                default -> throw BizException.conflict("未知关联删除策略: " + strategy);
            }
        }
    }

    /**
     * 为记录批量回填关联/枚举显示值，写入每条记录的 _display 映射。
     */
    public void fillDisplays(List<SysDataField> fields, List<Map<String, Object>> records) {
        if (records.isEmpty()) {
            return;
        }
        for (SysDataField f : fields) {
            FieldType type = FieldType.of(f.fieldType);
            if (type == FieldType.RELATION) {
                fillRelationDisplay(f, records);
            } else if (type == FieldType.ENUM) {
                String dictCode = (String) com.datahub.common.JsonUtil.toMap(f.config).get("dictCode");
                if (dictCode == null) {
                    continue;
                }
                Map<String, String> dict = dictionaryService.itemDisplayMap(dictCode);
                for (Map<String, Object> record : records) {
                    Object v = record.get(f.fieldCode);
                    if (v != null) {
                        display(record).put(f.fieldCode, dict.getOrDefault(v.toString(), v.toString()));
                    }
                }
            }
        }
    }

    private void fillRelationDisplay(SysDataField f, List<Map<String, Object>> records) {
        Map<String, Object> rel = jdbc.queryForMap(
                "SELECT r.target_table_id, r.display_field_ids, r.list_field_ids FROM sys_data_relation r WHERE r.field_id=?",
                f.id);
        String targetTableId = (String) rel.get("target_table_id");
        List<String> displayCodes = com.datahub.common.JsonUtil.toStringList((String) rel.get("display_field_ids"));
        String targetPhysical = jdbc.queryForObject("SELECT physical_name FROM sys_data_table WHERE id=?",
                String.class, targetTableId);
        Set<String> ids = new LinkedHashSet<>();
        for (Map<String, Object> record : records) {
            Object v = record.get(f.fieldCode);
            if (v != null && !v.toString().isBlank()) {
                ids.add(v.toString());
            }
        }
        if (ids.isEmpty()) {
            return;
        }
        String cols = displayCodes.stream().map(SqlNames::quote).reduce((a, b) -> a + "," + b).orElseThrow();
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        List<Map<String, Object>> targets = jdbc.queryForList("SELECT id, " + cols
                + " FROM " + SqlNames.quote(targetPhysical)
                + " WHERE id IN (" + placeholders + ")", ids.toArray());
        Map<String, String> displayMap = new HashMap<>();
        for (Map<String, Object> t : targets) {
            displayMap.put((String) t.get("id"), joinDisplay(t, displayCodes));
        }
        for (Map<String, Object> record : records) {
            Object v = record.get(f.fieldCode);
            if (v != null) {
                display(record).put(f.fieldCode, displayMap.getOrDefault(v.toString(), ""));
            }
        }
    }

    public static String joinDisplay(Map<String, Object> row, List<String> codes) {
        List<String> parts = new ArrayList<>();
        for (String c : codes) {
            Object v = row.get(c);
            if (v != null && !v.toString().isBlank()) {
                parts.add(v.toString());
            }
        }
        return String.join(" / ", parts);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> display(Map<String, Object> record) {
        return (Map<String, Object>) record.computeIfAbsent("_display", k -> new LinkedHashMap<String, Object>());
    }
}