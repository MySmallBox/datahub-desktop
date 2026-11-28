package com.datahub.engine;

import com.datahub.common.BizException;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class SqlNames {

    public static final Set<String> RESERVED = Set.of(
            "ABORT", "ACTION", "ADD", "AFTER", "ALL", "ALTER", "ANALYZE", "AND", "AS", "ASC",
            "ATTACH", "AUTOINCREMENT", "BEFORE", "BEGIN", "BETWEEN", "BY", "CASCADE", "CASE", "CAST", "CHECK",
            "COLLATE", "COLUMN", "COMMIT", "CONFLICT", "CONSTRAINT", "CREATE", "CROSS", "CURRENT_DATE", "CURRENT_TIME", "CURRENT_TIMESTAMP",
            "DATABASE", "DEFAULT", "DEFERRABLE", "DEFERRED", "DELETE", "DESC", "DETACH", "DISTINCT", "DROP",
            "EACH", "ELSE", "END", "ESCAPE", "EXCEPT", "EXCLUSIVE", "EXISTS", "EXPLAIN", "FAIL", "FOR",
            "FOREIGN", "FROM", "FULL", "GLOB", "GROUP", "HAVING", "IF", "IGNORE", "IMMEDIATE", "IN",
            "INDEX", "INDEXED", "INITIALLY", "INNER", "INSERT", "INSTEAD", "INTERSECT", "INTO", "IS", "ISNULL",
            "JOIN", "KEY", "LEFT", "LIKE", "LIMIT", "MATCH", "NATURAL", "NOT", "NOTNULL", "NULL",
            "OF", "OFFSET", "ON", "OR", "ORDER", "OUTER", "PLAN", "PRAGMA", "PRIMARY", "QUERY",
            "RAISE", "RECURSIVE", "REFERENCES", "REGEXP", "REINDEX", "RELEASE", "RENAME", "REPLACE", "RESTRICT", "RIGHT",
            "ROLLBACK", "ROW", "SAVEPOINT", "SELECT", "SET", "TABLE", "TEMP", "TEMPORARY", "THEN", "TO",
            "TRANSACTION", "TRIGGER", "UNION", "UNIQUE", "UPDATE", "USING", "VACUUM", "VALUES", "VIEW", "VIRTUAL",
            "WHEN", "WHERE", "WITH", "WITHOUT");

    private static final Pattern TABLE_CODE = Pattern.compile("^[A-Z][A-Z0-9_]{1,30}$");
    private static final Pattern FIELD_CODE = Pattern.compile("^[a-z][a-z0-9_]{0,30}$");

    private SqlNames() {
    }

    public static void validateTableCode(String code) {
        if (code == null || !TABLE_CODE.matcher(code).matches()) {
            throw BizException.badRequest("表编码必须为大写字母开头，仅含大写字母/数字/下划线，长度 2-31");
        }
        if (RESERVED.contains(code)) {
            throw BizException.badRequest("表编码不能使用 SQL 关键字: " + code);
        }
    }

    public static String normalizeFieldCode(String code) {
        return code == null ? null : code.trim().toLowerCase();
    }

    public static void validateFieldCode(String code) {
        if (code == null || !FIELD_CODE.matcher(code).matches()) {
            throw BizException.badRequest("字段编码必须为小写字母开头，仅含小写字母/数字/下划线，长度 1-31");
        }
        if (RESERVED.contains(code.toUpperCase())) {
            throw BizException.badRequest("字段编码不能使用 SQL 关键字: " + code);
        }
    }

    public static String physicalTableName(String tableCode) {
        return "data_" + tableCode.toLowerCase();
    }

    public static String normalizeIdentifier(String identifier) {
        if (identifier == null) return null;
        String value = identifier.trim();
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if (first == '"' && last == '"') {
                value = value.substring(1, value.length() - 1).replace("\"\"", "\"");
            } else if (first == '`' && last == '`') {
                value = value.substring(1, value.length() - 1).replace("``", "`");
            } else if (first == '[' && last == ']') {
                value = value.substring(1, value.length() - 1);
            }
        }
        return value.toLowerCase(Locale.ROOT);
    }

    public static String quote(String identifier) {
        return "\"" + identifier + "\"";
    }
}