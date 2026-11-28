package com.datahub.view;

import com.datahub.common.BizException;
import com.datahub.engine.SqlNames;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.util.TablesNamesFinder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
public class SqlSafetyValidator {

    private static final Set<String> BLOCKED_TABLES = Set.of(
            "sqlite_master", "sqlite_sequence", "sqlite_stat1", "sqlite_stat4", "sqlite_temp_master");

    public void validate(String sql) {
        if (sql == null || sql.isBlank()) {
            throw BizException.badRequest("SQL 不能为空");
        }
        String lower = sql.toLowerCase(Locale.ROOT);
        if (lower.contains("load_extension") || lower.contains("attach ") || lower.contains("pragma")) {
            throw BizException.forbidden("SQL 包含禁止的函数或命令");
        }
        List<Statement> statements;
        try {
            statements = CCJSqlParserUtil.parseStatements(sql);
        } catch (Exception e) {
            throw BizException.badRequest("SQL 解析失败: " + e.getMessage());
        }
        if (statements.size() != 1) {
            throw BizException.forbidden("禁止多语句执行");
        }
        Statement stmt = statements.get(0);
        if (!(stmt instanceof Select)) {
            throw BizException.forbidden("仅允许 SELECT 查询");
        }
        new TablesNamesFinder() {
            @Override
            public void visit(Table table) {
                if (isBlocked(table.getName()) || isBlocked(table.getSchemaName())
                        || table.getDatabase() != null && isBlocked(table.getDatabase().getDatabaseName())) {
                    throw BizException.forbidden("禁止访问系统表: " + table);
                }
                super.visit(table);
            }

            private boolean isBlocked(String raw) {
                if (raw == null) return false;
                String name = SqlNames.normalizeIdentifier(raw);
                return BLOCKED_TABLES.contains(name) || name.startsWith("sqlite_") || name.startsWith("sys_");
            }
        }.getTableList(stmt);
        if (lower.contains(" into ")) {
            throw BizException.forbidden("禁止 SELECT INTO");
        }
    }
}