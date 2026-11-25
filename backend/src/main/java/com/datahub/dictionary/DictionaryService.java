package com.datahub.dictionary;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.dictionary.entity.SysDataDictionary;
import com.datahub.dictionary.entity.SysDataDictionaryItem;
import com.datahub.dictionary.mapper.DictionaryItemMapper;
import com.datahub.dictionary.mapper.DictionaryMapper;
import com.datahub.engine.SqlNames;
import com.datahub.system.OperationLogService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class DictionaryService {

    private final DictionaryMapper dictMapper;
    private final DictionaryItemMapper itemMapper;
    private final JdbcTemplate jdbc;
    private final OperationLogService opLog;

    public DictionaryService(DictionaryMapper dictMapper, DictionaryItemMapper itemMapper,
                             JdbcTemplate jdbc, OperationLogService opLog) {
        this.dictMapper = dictMapper;
        this.itemMapper = itemMapper;
        this.jdbc = jdbc;
        this.opLog = opLog;
    }

    public List<SysDataDictionary> list() {
        return dictMapper.selectList(new QueryWrapper<SysDataDictionary>().orderByAsc("create_time"));
    }

    public SysDataDictionary requireByCode(String code) {
        SysDataDictionary d = dictMapper.selectOne(new QueryWrapper<SysDataDictionary>().eq("dict_code", code));
        if (d == null) {
            throw BizException.notFound("字典不存在: " + code);
        }
        return d;
    }

    public List<SysDataDictionaryItem> items(String dictCode) {
        SysDataDictionary d = requireByCode(dictCode);
        return itemMapper.selectList(new QueryWrapper<SysDataDictionaryItem>()
                .eq("dictionary_id", d.id).orderByAsc("sort_no"));
    }

    public List<SysDataDictionaryItem> enabledItems(String dictCode) {
        SysDataDictionary d = requireByCode(dictCode);
        return itemMapper.selectList(new QueryWrapper<SysDataDictionaryItem>()
                .eq("dictionary_id", d.id).eq("status", 1).orderByAsc("sort_no"));
    }

    @Transactional
    public SysDataDictionary create(String dictName, String dictCode, String description) {
        if (dictName == null || dictName.isBlank() || dictCode == null || dictCode.isBlank()) {
            throw BizException.badRequest("字典名称和编码不能为空");
        }
        dictCode = dictCode.trim().toUpperCase();
        if (!dictCode.matches("^[A-Z][A-Z0-9_]{0,30}$")) {
            throw BizException.badRequest("字典编码必须为大写字母开头，仅含大写字母/数字/下划线");
        }
        if (dictMapper.selectCount(new QueryWrapper<SysDataDictionary>().eq("dict_code", dictCode)) > 0) {
            throw BizException.conflict("字典编码已存在: " + dictCode);
        }
        String now = Ids.now();
        SysDataDictionary d = new SysDataDictionary();
        d.id = Ids.uuid();
        d.dictName = dictName;
        d.dictCode = dictCode;
        d.description = description;
        d.status = 1;
        d.createTime = now;
        d.updateTime = now;
        dictMapper.insert(d);
        opLog.log("DICT_ALTER", "DICT", dictCode, d.id, "新增字典 " + dictName);
        return d;
    }

    @Transactional
    public void update(String dictCode, String dictName, String description, Integer status) {
        SysDataDictionary d = requireByCode(dictCode);
        if (dictName != null && !dictName.isBlank()) {
            d.dictName = dictName;
        }
        if (description != null) {
            d.description = description;
        }
        if (status != null) {
            d.status = status;
        }
        d.updateTime = Ids.now();
        dictMapper.updateById(d);
        opLog.log("DICT_ALTER", "DICT", dictCode, d.id, "修改字典");
    }

    @Transactional
    public void delete(String dictCode) {
        SysDataDictionary d = requireByCode(dictCode);
        List<Map<String, Object>> refs = enumFieldRefs(dictCode);
        if (!refs.isEmpty()) {
            throw BizException.conflict("字典被 " + refs.size() + " 个枚举字段引用，无法删除");
        }
        itemMapper.delete(new QueryWrapper<SysDataDictionaryItem>().eq("dictionary_id", d.id));
        dictMapper.deleteById(d.id);
        opLog.log("DICT_ALTER", "DICT", dictCode, d.id, "删除字典");
    }

    @Transactional
    public SysDataDictionaryItem addItem(String dictCode, String itemName, String itemCode, String description) {
        SysDataDictionary d = requireByCode(dictCode);
        if (itemName == null || itemName.isBlank() || itemCode == null || itemCode.isBlank()) {
            throw BizException.badRequest("明细名称和编码不能为空");
        }
        if (itemMapper.selectCount(new QueryWrapper<SysDataDictionaryItem>()
                .eq("dictionary_id", d.id).eq("item_code", itemCode)) > 0) {
            throw BizException.conflict("明细编码已存在: " + itemCode);
        }
        Integer maxSort = jdbc.queryForObject("SELECT COALESCE(MAX(sort_no),0) FROM sys_data_dictionary_item WHERE dictionary_id=?",
                Integer.class, d.id);
        String now = Ids.now();
        SysDataDictionaryItem item = new SysDataDictionaryItem();
        item.id = Ids.uuid();
        item.dictionaryId = d.id;
        item.itemName = itemName;
        item.itemCode = itemCode;
        item.sortNo = (maxSort == null ? 0 : maxSort) + 10;
        item.status = 1;
        item.description = description;
        item.createTime = now;
        item.updateTime = now;
        itemMapper.insert(item);
        opLog.log("DICT_ALTER", "DICT", dictCode, d.id, "新增字典明细 " + itemCode);
        return item;
    }

    @Transactional
    public void updateItem(String dictCode, String itemId, String itemName, String description, Integer status) {
        SysDataDictionary d = requireByCode(dictCode);
        SysDataDictionaryItem item = requireItem(d.id, itemId);
        if (itemName != null && !itemName.isBlank()) {
            item.itemName = itemName;
        }
        if (description != null) {
            item.description = description;
        }
        if (status != null) {
            item.status = status;
        }
        item.updateTime = Ids.now();
        itemMapper.updateById(item);
        opLog.log("DICT_ALTER", "DICT", dictCode, d.id, "修改字典明细 " + item.itemCode);
    }

    @Transactional
    public void deleteItem(String dictCode, String itemId) {
        SysDataDictionary d = requireByCode(dictCode);
        SysDataDictionaryItem item = requireItem(d.id, itemId);
        long used = countUsage(dictCode, item.itemCode);
        if (used > 0) {
            throw BizException.conflict("该明细被 " + used + " 条业务数据使用，无法删除");
        }
        itemMapper.deleteById(itemId);
        opLog.log("DICT_ALTER", "DICT", dictCode, d.id, "删除字典明细 " + item.itemCode);
    }

    @Transactional
    public void sortItems(String dictCode, List<String> itemIdsInOrder) {
        SysDataDictionary d = requireByCode(dictCode);
        int sort = 10;
        for (String itemId : itemIdsInOrder) {
            SysDataDictionaryItem item = requireItem(d.id, itemId);
            item.sortNo = sort;
            sort += 10;
            item.updateTime = Ids.now();
            itemMapper.updateById(item);
        }
        opLog.log("DICT_ALTER", "DICT", dictCode, d.id, "调整字典明细排序");
    }

    private SysDataDictionaryItem requireItem(String dictId, String itemId) {
        SysDataDictionaryItem item = itemMapper.selectById(itemId);
        if (item == null || !item.dictionaryId.equals(dictId)) {
            throw BizException.notFound("字典明细不存在");
        }
        return item;
    }

    private List<Map<String, Object>> enumFieldRefs(String dictCode) {
        return jdbc.queryForList(
                "SELECT f.field_code, f.config, t.physical_name FROM sys_data_field f " +
                        "JOIN sys_data_table t ON f.table_id = t.id " +
                        "WHERE f.field_type='ENUM' AND f.config LIKE ?",
                "%\"dictCode\":\"" + dictCode + "\"%");
    }

    private long countUsage(String dictCode, String itemCode) {
        long total = 0;
        for (Map<String, Object> ref : enumFieldRefs(dictCode)) {
            String physical = (String) ref.get("physical_name");
            String fieldCode = (String) ref.get("field_code");
            Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + SqlNames.quote(physical)
                    + " WHERE is_deleted=0 AND " + SqlNames.quote(fieldCode) + " = ?", Long.class, itemCode);
            total += n == null ? 0 : n;
        }
        return total;
    }

    public Map<String, String> itemDisplayMap(String dictCode) {
        java.util.Map<String, String> map = new java.util.HashMap<>();
        for (SysDataDictionaryItem item : items(dictCode)) {
            map.put(item.itemCode, item.itemName);
        }
        return map;
    }

    public boolean isValidItem(String dictCode, String itemCode, boolean enabledOnly) {
        List<SysDataDictionaryItem> list = enabledOnly ? enabledItems(dictCode) : items(dictCode);
        return list.stream().anyMatch(i -> i.itemCode.equals(itemCode));
    }

    public String configDictCode(String configJson) {
        Object v = JsonUtil.toMap(configJson).get("dictCode");
        return v == null ? null : v.toString();
    }
}