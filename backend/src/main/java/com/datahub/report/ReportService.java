package com.datahub.report;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.config.DataHubProperties;
import com.datahub.engine.SqlNames;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.metadata.entity.SysDataTable;
import com.datahub.report.entity.SysReport;
import com.datahub.report.mapper.ReportMapper;
import com.datahub.system.OperationLogService;
import com.datahub.view.ViewService;
import com.datahub.view.entity.SysView;
import com.datahub.view.entity.SysViewField;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.*;
import java.util.*;

@Service
public class ReportService {

    private final ReportMapper mapper;
    private final DataTableService tableService;
    private final ViewService viewService;
    private final JdbcTemplate jdbc;
    private final OperationLogService opLog;

    public ReportService(ReportMapper mapper, DataTableService tableService, ViewService viewService,
                         JdbcTemplate jdbc, OperationLogService opLog) {
        this.mapper = mapper;
        this.tableService = tableService;
        this.viewService = viewService;
        this.jdbc = jdbc;
        this.opLog = opLog;
    }

    public List<SysReport> list() {
        return mapper.selectList(new QueryWrapper<SysReport>().orderByAsc("create_time"));
    }

    public SysReport require(String code) {
        SysReport r = mapper.selectOne(new QueryWrapper<SysReport>().eq("report_code", code));
        if (r == null) {
            throw BizException.notFound("报表不存在: " + code);
        }
        return r;
    }

    @Transactional
    public SysReport create(Map<String, Object> body) {
        String name = (String) body.get("reportName");
        String code = (String) body.get("reportCode");
        if (name == null || code == null) {
            throw BizException.badRequest("报表名称/编码不能为空");
        }
        if (mapper.selectCount(new QueryWrapper<SysReport>().eq("report_code", code)) > 0) {
            throw BizException.conflict("报表编码已存在: " + code);
        }
        String now = Ids.now();
        SysReport r = new SysReport();
        r.id = Ids.uuid();
        r.reportName = name;
        r.reportCode = code;
        r.description = (String) body.get("description");
        r.sourceType = (String) body.get("sourceType");
        r.sourceId = (String) body.get("sourceId");
        r.filterConfig = body.get("filterConfig") == null ? null : JsonUtil.toJson(body.get("filterConfig"));
        r.groupConfig = body.get("groupConfig") == null ? null : JsonUtil.toJson(body.get("groupConfig"));
        r.metricConfig = JsonUtil.toJson(body.getOrDefault("metricConfig", List.of(Map.of("agg", "COUNT"))));
        r.sortConfig = body.get("sortConfig") == null ? null : JsonUtil.toJson(body.get("sortConfig"));
        r.chartType = (String) body.getOrDefault("chartType", "TABLE");
        r.chartConfig = body.get("chartConfig") == null ? null : JsonUtil.toJson(body.get("chartConfig"));
        r.status = 1;
        r.createTime = now;
        r.updateTime = now;
        validateSource(r);
        mapper.insert(r);
        opLog.log("REPORT_ALTER", "REPORT", code, r.id, "新增报表 " + name);
        return r;
    }

    private void validateSource(SysReport r) {
        if ("TABLE".equals(r.sourceType)) {
            tableService.list().stream().filter(t -> t.id.equals(r.sourceId)).findFirst()
                    .orElseThrow(() -> BizException.badRequest("数据来源表不存在"));
        } else if ("VIEW".equals(r.sourceType)) {
            viewService.list().stream().filter(v -> v.id.equals(r.sourceId)).findFirst()
                    .orElseThrow(() -> BizException.badRequest("数据来源视图不存在"));
        } else {
            throw BizException.badRequest("数据来源类型必须为 TABLE/VIEW");
        }
    }

    @Transactional
    public void update(String code, Map<String, Object> body) {
        SysReport r = require(code);
        if (body.containsKey("reportName")) {
            r.reportName = (String) body.get("reportName");
        }
        if (body.containsKey("description")) {
            r.description = (String) body.get("description");
        }
        if (body.containsKey("sourceType")) {
            r.sourceType = (String) body.get("sourceType");
        }
        if (body.containsKey("sourceId")) {
            r.sourceId = (String) body.get("sourceId");
        }
        if (body.containsKey("filterConfig")) {
            r.filterConfig = body.get("filterConfig") == null ? null : JsonUtil.toJson(body.get("filterConfig"));
        }
        if (body.containsKey("groupConfig")) {
            r.groupConfig = body.get("groupConfig") == null ? null : JsonUtil.toJson(body.get("groupConfig"));
        }
        if (body.containsKey("metricConfig")) {
            r.metricConfig = JsonUtil.toJson(body.get("metricConfig"));
        }
        if (body.containsKey("sortConfig")) {
            r.sortConfig = body.get("sortConfig") == null ? null : JsonUtil.toJson(body.get("sortConfig"));
        }
        if (body.containsKey("chartType")) {
            r.chartType = (String) body.get("chartType");
        }
        if (body.containsKey("chartConfig")) {
            r.chartConfig = body.get("chartConfig") == null ? null : JsonUtil.toJson(body.get("chartConfig"));
        }
        if (body.get("status") instanceof Number n) {
            r.status = n.intValue();
        }
        validateSource(r);
        r.updateTime = Ids.now();
        mapper.updateById(r);
        opLog.log("REPORT_ALTER", "REPORT", code, r.id, "修改报表");
    }

    @Transactional
    public void delete(String code) {
        SysReport r = require(code);
        Integer menus = jdbc.queryForObject("SELECT COUNT(*) FROM sys_menu WHERE target_type='REPORT' AND target_id=?",
                Integer.class, r.id);
        if (menus != null && menus > 0) {
            throw BizException.conflict("报表被菜单引用，无法删除");
        }
        mapper.deleteById(r.id);
        opLog.log("REPORT_ALTER", "REPORT", code, r.id, "删除报表");
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> data(String code) {
        SysReport r = require(code);
        if (!Integer.valueOf(1).equals(r.status)) {
            throw BizException.forbidden("报表已禁用");
        }
        String from;
        Map<String, String> fieldNames = new HashMap<>();
        Map<String, String> fieldTypes = new HashMap<>();
        boolean isTable = "TABLE".equals(r.sourceType);
        String baseWhere = "1=1";
        if (isTable) {
            SysDataTable t = tableService.list().stream().filter(x -> x.id.equals(r.sourceId)).findFirst()
                    .orElseThrow(() -> BizException.notFound("来源表不存在"));
            from = SqlNames.quote(t.physicalName);
            baseWhere = "is_deleted = 0";
            for (SysDataField f : tableService.fieldsOf(t.id)) {
                fieldNames.put(f.fieldCode, f.fieldName);
                fieldTypes.put(f.fieldCode, f.fieldType);
            }
        } else {
            SysView v = viewService.list().stream().filter(x -> x.id.equals(r.sourceId)).findFirst()
                    .orElseThrow(() -> BizException.notFound("来源视图不存在"));
            from = "(" + v.sqlText + ")";
            for (SysViewField f : viewService.fields(v.id)) {
                fieldNames.put(f.fieldCode, f.fieldName);
                fieldTypes.put(f.fieldCode, f.fieldType);
            }
        }

        List<Map<String, Object>> groups = r.groupConfig == null ? List.of() : JsonUtil.fromJson(r.groupConfig, List.class);
        List<Map<String, Object>> metrics = JsonUtil.fromJson(r.metricConfig, List.class);
        if (metrics.isEmpty()) {
            throw BizException.badRequest("至少配置一个统计指标");
        }

        List<String> selectExprs = new ArrayList<>();
        List<String> groupExprs = new ArrayList<>();
        List<Map<String, Object>> columns = new ArrayList<>();
        Map<String, String> aliasByField = new HashMap<>();
        int gi = 0;
        for (Map<String, Object> g : groups) {
            String fc = (String) g.get("fieldCode");
            if (!fieldNames.containsKey(fc)) {
                throw BizException.badRequest("分组字段不存在: " + fc);
            }
            String granularity = (String) g.get("granularity");
            String expr = groupExpression(SqlNames.quote(fc), granularity);
            String alias = "g" + gi;
            selectExprs.add(expr + " AS " + alias);
            groupExprs.add(expr);
            String label = fieldNames.get(fc) + (granularity != null && !granularity.isEmpty() ? "(" + granularityLabel(granularity) + ")" : "");
            columns.add(Map.of("code", alias, "name", label, "kind", "group", "fieldCode", fc));
            aliasByField.put(fc, alias);
            gi++;
        }
        int mi = 0;
        for (Map<String, Object> m : metrics) {
            String agg = ((String) m.getOrDefault("agg", "COUNT")).toUpperCase();
            String fc = (String) m.get("fieldCode");
            String alias = "m" + mi;
            String expr = switch (agg) {
                case "COUNT" -> fc == null || fc.isBlank() ? "COUNT(*)" : "COUNT(" + SqlNames.quote(fc) + ")";
                case "SUM" -> "SUM(" + SqlNames.quote(fc) + ")";
                case "AVG" -> "AVG(" + SqlNames.quote(fc) + ")";
                case "MAX" -> "MAX(" + SqlNames.quote(fc) + ")";
                case "MIN" -> "MIN(" + SqlNames.quote(fc) + ")";
                case "DISTINCT_COUNT" -> "COUNT(DISTINCT " + SqlNames.quote(fc) + ")";
                default -> throw BizException.badRequest("非法统计指标: " + agg);
            };
            if (!List.of("COUNT", "DISTINCT_COUNT").contains(agg) && (fc == null || !fieldNames.containsKey(fc))) {
                throw BizException.badRequest("指标字段不存在: " + fc);
            }
            selectExprs.add(expr + " AS " + alias);
            String label = (String) m.getOrDefault("alias",
                    (fc == null || fc.isBlank() ? "记录数" : fieldNames.get(fc)) + "-" + agg);
            columns.add(Map.of("code", alias, "name", label, "kind", "metric"));
            aliasByField.put("metric:" + mi, alias);
            mi++;
        }

        StringBuilder where = new StringBuilder(baseWhere);
        List<Object> params = new ArrayList<>();
        if (r.filterConfig != null) {
            Map<String, Object> filter = JsonUtil.toMap(r.filterConfig);
            List<Map<String, Object>> conditions = (List<Map<String, Object>>) filter.get("conditions");
            if (conditions != null) {
                for (Map<String, Object> c : conditions) {
                    String fc = (String) c.get("fieldCode");
                    if (!fieldNames.containsKey(fc)) {
                        throw BizException.badRequest("筛选字段不存在: " + fc);
                    }
                    String op = ((String) c.getOrDefault("op", "EQ")).toUpperCase();
                    Object value = c.get("value");
                    String col = SqlNames.quote(fc);
                    switch (op) {
                        case "IS_NULL" -> where.append(" AND ").append(col).append(" IS NULL");
                        case "IS_NOT_NULL" -> where.append(" AND ").append(col).append(" IS NOT NULL");
                        case "LIKE" -> {
                            where.append(" AND ").append(col).append(" LIKE ?");
                            params.add("%" + value + "%");
                        }
                        case "BETWEEN" -> {
                            List<?> range = (List<?>) value;
                            where.append(" AND ").append(col).append(" BETWEEN ? AND ?");
                            params.add(range.get(0));
                            params.add(range.get(1));
                        }
                        default -> {
                            String sqlOp = switch (op) {
                                case "EQ" -> "=";
                                case "NE" -> "<>";
                                case "GT" -> ">";
                                case "GE" -> ">=";
                                case "LT" -> "<";
                                case "LE" -> "<=";
                                default -> throw BizException.badRequest("非法筛选操作符: " + op);
                            };
                            where.append(" AND ").append(col).append(' ').append(sqlOp).append(" ?");
                            params.add(value);
                        }
                    }
                }
            }
        }

        StringBuilder order = new StringBuilder();
        List<Map<String, Object>> sorts = r.sortConfig == null ? List.of() : JsonUtil.fromJson(r.sortConfig, List.class);
        for (Map<String, Object> s : sorts) {
            String fc = (String) s.get("fieldCode");
            String alias = aliasByField.get(fc);
            if (alias == null) {
                continue;
            }
            if (order.length() > 0) {
                order.append(", ");
            }
            order.append(alias).append("DESC".equalsIgnoreCase((String) s.get("dir")) ? " DESC" : " ASC");
        }
        if (order.length() == 0 && !groupExprs.isEmpty()) {
            order.append("g0 ASC");
        }

        String sql = "SELECT " + String.join(", ", selectExprs) + " FROM " + from + " WHERE " + where
                + (groupExprs.isEmpty() ? "" : " GROUP BY " + String.join(", ", groupExprs))
                + (order.length() > 0 ? " ORDER BY " + order : "") + " LIMIT 10000";

        List<Map<String, Object>> rows = jdbc.queryForList(sql, params.toArray());

        if (isTable) {
            resolveRelationGroups(groups, rows, columns);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("columns", columns);
        result.put("rows", rows);
        result.put("chartType", r.chartType);
        result.put("reportName", r.reportName);
        return result;
    }

    @SuppressWarnings("unchecked")
    private void resolveRelationGroups(List<Map<String, Object>> groups, List<Map<String, Object>> rows,
                                       List<Map<String, Object>> columns) {
        for (int i = 0; i < groups.size(); i++) {
            String fc = (String) groups.get(i).get("fieldCode");
            String type = null;
            Map<String, Object> relInfo = null;
            List<Map<String, Object>> refs = jdbc.queryForList(
                    "SELECT f.field_type, pt.physical_name, r.display_field_ids, tf.field_code AS target_field_code "
                            + "FROM sys_data_field f LEFT JOIN sys_data_relation r ON r.field_id = f.id "
                            + "LEFT JOIN sys_data_table pt ON r.target_table_id=pt.id "
                            + "LEFT JOIN sys_data_field tf ON r.target_field_id=tf.id WHERE f.field_code=? LIMIT 1", fc);
            if (refs.isEmpty()) {
                continue;
            }
            type = (String) refs.get(0).get("field_type");
            if (!"RELATION".equals(type) || refs.get(0).get("physical_name") == null) {
                continue;
            }
            String targetPhysical = (String) refs.get(0).get("physical_name");
            String targetFieldCode = (String) refs.get(0).get("target_field_code");
            List<String> displayCodes = JsonUtil.toStringList((String) refs.get(0).get("display_field_ids"));
            String displayCols = displayCodes.stream().map(SqlNames::quote).reduce((a, b) -> a + "," + b).orElseThrow();
            String alias = "g" + i;
            Set<String> ids = new LinkedHashSet<>();
            for (Map<String, Object> row : rows) {
                Object v = row.get(alias);
                if (v != null) {
                    ids.add(v.toString());
                }
            }
            if (ids.isEmpty()) {
                continue;
            }
            String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
            Map<String, String> displayMap = new HashMap<>();
            for (Map<String, Object> t : jdbc.queryForList("SELECT " + SqlNames.quote(targetFieldCode) + ", "
                    + displayCols + " FROM " + SqlNames.quote(targetPhysical) + " WHERE "
                    + SqlNames.quote(targetFieldCode) + " IN (" + placeholders + ")", ids.toArray())) {
                displayMap.put(String.valueOf(t.get(targetFieldCode)),
                        com.datahub.engine.RelationHandler.joinDisplay(t, displayCodes));
            }
            for (Map<String, Object> row : rows) {
                Object v = row.get(alias);
                if (v != null) {
                    row.put(alias, displayMap.getOrDefault(v.toString(), v.toString()));
                }
            }
        }
    }

    private String groupExpression(String col, String granularity) {
        if (granularity == null || granularity.isEmpty()) {
            return col;
        }
        return switch (granularity.toUpperCase()) {
            case "YEAR" -> "substr(" + col + ",1,4)";
            case "QUARTER" -> "CAST(((CAST(substr(" + col + ",6,2) AS INTEGER)-1)/3+1) AS TEXT)";
            case "MONTH" -> "substr(" + col + ",1,7)";
            case "DAY" -> "substr(" + col + ",1,10)";
            default -> col;
        };
    }

    private String granularityLabel(String g) {
        return switch (g.toUpperCase()) {
            case "YEAR" -> "年";
            case "QUARTER" -> "季度";
            case "MONTH" -> "月";
            case "DAY" -> "日";
            default -> g;
        };
    }
}