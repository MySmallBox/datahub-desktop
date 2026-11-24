package com.datahub.engine;

import com.datahub.common.BizException;

import java.util.Map;

public enum FieldType {
    TEXT, TEXTAREA, NUMBER, SERIAL, DATE, DATETIME, TIME, ENUM, RELATION, IMAGE, FILE;

    public static FieldType of(String code) {
        try {
            return FieldType.valueOf(code);
        } catch (Exception e) {
            throw BizException.badRequest("未知字段类型: " + code);
        }
    }

    public String sqliteType(Map<String, Object> config) {
        if (this == NUMBER) {
            Object scale = config == null ? null : config.get("scale");
            int s = scale instanceof Number n ? n.intValue() : 0;
            return s > 0 ? "REAL" : "INTEGER";
        }
        return "TEXT";
    }

    public boolean isTextLike() {
        return this == TEXT || this == TEXTAREA || this == SERIAL || this == ENUM || this == RELATION;
    }

    public boolean isDateLike() {
        return this == DATE || this == DATETIME || this == TIME;
    }

    public boolean isNumeric() {
        return this == NUMBER;
    }

    public boolean isFileLike() {
        return this == IMAGE || this == FILE;
    }
}