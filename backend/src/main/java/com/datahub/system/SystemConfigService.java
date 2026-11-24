package com.datahub.system;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.config.DataHubProperties;
import com.datahub.system.entity.SysOperationLog;
import com.datahub.system.mapper.OperationLogMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SystemConfigService {

    private final JdbcTemplate jdbc;
    private final DataHubProperties properties;
    private final OperationLogMapper logMapper;

    public SystemConfigService(JdbcTemplate jdbc, DataHubProperties properties, OperationLogMapper logMapper) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.logMapper = logMapper;
    }

    public Map<String, String> getAll() {
        Map<String, String> map = new LinkedHashMap<>();
        jdbc.queryForList("SELECT config_key, config_value FROM sys_system_config ORDER BY config_key")
                .forEach(row -> map.put((String) row.get("config_key"), (String) row.get("config_value")));
        map.put("dataDir", properties.getDataDir());
        return map;
    }

    public void set(String key, String value) {
        if (List.of("dataDir").contains(key)) {
            throw BizException.forbidden("数据目录迁移需专用流程，不能直接修改配置");
        }
        int updated = jdbc.update("UPDATE sys_system_config SET config_value=?, update_time=? WHERE config_key=?",
                value, Ids.now(), key);
        if (updated == 0) {
            jdbc.update("INSERT INTO sys_system_config (config_key, config_value, update_time) VALUES (?,?,?)",
                    key, value, Ids.now());
        }
    }

    public Map<String, Object> logs(String operType, String targetCode, long page, long size) {
        StringBuilder where = new StringBuilder("1=1");
        java.util.List<Object> params = new java.util.ArrayList<>();
        if (operType != null && !operType.isBlank()) {
            where.append(" AND oper_type = ?");
            params.add(operType);
        }
        if (targetCode != null && !targetCode.isBlank()) {
            where.append(" AND target_code = ?");
            params.add(targetCode);
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM sys_operation_log WHERE " + where, Long.class, params.toArray());
        params.add(size);
        params.add((page - 1) * size);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM sys_operation_log WHERE " + where + " ORDER BY oper_time DESC LIMIT ? OFFSET ?", params.toArray());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("records", rows);
        result.put("total", total == null ? 0 : total);
        result.put("page", page);
        result.put("size", size);
        return result;
    }
}