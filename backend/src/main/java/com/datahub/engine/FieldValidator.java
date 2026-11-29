package com.datahub.engine;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.dictionary.DictionaryService;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.metadata.entity.SysDataRelation;
import com.datahub.metadata.entity.SysDataTable;
import com.datahub.metadata.mapper.DataRelationMapper;
import com.datahub.metadata.mapper.SerialRuleMapper;
import com.datahub.metadata.entity.SysSerialRule;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;

@Component
public class FieldValidator {

    private final DataTableService tableService;
    private final DictionaryService dictionaryService;
    private final SerialService serialService;
    private final DataRelationMapper relationMapper;
    private final SerialRuleMapper serialRuleMapper;
    private final JdbcTemplate jdbc;

    public FieldValidator(DataTableService tableService, DictionaryService dictionaryService,
                          SerialService serialService, DataRelationMapper relationMapper,
                          SerialRuleMapper serialRuleMapper, JdbcTemplate jdbc) {
        this.tableService = tableService;
        this.dictionaryService = dictionaryService;
        this.serialService = serialService;
        this.relationMapper = relationMapper;
        this.serialRuleMapper = serialRuleMapper;
        this.jdbc = jdbc;
    }

    public Map<String, Object> validateAndNormalize(SysDataTable table, List<SysDataField> fields,
                                                    Map<String, Object> input, String excludeId,
                                                    Map<String, Object> oldRecord, boolean isCreate) {
        List<Map<String, String>> errors = new ArrayList<>();
        Map<String, Object> result = new LinkedHashMap<>();
        for (SysDataField f : fields) {
            if (Integer.valueOf(1).equals(f.isSystem) || !Integer.valueOf(1).equals(f.status)) {
                continue;
            }
            FieldType type = FieldType.of(f.fieldType);
            Map<String, Object> config = JsonUtil.toMap(f.config);
            Object raw = input.get(f.fieldCode);
            String str = raw == null ? null : String.valueOf(raw).trim();
            if (str != null && str.isEmpty()) {
                str = null;
            }
            if (str == null && isCreate && f.defaultValue != null && !f.defaultValue.isBlank()
                    && type != FieldType.SERIAL && !type.isFileLike()) {
                str = f.defaultValue;
            }
            if (isCreate && type.isDateLike() && str != null) {
                if ("TODAY".equals(str)) {
                    str = LocalDate.now().format(Ids.DATE);
                } else if ("NOW".equals(str)) {
                    str = type == FieldType.TIME
                            ? LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
                            : LocalDateTime.now().format(Ids.DATETIME);
                }
            }
            if (type == FieldType.SERIAL) {
                str = handleSerial(f, str, oldRecord, isCreate, errors);
                if (str != null) {
                    try {
                        if (Integer.valueOf(1).equals(f.isUnique)) {
                            checkUnique(table, f, str, excludeId);
                        }
                    } catch (BizException e) {
                        errors.add(error(f.fieldCode, e.getMessage()));
                        continue;
                    }
                    result.put(f.fieldCode, str);
                }
                continue;
            }
            if (str == null) {
                if (Integer.valueOf(1).equals(f.isRequired)) {
                    errors.add(error(f.fieldCode, f.fieldName + " 不能为空"));
                } else {
                    result.put(f.fieldCode, null);
                }
                continue;
            }
            try {
                Object normalized = validateValue(table, f, type, config, str, oldRecord, isCreate);
                if (Integer.valueOf(1).equals(f.isUnique)) {
                    checkUnique(table, f, normalized, excludeId);
                }
                result.put(f.fieldCode, normalized);
            } catch (BizException e) {
                errors.add(error(f.fieldCode, e.getMessage()));
            }
        }
        if (!errors.isEmpty()) {
            throw BizException.badRequest("数据校验失败", errors);
        }
        return result;
    }

    private String handleSerial(SysDataField f, String provided, Map<String, Object> oldRecord,
                                boolean isCreate, List<Map<String, String>> errors) {
        SysSerialRule rule = serialRuleMapper.selectOne(new QueryWrapper<SysSerialRule>().eq("field_id", f.id));
        if (rule == null) {
            return provided;
        }
        if (!isCreate) {
            if (Integer.valueOf(1).equals(rule.allowManual) && provided != null) {
                return provided;
            }
            return oldRecord == null ? null : (String) oldRecord.get(f.fieldCode);
        }
        if (Integer.valueOf(1).equals(rule.allowManual) && provided != null) {
            return provided;
        }
        return serialService.generate(rule);
    }

    public void validateSearchDefault(SysDataField f, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        FieldType type = FieldType.of(f.fieldType);
        if (type == FieldType.SERIAL) {
            validateSerialSearchDefault(f, value.trim());
            return;
        }
        if (type == FieldType.TEXT || type == FieldType.TEXTAREA || type.isNumeric()
                || type.isDateLike() || type == FieldType.ENUM) {
            validateValue(null, f, type, JsonUtil.toMap(f.config), value.trim(), Map.of(), true);
        }
    }

    private void validateSerialSearchDefault(SysDataField f, String value) {
        SysSerialRule rule = serialRuleMapper.selectOne(new QueryWrapper<SysSerialRule>().eq("field_id", f.id));
        if (rule == null) {
            return;
        }
        String prefix = rule.prefix == null ? "" : rule.prefix;
        if (!value.startsWith(prefix)) {
            throw BizException.badRequest(f.fieldName + " 单号前缀必须为 " + (prefix.isEmpty() ? "空" : prefix));
        }
        String format = rule.dateFormat == null ? "yyyyMMdd" : rule.dateFormat;
        int dateLength = switch (format) {
            case "" -> 0;
            case "yyyy" -> 4;
            case "yyyyMM" -> 6;
            case "yyyyMMdd" -> 8;
            default -> throw BizException.badRequest(f.fieldName + " 单号日期格式无效: " + format);
        };
        int digits = rule.seqDigits == null ? 4 : rule.seqDigits;
        String rest = value.substring(prefix.length());
        if (rest.length() != dateLength + digits || !rest.matches("\\d{" + (dateLength + digits) + "}")) {
            throw BizException.badRequest(f.fieldName + " 单号流水号必须为 " + digits + " 位数字");
        }
        String datePart = rest.substring(0, dateLength);
        try {
            switch (format) {
                case "yyyy" -> Year.parse(datePart);
                case "yyyyMM" -> YearMonth.parse(datePart, DateTimeFormatter.ofPattern("yyyyMM"));
                case "yyyyMMdd" -> LocalDate.parse(datePart, DateTimeFormatter.BASIC_ISO_DATE);
                default -> { }
            }
        } catch (Exception e) {
            throw BizException.badRequest(f.fieldName + " 单号日期无效");
        }
    }

    private Object validateValue(SysDataTable table, SysDataField f, FieldType type, Map<String, Object> config,
                                 String str, Map<String, Object> oldRecord, boolean isCreate) {
        switch (type) {
            case TEXT, TEXTAREA -> {
                int maxLength = intConfig(config, "maxLength", type == FieldType.TEXT ? 255 : 2000);
                if (str.length() > maxLength) {
                    throw BizException.badRequest(f.fieldName + " 长度不能超过 " + maxLength + " 个字符");
                }
                String regex = strConfig(config, "regex");
                if (regex != null && !regex.isBlank() && !Pattern.matches(regex, str)) {
                    String msg = strConfig(config, "regexMessage");
                    throw BizException.badRequest(msg == null || msg.isBlank() ? f.fieldName + " 格式不正确" : msg);
                }
                return str;
            }
            case NUMBER -> {
                BigDecimal decimal;
                try {
                    decimal = new BigDecimal(str);
                } catch (NumberFormatException e) {
                    throw BizException.badRequest(f.fieldName + " 必须是数值");
                }
                int scale = intConfig(config, "scale", 0);
                if (scale == 0 && decimal.stripTrailingZeros().scale() > 0) {
                    throw BizException.badRequest(f.fieldName + " 必须是整数");
                }
                if (decimal.scale() > scale) {
                    throw BizException.badRequest(f.fieldName + " 小数位数不能超过 " + scale + " 位");
                }
                if (!boolConfig(config, "allowNegative", true) && decimal.signum() < 0) {
                    throw BizException.badRequest(f.fieldName + " 不允许负数");
                }
                BigDecimal min = decimalConfig(config, "min");
                BigDecimal max = decimalConfig(config, "max");
                if (min != null && decimal.compareTo(min) < 0) {
                    throw BizException.badRequest(f.fieldName + " 不能小于 " + min.toPlainString());
                }
                if (max != null && decimal.compareTo(max) > 0) {
                    throw BizException.badRequest(f.fieldName + " 不能大于 " + max.toPlainString());
                }
                return scale == 0 ? (Object) decimal.longValueExact() : (Object) decimal.doubleValue();
            }
            case DATE -> {
                parseDate(str, "yyyy-MM-dd", f.fieldName);
                return str;
            }
            case DATETIME -> {
                parseDate(str, "yyyy-MM-dd HH:mm:ss", f.fieldName);
                return str;
            }
            case TIME -> {
                parseDate(str, "HH:mm:ss", f.fieldName);
                return str;
            }
            case ENUM -> {
                String dictCode = strConfig(config, "dictCode");
                if (dictCode == null) {
                    throw BizException.badRequest(f.fieldName + " 未配置数据字典");
                }
                boolean valid = dictionaryService.isValidItem(dictCode, str, false);
                boolean enabled = dictionaryService.isValidItem(dictCode, str, true);
                if (!valid) {
                    throw BizException.badRequest(f.fieldName + " 的值不在字典中: " + str);
                }
                if (!enabled) {
                    String oldValue = oldRecord == null ? null : String.valueOf(oldRecord.get(f.fieldCode));
                    if (isCreate || !str.equals(oldValue)) {
                        throw BizException.badRequest(f.fieldName + " 的字典值已禁用，不能用于新数据");
                    }
                }
                return str;
            }
            case RELATION -> {
                SysDataRelation r = relationMapper.selectOne(new QueryWrapper<SysDataRelation>().eq("field_id", f.id));
                if (r == null) {
                    throw BizException.badRequest(f.fieldName + " 未配置关联关系");
                }
                Map<String, Object> target = jdbc.queryForMap(
                        "SELECT pt.physical_name, tf.field_code AS target_field_code FROM sys_data_relation r "
                                + "JOIN sys_data_table pt ON r.target_table_id=pt.id "
                                + "JOIN sys_data_field tf ON r.target_field_id=tf.id WHERE r.field_id=?", r.fieldId);
                Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote((String) target.get("physical_name"))
                        + " WHERE " + SqlNames.quote((String) target.get("target_field_code"))
                        + "=? AND is_deleted=0", Long.class, str);
                if (n == null || n == 0) {
                    throw BizException.badRequest(f.fieldName + " 关联的数据不存在或已删除");
                }
                return str;
            }
            case IMAGE, FILE -> {
                List<String> ids = parseFileIds(str);
                int maxCount = intConfig(config, "maxCount", 5);
                if (ids.size() > maxCount) {
                    throw BizException.badRequest(f.fieldName + " 文件数量不能超过 " + maxCount + " 个");
                }
                for (String fileId : ids) {
                    Long n = jdbc.queryForObject("SELECT COUNT(*) FROM sys_file WHERE id=?", Long.class, fileId);
                    if (n == null || n == 0) {
                        throw BizException.badRequest(f.fieldName + " 引用的文件不存在: " + fileId);
                    }
                }
                return JsonUtil.toJson(ids);
            }
            default -> {
                return str;
            }
        }
    }

    private List<String> parseFileIds(String str) {
        try {
            return JsonUtil.toStringList(str);
        } catch (IllegalStateException e) {
            throw BizException.badRequest("文件字段值必须是 JSON 数组");
        }
    }

    private void checkUnique(SysDataTable table, SysDataField f, Object value, String excludeId) {
        String sql = "SELECT COUNT(*) FROM " + SqlNames.quote(table.physicalName)
                + " WHERE is_deleted=0 AND " + SqlNames.quote(f.fieldCode) + " = ?";
        Long n;
        if (excludeId != null) {
            n = jdbc.queryForObject(sql + " AND id <> ?", Long.class, value, excludeId);
        } else {
            n = jdbc.queryForObject(sql, Long.class, value);
        }
        if (n != null && n > 0) {
            throw BizException.conflict(f.fieldName + " 的值已存在: " + value);
        }
    }

    private void parseDate(String str, String pattern, String fieldName) {
        try {
            if (pattern.equals("yyyy-MM-dd")) {
                LocalDate.parse(str, DateTimeFormatter.ISO_LOCAL_DATE);
            } else if (pattern.equals("HH:mm:ss")) {
                LocalTime.parse(str, DateTimeFormatter.ISO_LOCAL_TIME);
            } else {
                LocalDateTime.parse(str, DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
                        .withResolverStyle(java.time.format.ResolverStyle.STRICT));
            }
        } catch (Exception e) {
            throw BizException.badRequest(fieldName + " 格式必须为 " + pattern);
        }
    }

    private Map<String, String> error(String fieldCode, String message) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("fieldCode", fieldCode);
        m.put("message", message);
        return m;
    }

    private int intConfig(Map<String, Object> config, String key, int def) {
        Object v = config.get(key);
        return v instanceof Number n ? n.intValue() : def;
    }

    private boolean boolConfig(Map<String, Object> config, String key, boolean def) {
        Object v = config.get(key);
        return v instanceof Boolean b ? b : def;
    }

    private String strConfig(Map<String, Object> config, String key) {
        Object v = config.get(key);
        return v == null ? null : v.toString();
    }

    private BigDecimal decimalConfig(Map<String, Object> config, String key) {
        Object v = config.get(key);
        if (v == null || v.toString().isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(v.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}