package com.datahub.engine.dto;

import java.util.List;

public class QueryRequest {
    public List<Condition> conditions;
    public String keyword;
    public List<String> keywordFields;
    public List<Sort> sorts;
    public Integer page = 1;
    public Integer size = 10;

    public static class Condition {
        public String fieldCode;
        public String op;
        public Object value;
        public String relationFieldCode;
    }

    public static class Sort {
        public String fieldCode;
        public String dir;
    }
}