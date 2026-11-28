package com.datahub.layout;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.layout.entity.SysDetailLayout;
import com.datahub.layout.entity.SysTableButton;
import com.datahub.layout.mapper.DetailLayoutMapper;
import com.datahub.layout.mapper.TableButtonMapper;
import com.datahub.metadata.DataTableService;
import com.datahub.system.OperationLogService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class ButtonService {

    public static final Set<String> STYLES = Set.of("solid", "plain", "link", "text", "round");
    public static final Set<String> COLORS = Set.of("default", "primary", "success", "warning", "danger", "info");
    private static final Set<String> OPS = Set.of("EQ", "NE", "GT", "GE", "LT", "LE", "IS_NULL", "IS_NOT_NULL");

    private final TableButtonMapper mapper;
    private final DetailLayoutMapper detailMapper;
    private final DataTableService tableService;
    private final OperationLogService opLog;

    public ButtonService(TableButtonMapper mapper, DetailLayoutMapper detailMapper,
                         DataTableService tableService, OperationLogService opLog) {
        this.mapper = mapper;
        this.detailMapper = detailMapper;
        this.tableService = tableService;
        this.opLog = opLog;
    }

    public List<SysTableButton> list(String tableCode) {
        return list(tableCode, "DEFAULT");
    }

    public List<SysTableButton> list(String tableCode, String listCode) {
        var t = tableService.requireTable(tableCode);
        return mapper.selectList(new QueryWrapper<SysTableButton>()
                .eq("table_id", t.id).eq("list_code", listCode == null ? "DEFAULT" : listCode)
                .orderByAsc("zone").orderByAsc("sort_no"));
    }

    public List<SysTableButton> listAll(String tableCode) {
        var t = tableService.requireTable(tableCode);
        return mapper.selectList(new QueryWrapper<SysTableButton>()
                .eq("table_id", t.id).orderByAsc("list_code").orderByAsc("zone").orderByAsc("sort_no"));
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public void saveAll(String tableCode, List<Map<String, Object>> buttons) {
        saveAll(tableCode, "DEFAULT", buttons);
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public void saveAll(String tableCode, String listCode, List<Map<String, Object>> buttons) {
        var t = tableService.requireTable(tableCode);
        String targetListCode = listCode == null ? "DEFAULT" : listCode;
        String now = Ids.now();
        Map<String, Integer> seq = new HashMap<>();
        List<SysTableButton> entities = new ArrayList<>();
        for (Map<String, Object> b : buttons) {
            String key = (String) b.get("key");
            String label = (String) b.get("label");
            String zone = (String) b.get("zone");
            if (key == null || label == null || zone == null) {
                throw BizException.badRequest("按钮 key/label/zone 不能为空");
            }
            if (!List.of("TOP", "ROW").contains(zone)) {
                throw BizException.badRequest("按钮区域必须为 TOP/ROW");
            }
            String style = (String) b.getOrDefault("style", "solid");
            String color = (String) b.getOrDefault("color", "default");
            if (!STYLES.contains(style) || !COLORS.contains(color)) {
                throw BizException.badRequest("非法按钮样式或颜色: " + style + "/" + color);
            }
            String action = (String) b.get("action");
            String formCode = (String) b.get("formCode");
            String detailCode = (String) b.get("detailCode");
            if (key.startsWith("c:")) {
                if ("DETAIL".equals(action)) {
                    if (detailCode == null || detailCode.isBlank()) {
                        throw BizException.badRequest("详情按钮必须选择详情布局");
                    }
                    if (!"DEFAULT".equals(detailCode) && detailMapper.selectCount(new QueryWrapper<SysDetailLayout>()
                            .eq("table_id", t.id).eq("detail_code", detailCode)) == 0) {
                        throw BizException.badRequest("详情布局不存在: " + detailCode);
                    }
                    formCode = null;
                } else {
                    if (!List.of("CREATE", "EDIT").contains(action) || formCode == null) {
                        throw BizException.badRequest("自定义按钮必须配置动作与关联表单或详情");
                    }
                    detailCode = null;
                }
            }
            Object ew = b.get("enableWhen");
            if (ew instanceof Map<?, ?> m && m.get("fieldCode") != null) {
                String op = String.valueOf(m.get("op"));
                if (!OPS.contains(op)) {
                    throw BizException.badRequest("非法启用条件操作符: " + op);
                }
                tableService.requireField(t.id, (String) m.get("fieldCode"));
            }
            int sort = seq.merge(zone, 10, Integer::sum);
            SysTableButton e = new SysTableButton();
            e.id = Ids.uuid();
            e.tableId = t.id;
            e.listCode = targetListCode;
            e.buttonKey = key;
            e.label = label;
            e.zone = zone;
            e.style = style;
            e.color = color;
            e.sortNo = sort;
            e.enableWhen = ew == null ? null : JsonUtil.toJson(ew);
            e.action = action;
            e.formCode = formCode;
            e.detailCode = detailCode;
            e.createTime = now;
            e.updateTime = now;
            entities.add(e);
        }
        mapper.delete(new QueryWrapper<SysTableButton>()
                .eq("table_id", t.id).eq("list_code", targetListCode));
        for (SysTableButton e : entities) {
            mapper.insert(e);
        }
        opLog.log("LIST_ALTER", "TABLE", tableCode, t.id, "保存列表按钮配置 " + targetListCode + "：" + entities.size() + " 个");
    }

    @Transactional
    public void copy(String tableCode, String sourceListCode, String targetListCode) {
        List<SysTableButton> source = list(tableCode, sourceListCode);
        List<Map<String, Object>> buttons = new ArrayList<>();
        for (SysTableButton button : source) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", button.buttonKey);
            item.put("label", button.label);
            item.put("zone", button.zone);
            item.put("style", button.style);
            item.put("color", button.color);
            item.put("enableWhen", button.enableWhen == null ? null : JsonUtil.toMap(button.enableWhen));
            item.put("action", button.action);
            item.put("formCode", button.formCode);
            item.put("detailCode", button.detailCode);
            buttons.add(item);
        }
        saveAll(tableCode, targetListCode, buttons);
    }

    public List<Map<String, Object>> listConfig(String tableCode) {
        return listConfig(tableCode, "DEFAULT");
    }

    public List<Map<String, Object>> listConfig(String tableCode, String listCode) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (SysTableButton b : list(tableCode, listCode)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", b.buttonKey);
            m.put("label", b.label);
            m.put("zone", b.zone);
            m.put("style", b.style);
            m.put("color", b.color);
            m.put("enableWhen", b.enableWhen == null ? null : JsonUtil.toMap(b.enableWhen));
            m.put("action", b.action);
            m.put("formCode", b.formCode);
            m.put("detailCode", b.detailCode);
            result.add(m);
        }
        return result;
    }

    public long countByDetail(String tableId, String detailCode) {
        return mapper.selectCount(new QueryWrapper<SysTableButton>()
                .eq("table_id", tableId).eq("detail_code", detailCode));
    }

    public Map<String, Object> toConfig(String tableCode) {
        return toConfig(tableCode, "DEFAULT");
    }

    public Map<String, Object> toConfig(String tableCode, String listCode) {
        List<Map<String, Object>> top = new ArrayList<>();
        List<Map<String, Object>> row = new ArrayList<>();
        for (SysTableButton b : list(tableCode, listCode)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", b.buttonKey);
            m.put("label", b.label);
            m.put("style", b.style);
            m.put("color", b.color);
            m.put("enableWhen", b.enableWhen == null ? null : JsonUtil.toMap(b.enableWhen));
            m.put("action", b.action);
            m.put("formCode", b.formCode);
            m.put("detailCode", b.detailCode);
            (b.zone.equals("TOP") ? top : row).add(m);
        }
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("top", top);
        config.put("row", row);
        return config;
    }
}