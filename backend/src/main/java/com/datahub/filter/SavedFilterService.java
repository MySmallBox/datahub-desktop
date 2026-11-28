package com.datahub.filter;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.filter.mapper.SavedFilterMapper;
import com.datahub.metadata.DataTableService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SavedFilterService {

    private final SavedFilterMapper mapper;
    private final DataTableService tableService;

    public SavedFilterService(SavedFilterMapper mapper, DataTableService tableService) {
        this.mapper = mapper;
        this.tableService = tableService;
    }

    public List<Map<String, Object>> list(String tableCode, String listCode) {
        var table = tableService.requireTable(tableCode);
        return mapper.selectList(new QueryWrapper<SysSavedFilter>()
                        .eq("table_id", table.id)
                        .eq("list_code", listCode == null ? "DEFAULT" : listCode)
                        .orderByAsc("name"))
                .stream().map(item -> {
                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("id", item.id);
                    result.put("name", item.name);
                    result.put("query", JsonUtil.toMap(item.requestJson));
                    return result;
                }).toList();
    }

    @Transactional
    public void save(String tableCode, String listCode, String name, Map<String, Object> query) {
        var table = tableService.requireTable(tableCode);
        String filterName = name == null ? "" : name.trim();
        if (filterName.isEmpty() || filterName.length() > 50) {
            throw BizException.badRequest("筛选名称必须为 1-50 个字符");
        }
        validateQuery(query);
        Map<String, Object> normalized = new LinkedHashMap<>(query);
        normalized.remove("name");
        normalized.remove("page");
        normalized.remove("size");
        String targetListCode = listCode == null ? "DEFAULT" : listCode;
        SysSavedFilter item = mapper.selectOne(new QueryWrapper<SysSavedFilter>()
                .eq("table_id", table.id).eq("list_code", targetListCode).eq("name", filterName));
        String now = Ids.now();
        boolean isNew = item == null;
        if (isNew) {
            item = new SysSavedFilter();
            item.id = Ids.uuid();
            item.tableId = table.id;
            item.listCode = targetListCode;
            item.name = filterName;
            item.createTime = now;
        }
        item.requestJson = JsonUtil.toJson(normalized);
        item.updateTime = now;
        if (isNew) {
            mapper.insert(item);
        } else {
            mapper.updateById(item);
        }
    }

    @Transactional
    public void delete(String tableCode, String id) {
        var table = tableService.requireTable(tableCode);
        SysSavedFilter item = mapper.selectById(id);
        if (item == null || !table.id.equals(item.tableId)) {
            throw BizException.notFound("筛选方案不存在");
        }
        mapper.deleteById(id);
    }

    private void validateQuery(Map<String, Object> query) {
        if (query == null) {
            throw BizException.badRequest("筛选条件不能为空");
        }
        Object conditions = query.get("conditions");
        if (conditions instanceof List<?> list && list.size() > 50) {
            throw BizException.badRequest("筛选条件过多");
        }
        Object keyword = query.get("keyword");
        if (keyword instanceof String text && text.length() > 200) {
            throw BizException.badRequest("关键词过长");
        }
        Object sorts = query.get("sorts");
        if (sorts instanceof List<?> list && list.size() > 5) {
            throw BizException.badRequest("排序条件过多");
        }
    }
}
