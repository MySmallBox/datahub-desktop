package com.datahub.view;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.common.PageResult;
import com.datahub.config.DataHubProperties;
import com.datahub.engine.DynamicDataService;
import com.datahub.engine.SqlNames;
import com.datahub.engine.dto.QueryRequest;
import com.datahub.metadata.DataTableService;
import com.datahub.metadata.entity.SysDataTable;
import com.datahub.system.OperationLogService;
import com.datahub.view.entity.SysView;
import com.datahub.view.entity.SysViewField;
import com.datahub.view.entity.SysViewWriteMapping;
import com.datahub.view.mapper.ViewFieldMapper;
import com.datahub.view.mapper.ViewMapper;
import com.datahub.view.mapper.ViewWriteMappingMapper;
import org.sqlite.SQLiteConfig;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.*;
import java.util.*;

@Service
public class ViewService {

    private final ViewMapper viewMapper;
    private final ViewFieldMapper fieldMapper;
    private final ViewWriteMappingMapper mappingMapper;
    private final SqlSafetyValidator safety;
    private final DataHubProperties properties;
    private final DataTableService tableService;
    private final DynamicDataService dataService;
    private final OperationLogService opLog;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public ViewService(ViewMapper viewMapper, ViewFieldMapper fieldMapper,
                       ViewWriteMappingMapper mappingMapper, SqlSafetyValidator safety,
                       DataHubProperties properties, DataTableService tableService,
                       DynamicDataService dataService, OperationLogService opLog,
                       org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.viewMapper = viewMapper;
        this.fieldMapper = fieldMapper;
        this.mappingMapper = mappingMapper;
        this.safety = safety;
        this.properties = properties;
        this.tableService = tableService;
        this.dataService = dataService;
        this.opLog = opLog;
        this.jdbc = jdbc;
    }

    public List<SysView> list() {
        return viewMapper.selectList(new QueryWrapper<SysView>().orderByAsc("create_time"));
    }

    public SysView require(String code) {
        SysView v = viewMapper.selectOne(new QueryWrapper<SysView>().eq("view_code", code));
        if (v == null) {
            throw BizException.notFound("视图不存在: " + code);
        }
        return v;
    }

    public List<SysViewField> fields(String viewId) {
        return fieldMapper.selectList(new QueryWrapper<SysViewField>().eq("view_id", viewId).orderByAsc("sort_no"));
    }

    @Transactional
    public SysView create(Map<String, Object> body) {
        String name = (String) body.get("viewName");
        String code = (String) body.get("viewCode");
        String sql = (String) body.get("sqlText");
        if (name == null || code == null || sql == null) {
            throw BizException.badRequest("视图名称/编码/SQL 不能为空");
        }
        code = code.trim().toUpperCase();
        if (!code.matches("^[A-Z][A-Z0-9_]{1,30}$")) {
            throw BizException.badRequest("视图编码必须为大写字母开头");
        }
        if (viewMapper.selectCount(new QueryWrapper<SysView>().eq("view_code", code)) > 0) {
            throw BizException.conflict("视图编码已存在: " + code);
        }
        safety.validate(sql);
        String now = Ids.now();
        SysView v = new SysView();
        v.id = Ids.uuid();
        v.viewName = name;
        v.viewCode = code;
        v.description = (String) body.get("description");
        v.sqlText = sql;
        v.status = 1;
        v.createTime = now;
        v.updateTime = now;
        viewMapper.insert(v);
        opLog.log("VIEW_ALTER", "VIEW", code, v.id, "新增视图 " + name);
        return v;
    }

    @Transactional
    public void update(String code, Map<String, Object> body) {
        SysView v = require(code);
        if (body.containsKey("viewName")) {
            v.viewName = (String) body.get("viewName");
        }
        if (body.containsKey("description")) {
            v.description = (String) body.get("description");
        }
        if (body.containsKey("sqlText")) {
            String sql = (String) body.get("sqlText");
            safety.validate(sql);
            v.sqlText = sql;
        }
        if (body.get("status") instanceof Number n) {
            v.status = n.intValue();
        }
        v.updateTime = Ids.now();
        viewMapper.updateById(v);
        opLog.log("VIEW_ALTER", "VIEW", code, v.id, "修改视图");
    }

    @Transactional
    public void delete(String code) {
        SysView v = require(code);
        Integer menus = countRefs("sys_menu", "VIEW", v.id);
        Integer reports = countRefs("sys_report", "VIEW", v.id);
        if (menus + reports > 0) {
            throw BizException.conflict("视图被菜单或报表引用，无法删除");
        }
        fieldMapper.delete(new QueryWrapper<SysViewField>().eq("view_id", v.id));
        mappingMapper.delete(new QueryWrapper<SysViewWriteMapping>().eq("view_id", v.id));
        viewMapper.deleteById(v.id);
        opLog.log("VIEW_ALTER", "VIEW", code, v.id, "删除视图");
    }

    private Integer countRefs(String table, String type, String id) {
        String col = table.equals("sys_menu") ? "target_type" : "source_type";
        String idCol = table.equals("sys_menu") ? "target_id" : "source_id";
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + col + "=? AND " + idCol + "=?",
                Integer.class, type, id);
        return n == null ? 0 : n;
    }

    private Connection readOnlyConnection() throws SQLException {
        SQLiteConfig config = new SQLiteConfig();
        config.setReadOnly(true);
        config.setBusyTimeout(5000);
        String url = "jdbc:sqlite:" + properties.getDataDir() + "/database/datahub.db";
        return DriverManager.getConnection(url, config.toProperties());
    }

    public Map<String, Object> execute(String sql, int limit) {
        safety.validate(sql);
        long start = System.currentTimeMillis();
        String wrapped = "SELECT * FROM (" + sql + ") LIMIT " + Math.min(limit <= 0 ? 1000 : limit, 1000);
        try (Connection conn = readOnlyConnection();
             java.sql.Statement stmt = conn.createStatement()) {
            stmt.setQueryTimeout(10);
            try (ResultSet rs = stmt.executeQuery(wrapped)) {
                ResultSetMetaData md = rs.getMetaData();
                int cols = md.getColumnCount();
                List<Map<String, Object>> columns = new ArrayList<>();
                for (int i = 1; i <= cols; i++) {
                    columns.add(Map.of(
                            "fieldCode", md.getColumnLabel(i),
                            "fieldName", md.getColumnLabel(i),
                            "fieldType", md.getColumnType(i) == Types.INTEGER || md.getColumnType(i) == Types.REAL
                                    || md.getColumnType(i) == Types.NUMERIC ? "NUMBER" : "TEXT"));
                }
                List<Map<String, Object>> rows = new ArrayList<>();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= cols; i++) {
                        row.put(md.getColumnLabel(i), rs.getObject(i));
                    }
                    rows.add(row);
                }
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("columns", columns);
                result.put("rows", rows);
                result.put("elapsedMs", System.currentTimeMillis() - start);
                return result;
            }
        } catch (SQLException e) {
            throw BizException.badRequest("SQL 执行失败: " + e.getMessage());
        }
    }

    @Transactional
    public List<SysViewField> detectFields(String code) {
        SysView v = require(code);
        Map<String, Object> preview = execute(v.sqlText, 1);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> columns = (List<Map<String, Object>>) preview.get("columns");
        Map<String, SysViewField> existing = new HashMap<>();
        for (SysViewField f : fields(v.id)) {
            existing.put(f.fieldCode, f);
        }
        List<SysViewField> result = new ArrayList<>();
        int sort = 10;
        for (Map<String, Object> col : columns) {
            String fc = (String) col.get("fieldCode");
            SysViewField f = existing.get(fc);
            if (f == null) {
                f = new SysViewField();
                f.id = Ids.uuid();
                f.viewId = v.id;
                f.fieldCode = fc;
                f.fieldName = fc;
                f.fieldType = (String) col.get("fieldType");
                f.visible = 1;
                f.filterable = 1;
                f.sortable = 1;
            }
            f.sortNo = sort;
            sort += 10;
            if (existing.containsKey(fc)) {
                fieldMapper.updateById(f);
            } else {
                fieldMapper.insert(f);
            }
            result.add(f);
        }
        opLog.log("VIEW_ALTER", "VIEW", code, v.id, "识别视图字段 " + result.size() + " 个");
        return result;
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public void saveFields(String code, List<Map<String, Object>> items) {
        SysView v = require(code);
        for (Map<String, Object> m : items) {
            String fieldCode = (String) m.get("fieldCode");
            SysViewField f = fieldMapper.selectOne(new QueryWrapper<SysViewField>()
                    .eq("view_id", v.id).eq("field_code", fieldCode));
            if (f == null) {
                continue;
            }
            if (m.get("fieldName") != null) {
                f.fieldName = (String) m.get("fieldName");
            }
            if (m.get("description") != null) {
                f.description = (String) m.get("description");
            }
            if (m.get("fieldType") != null) {
                f.fieldType = (String) m.get("fieldType");
            }
            if (m.get("visible") instanceof Number n) {
                f.visible = n.intValue();
            }
            if (m.get("filterable") instanceof Number n) {
                f.filterable = n.intValue();
            }
            if (m.get("sortable") instanceof Number n) {
                f.sortable = n.intValue();
            }
            if (m.get("sortNo") instanceof Number n) {
                f.sortNo = n.intValue();
            }
            fieldMapper.updateById(f);
        }
        opLog.log("VIEW_ALTER", "VIEW", code, v.id, "保存视图字段配置");
    }

    public PageResult<Map<String, Object>> queryData(String code, QueryRequest req) {
        SysView v = require(code);
        if (!Integer.valueOf(1).equals(v.status)) {
            throw BizException.forbidden("视图已禁用");
        }
        safety.validate(v.sqlText);
        List<SysViewField> vfs = fields(v.id);
        Map<String, SysViewField> fieldMap = new HashMap<>();
        vfs.forEach(f -> fieldMap.put(f.fieldCode, f));

        StringBuilder where = new StringBuilder("1=1");
        List<Object> params = new ArrayList<>();
        if (req.conditions != null) {
            for (QueryRequest.Condition c : req.conditions) {
                SysViewField f = fieldMap.get(c.fieldCode);
                if (f == null || !Integer.valueOf(1).equals(f.filterable)) {
                    throw BizException.badRequest("非法筛选字段: " + c.fieldCode);
                }
                appendCondition(where, params, f, c);
            }
        }
        long page = req.page == null || req.page < 1 ? 1 : req.page;
        long size = req.size == null || req.size < 1 ? 20 : Math.min(req.size, 1000);
        String base = "SELECT * FROM (" + v.sqlText + ") WHERE " + where;
        try (Connection conn = readOnlyConnection();
             java.sql.Statement stmt = conn.createStatement()) {
            stmt.setQueryTimeout(10);
            long total;
            try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM (" + v.sqlText + ") WHERE " + where)) {
                bind(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    total = rs.next() ? rs.getLong(1) : 0;
                }
            }
            StringBuilder order = new StringBuilder();
            if (req.sorts != null) {
                for (QueryRequest.Sort s : req.sorts) {
                    SysViewField f = fieldMap.get(s.fieldCode);
                    if (f == null || !Integer.valueOf(1).equals(f.sortable)) {
                        throw BizException.badRequest("非法排序字段: " + s.fieldCode);
                    }
                    if (order.length() > 0) {
                        order.append(", ");
                    }
                    order.append(SqlNames.quote(s.fieldCode)).append("DESC".equalsIgnoreCase(s.dir) ? " DESC" : " ASC");
                }
            }
            String sql = base + (order.length() > 0 ? " ORDER BY " + order : "") + " LIMIT ? OFFSET ?";
            List<Object> pageParams = new ArrayList<>(params);
            pageParams.add(size);
            pageParams.add((page - 1) * size);
            List<Map<String, Object>> records = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                bind(ps, pageParams);
                try (ResultSet rs = ps.executeQuery()) {
                    ResultSetMetaData md = rs.getMetaData();
                    while (rs.next()) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        for (int i = 1; i <= md.getColumnCount(); i++) {
                            row.put(md.getColumnLabel(i), rs.getObject(i));
                        }
                        records.add(row);
                    }
                }
            }
            return PageResult.of(records, total, page, size);
        } catch (SQLException e) {
            throw BizException.badRequest("视图查询失败: " + e.getMessage());
        }
    }

    private void appendCondition(StringBuilder where, List<Object> params, SysViewField f, QueryRequest.Condition c) {
        String op = c.op == null ? "EQ" : c.op.toUpperCase();
        String col = SqlNames.quote(f.fieldCode);
        boolean numeric = "NUMBER".equals(f.fieldType);
        switch (op) {
            case "IS_NULL" -> where.append(" AND ").append(col).append(" IS NULL");
            case "IS_NOT_NULL" -> where.append(" AND ").append(col).append(" IS NOT NULL");
            case "LIKE" -> {
                where.append(" AND ").append(col).append(" LIKE ?");
                params.add("%" + c.value + "%");
            }
            case "BETWEEN" -> {
                List<?> range = (List<?>) c.value;
                where.append(" AND ").append(col).append(" BETWEEN ? AND ?");
                params.add(range.get(0));
                params.add(range.get(1));
            }
            case "IN" -> {
                List<?> values = (List<?>) c.value;
                where.append(" AND ").append(col).append(" IN (")
                        .append(String.join(",", Collections.nCopies(values.size(), "?"))).append(")");
                params.addAll(values);
            }
            default -> {
                String sqlOp = switch (op) {
                    case "EQ" -> "=";
                    case "NE" -> "<>";
                    case "GT" -> ">";
                    case "GE" -> ">=";
                    case "LT" -> "<";
                    case "LE" -> "<=";
                    default -> throw BizException.badRequest("非法操作符: " + op);
                };
                if (!numeric && List.of("GT", "GE", "LT", "LE").contains(op)) {
                    throw BizException.badRequest("文本字段不支持比较操作符: " + op);
                }
                where.append(" AND ").append(col).append(' ').append(sqlOp).append(" ?");
                params.add(c.value);
            }
        }
    }

    private void bind(PreparedStatement ps, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            ps.setObject(i + 1, params.get(i));
        }
    }

    public SysViewWriteMapping getMapping(String code) {
        SysView v = require(code);
        return mappingMapper.selectOne(new QueryWrapper<SysViewWriteMapping>().eq("view_id", v.id));
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public void saveMapping(String code, Map<String, Object> body) {
        SysView v = require(code);
        String targetTableCode = (String) body.get("targetTableCode");
        SysDataTable target = tableService.requireTable(targetTableCode);
        String pkFieldCode = (String) body.get("pkFieldCode");
        List<Map<String, Object>> mapping = (List<Map<String, Object>>) body.get("fieldMapping");
        if (pkFieldCode == null || mapping == null) {
            throw BizException.badRequest("主键映射和字段映射不能为空");
        }
        for (Map<String, Object> m : mapping) {
            tableService.requireField(target.id, (String) m.get("targetFieldCode"));
        }
        String now = Ids.now();
        SysViewWriteMapping wm = getMapping(code);
        boolean isNew = wm == null;
        if (isNew) {
            wm = new SysViewWriteMapping();
            wm.id = Ids.uuid();
            wm.viewId = v.id;
            wm.createTime = now;
        }
        wm.targetTableId = target.id;
        wm.pkFieldCode = pkFieldCode;
        wm.fieldMapping = JsonUtil.toJson(mapping);
        wm.allowCreate = Boolean.TRUE.equals(body.get("allowCreate")) ? 1 : 0;
        wm.allowDelete = Boolean.TRUE.equals(body.get("allowDelete")) ? 1 : 0;
        wm.updateTime = now;
        if (isNew) {
            mappingMapper.insert(wm);
        } else {
            mappingMapper.updateById(wm);
        }
        opLog.log("VIEW_ALTER", "VIEW", code, v.id, "保存视图写入映射");
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public void writeUpdate(String code, String pkValue, Map<String, Object> values) {
        SysView v = require(code);
        SysViewWriteMapping wm = getMapping(code);
        if (wm == null) {
            throw BizException.forbidden("视图未配置写入映射，默认只读");
        }
        String targetCode = tableCodeOf(wm.targetTableId);
        Map<String, Object> mapped = mapValues(wm, values);
        dataService.update(targetCode, pkValue, mapped);
        opLog.log("DATA_UPDATE", "VIEW", code, pkValue, "通过视图修改数据");
    }

    @Transactional
    public void writeCreate(String code, Map<String, Object> values) {
        SysViewWriteMapping wm = getMapping(code);
        if (wm == null || !Integer.valueOf(1).equals(wm.allowCreate)) {
            throw BizException.forbidden("视图不允许新增");
        }
        String targetCode = tableCodeOf(wm.targetTableId);
        dataService.create(targetCode, mapValues(wm, values));
        opLog.log("DATA_CREATE", "VIEW", code, null, "通过视图新增数据");
    }

    @Transactional
    public void writeDelete(String code, String pkValue) {
        SysViewWriteMapping wm = getMapping(code);
        if (wm == null || !Integer.valueOf(1).equals(wm.allowDelete)) {
            throw BizException.forbidden("视图不允许删除");
        }
        String targetCode = tableCodeOf(wm.targetTableId);
        dataService.delete(targetCode, pkValue);
        opLog.log("DATA_DELETE", "VIEW", code, pkValue, "通过视图删除数据");
    }

    private String tableCodeOf(String tableId) {
        return tableService.list().stream().filter(t -> t.id.equals(tableId))
                .findFirst().map(t -> t.tableCode)
                .orElseThrow(() -> BizException.notFound("目标表不存在"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> mapValues(SysViewWriteMapping wm, Map<String, Object> values) {
        List<Map<String, Object>> mapping = JsonUtil.fromJson(wm.fieldMapping, List.class);
        Map<String, Object> mapped = new LinkedHashMap<>();
        for (Map<String, Object> m : mapping) {
            String viewFc = (String) m.get("viewFieldCode");
            String targetFc = (String) m.get("targetFieldCode");
            boolean writable = Boolean.TRUE.equals(m.get("writable")) || Integer.valueOf(1).equals(m.get("writable"));
            if (writable && values.containsKey(viewFc)) {
                mapped.put(targetFc, values.get(viewFc));
            }
        }
        return mapped;
    }
}