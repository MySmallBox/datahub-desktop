package com.datahub.metadata;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.engine.SqlNames;
import com.datahub.metadata.dto.TableDtos.IndexRequest;
import com.datahub.metadata.entity.SysDataField;
import com.datahub.metadata.entity.SysDataIndex;
import com.datahub.metadata.entity.SysDataTable;
import com.datahub.metadata.mapper.DataIndexMapper;
import com.datahub.system.OperationLogService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class DataIndexService {

    private final DataTableService tableService;
    private final DataIndexMapper indexMapper;
    private final DdlService ddl;
    private final OperationLogService opLog;
    private final JdbcTemplate jdbc;

    public DataIndexService(DataTableService tableService, DataIndexMapper indexMapper,
                            DdlService ddl, OperationLogService opLog, JdbcTemplate jdbc) {
        this.tableService = tableService;
        this.indexMapper = indexMapper;
        this.ddl = ddl;
        this.opLog = opLog;
        this.jdbc = jdbc;
    }

    public List<SysDataIndex> list(String tableCode) {
        SysDataTable t = tableService.requireTable(tableCode);
        return indexMapper.selectList(new QueryWrapper<SysDataIndex>().eq("table_id", t.id));
    }

    @Transactional
    public Object create(String tableCode, IndexRequest req) {
        SysDataTable t = tableService.requireTable(tableCode);
        if (req.fieldCodes == null || req.fieldCodes.isEmpty()) {
            throw BizException.badRequest("索引字段不能为空");
        }
        for (String code : req.fieldCodes) {
            tableService.requireField(t.id, code);
        }
        boolean unique = Boolean.TRUE.equals(req.unique);
        if (unique) {
            String cols = req.fieldCodes.stream().map(SqlNames::quote).reduce((a, b) -> a + "," + b).orElseThrow();
            Long dups = jdbc.queryForObject("SELECT COUNT(*) FROM (SELECT " + cols + " FROM "
                    + SqlNames.quote(t.physicalName) + " WHERE is_deleted=0 GROUP BY " + cols
                    + " HAVING COUNT(*) > 1)", Long.class);
            if (dups != null && dups > 0) {
                throw BizException.conflict("存在 " + dups + " 组重复值，无法创建唯一索引");
            }
            if (!Boolean.TRUE.equals(req.confirm)) {
                Map<String, Object> report = new LinkedHashMap<>();
                report.put("needConfirm", true);
                report.put("risks", List.of("将创建唯一索引（仅对有效数据生效），重复数据将无法新增"));
                return report;
            }
        }
        int seq = indexMapper.selectCount(new QueryWrapper<SysDataIndex>().eq("table_id", t.id)).intValue() + 1;
        String indexName = ddl.nextIndexName(t.physicalName, unique, seq);
        while (indexExists(indexName)) {
            indexName = ddl.nextIndexName(t.physicalName, unique, ++seq);
        }
        String now = Ids.now();
        SysDataIndex idx = new SysDataIndex();
        idx.id = Ids.uuid();
        idx.tableId = t.id;
        idx.indexName = indexName;
        idx.fieldCodes = JsonUtil.toJson(req.fieldCodes);
        idx.isUnique = unique ? 1 : 0;
        idx.createTime = now;
        idx.updateTime = now;
        indexMapper.insert(idx);
        ddl.createIndex(t.physicalName, indexName, req.fieldCodes, unique);
        opLog.log("TABLE_ALTER", "TABLE", tableCode, t.id, "创建索引 " + indexName);
        return idx;
    }

    private boolean indexExists(String indexName) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM sqlite_master WHERE type='index' AND name=?",
                Integer.class, indexName);
        return n != null && n > 0;
    }

    @Transactional
    public void delete(String tableCode, String indexId) {
        SysDataTable t = tableService.requireTable(tableCode);
        SysDataIndex idx = indexMapper.selectById(indexId);
        if (idx == null || !idx.tableId.equals(t.id)) {
            throw BizException.notFound("索引不存在");
        }
        ddl.dropIndex(idx.indexName);
        indexMapper.deleteById(indexId);
        opLog.log("TABLE_ALTER", "TABLE", tableCode, t.id, "删除索引 " + idx.indexName);
    }
}