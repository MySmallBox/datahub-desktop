package com.datahub.metadata;

import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.engine.FieldType;
import com.datahub.engine.SqlNames;
import com.datahub.metadata.entity.SysDataField;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class DdlService {

    private final JdbcTemplate jdbc;

    public DdlService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String columnDef(SysDataField f, boolean forCreate) {
        FieldType type = FieldType.of(f.fieldType);
        Map<String, Object> config = com.datahub.common.JsonUtil.toMap(f.config);
        StringBuilder sb = new StringBuilder();
        sb.append(SqlNames.quote(f.fieldCode)).append(' ').append(type.sqliteType(config));
        if (forCreate && Integer.valueOf(1).equals(f.isRequired) && !"id".equals(f.fieldCode)) {
            sb.append(" NOT NULL");
        }
        if (f.defaultValue != null && !f.defaultValue.isBlank() && !type.isFileLike() && type != FieldType.RELATION) {
            if (type.isNumeric()) {
                sb.append(" DEFAULT ").append(new java.math.BigDecimal(f.defaultValue).toPlainString());
            } else {
                sb.append(" DEFAULT '").append(f.defaultValue.replace("'", "''")).append('\'');
            }
        }
        return sb.toString();
    }

    public void createPhysicalTable(String physicalName, List<SysDataField> fields) {
        List<String> defs = new ArrayList<>();
        for (SysDataField f : fields) {
            if ("id".equals(f.fieldCode)) {
                defs.add("\"id\" TEXT PRIMARY KEY");
            } else {
                defs.add(columnDef(f, true));
            }
        }
        String sql = "CREATE TABLE " + SqlNames.quote(physicalName) + " (\n  " + String.join(",\n  ", defs) + "\n)";
        jdbc.execute(sql);
    }

    public void addColumn(String physicalName, SysDataField f) {
        jdbc.execute("ALTER TABLE " + SqlNames.quote(physicalName) + " ADD COLUMN " + columnDef(f, false));
    }

    public void renameColumn(String physicalName, String oldCode, String newCode) {
        jdbc.execute("ALTER TABLE " + SqlNames.quote(physicalName) + " RENAME COLUMN "
                + SqlNames.quote(oldCode) + " TO " + SqlNames.quote(newCode));
    }

    public void dropPhysicalTable(String physicalName) {
        jdbc.execute("DROP TABLE IF EXISTS " + SqlNames.quote(physicalName));
    }

    /**
     * 重建表（改类型/删字段）。调用方需先删除旧索引，完成后重建索引。
     * columnSelects: 新表列 -> 从旧表取值的表达式（如 CAST(old AS INTEGER)）。
     */
    public void rebuildTable(String physicalName, List<SysDataField> newFields,
                             Map<String, String> columnSelects, boolean keepBackup) {
        String tmpName = physicalName + "__new";
        createPhysicalTable(tmpName, newFields);
        List<String> newCols = new ArrayList<>();
        List<String> selects = new ArrayList<>();
        for (SysDataField f : newFields) {
            newCols.add(SqlNames.quote(f.fieldCode));
            String expr = columnSelects.get(f.fieldCode);
            selects.add(expr != null ? expr : SqlNames.quote(f.fieldCode));
        }
        jdbc.execute("INSERT INTO " + SqlNames.quote(tmpName) + " (" + String.join(",", newCols) + ") SELECT "
                + String.join(",", selects) + " FROM " + SqlNames.quote(physicalName));
        if (keepBackup) {
            String bakName = physicalName + "__bak_" + System.currentTimeMillis();
            jdbc.execute("ALTER TABLE " + SqlNames.quote(physicalName) + " RENAME TO " + SqlNames.quote(bakName));
        } else {
            jdbc.execute("DROP TABLE " + SqlNames.quote(physicalName));
        }
        jdbc.execute("ALTER TABLE " + SqlNames.quote(tmpName) + " RENAME TO " + SqlNames.quote(physicalName));
    }

    public void createIndex(String physicalName, String indexName, List<String> fieldCodes, boolean unique) {
        String cols = fieldCodes.stream().map(SqlNames::quote).reduce((a, b) -> a + "," + b).orElseThrow();
        String sql = "CREATE " + (unique ? "UNIQUE " : "") + "INDEX " + SqlNames.quote(indexName)
                + " ON " + SqlNames.quote(physicalName) + " (" + cols + ")"
                + (unique ? " WHERE is_deleted = 0" : "");
        jdbc.execute(sql);
    }

    public void dropIndex(String indexName) {
        jdbc.execute("DROP INDEX IF EXISTS " + SqlNames.quote(indexName));
    }

    public String fieldIndexName(String physicalName, String fieldCode) {
        return "uk_" + physicalName + "_f_" + fieldCode;
    }

    public String nextIndexName(String physicalName, boolean unique, int seq) {
        return (unique ? "uk_" : "idx_") + physicalName + "_" + seq;
    }

    public long countRows(String physicalName) {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote(physicalName) + " WHERE is_deleted = 0", Long.class);
        return n == null ? 0 : n;
    }

    public void assertTableExists(String physicalName) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name=?",
                Integer.class, physicalName);
        if (n == null || n == 0) {
            throw BizException.notFound("物理表不存在: " + physicalName);
        }
    }

    public String now() {
        return Ids.now();
    }
}