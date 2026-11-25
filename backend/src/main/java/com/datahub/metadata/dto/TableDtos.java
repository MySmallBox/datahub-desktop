package com.datahub.metadata.dto;

import java.util.List;
import java.util.Map;

public class TableDtos {

    public static class CreateTableRequest {
        public String tableName;
        public String tableCode;
        public String description;
        public List<FieldRequest> fields;
    }

    public static class UpdateTableRequest {
        public String tableName;
        public String description;
        public Integer status;
    }

    public static class FieldRequest {
        public String fieldName;
        public String fieldCode;
        public String fieldType;
        public String description;
        public Boolean required;
        public Boolean unique;
        public String defaultValue;
        public Integer sortNo;
        public Integer status;
        public Map<String, Object> config;
        public RelationRequest relation;
        public SerialRequest serial;
    }

    public static class FieldUpdateRequest {
        public String fieldName;
        public String newFieldCode;
        public String fieldType;
        public String description;
        public Boolean required;
        public Boolean unique;
        public String defaultValue;
        public Integer sortNo;
        public Integer status;
        public Map<String, Object> config;
        public RelationRequest relation;
        public SerialRequest serial;
        public Boolean confirm;
    }

    public static class RelationRequest {
        public String targetTableCode;
        public String targetFieldCode;
        public List<String> displayFieldCodes;
        public List<String> listFieldCodes;
        public List<String> searchFieldCodes;
        public String onDelete;
    }

    public static class SerialRequest {
        public String prefix;
        public String dateFormat;
        public Integer seqDigits;
        public String resetRule;
        public Boolean allowManual;
    }

    public static class IndexRequest {
        public List<String> fieldCodes;
        public Boolean unique;
        public Boolean confirm;
    }
}