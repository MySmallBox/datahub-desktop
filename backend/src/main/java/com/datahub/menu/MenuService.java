package com.datahub.menu;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.menu.entity.SysMenu;
import com.datahub.menu.mapper.MenuMapper;
import com.datahub.system.OperationLogService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class MenuService {

    private final MenuMapper mapper;
    private final JdbcTemplate jdbc;
    private final OperationLogService opLog;

    public MenuService(MenuMapper mapper, JdbcTemplate jdbc, OperationLogService opLog) {
        this.mapper = mapper;
        this.jdbc = jdbc;
        this.opLog = opLog;
    }

    public List<Map<String, Object>> tree(boolean enabledOnly) {
        List<SysMenu> all = mapper.selectList(new QueryWrapper<SysMenu>().orderByAsc("sort_no"));
        Map<String, Map<String, Object>> nodes = new LinkedHashMap<>();
        for (SysMenu m : all) {
            if (enabledOnly && !Integer.valueOf(1).equals(m.status)) {
                continue;
            }
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("id", m.id);
            node.put("menuName", m.menuName);
            node.put("menuCode", m.menuCode);
            node.put("icon", m.icon);
            node.put("menuType", m.menuType);
            node.put("targetType", m.targetType);
            node.put("targetId", m.targetId);
            node.put("targetCode", resolveTargetCode(m));
            node.put("parentId", m.parentId);
            node.put("sortNo", m.sortNo);
            node.put("status", m.status);
            node.put("children", new ArrayList<Map<String, Object>>());
            nodes.put(m.id, node);
        }
        List<Map<String, Object>> roots = new ArrayList<>();
        for (Map<String, Object> node : nodes.values()) {
            String parentId = (String) node.get("parentId");
            if (parentId != null && nodes.containsKey(parentId)) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> children = (List<Map<String, Object>>) nodes.get(parentId).get("children");
                children.add(node);
            } else {
                roots.add(node);
            }
        }
        return roots;
    }

    private String resolveTargetCode(SysMenu m) {
        if (m.targetType == null || m.targetId == null) {
            return null;
        }
        String table = switch (m.targetType) {
            case "TABLE" -> "sys_data_table";
            case "VIEW" -> "sys_view";
            case "REPORT" -> "sys_report";
            default -> null;
        };
        if (table == null) {
            return null;
        }
        String col = switch (m.targetType) {
            case "TABLE" -> "table_code";
            case "VIEW" -> "view_code";
            default -> "report_code";
        };
        List<String> codes = jdbc.queryForList("SELECT " + col + " FROM " + table + " WHERE id=?", String.class, m.targetId);
        return codes.isEmpty() ? null : codes.get(0);
    }

    @Transactional
    public SysMenu create(Map<String, Object> body) {
        String menuName = str(body, "menuName");
        String menuCode = str(body, "menuCode");
        String menuType = str(body, "menuType");
        if (menuName == null || menuCode == null || menuType == null) {
            throw BizException.badRequest("菜单名称/编码/类型不能为空");
        }
        if (!List.of("DIR", "DATA", "REPORT").contains(menuType)) {
            throw BizException.badRequest("菜单类型必须为 DIR/DATA/REPORT");
        }
        if (mapper.selectCount(new QueryWrapper<SysMenu>().eq("menu_code", menuCode)) > 0) {
            throw BizException.conflict("菜单编码已存在: " + menuCode);
        }
        String targetType = str(body, "targetType");
        String targetId = str(body, "targetId");
        if (!"DIR".equals(menuType)) {
            if (targetType == null || targetId == null) {
                throw BizException.badRequest("数据/报表菜单必须关联对象");
            }
            validateTarget(targetType, targetId);
        }
        String parentId = str(body, "parentId");
        if (parentId != null) {
            SysMenu parent = mapper.selectById(parentId);
            if (parent == null) {
                throw BizException.badRequest("父级菜单不存在");
            }
            if (!"DIR".equals(parent.menuType)) {
                throw BizException.badRequest("只有目录类型菜单可以包含子菜单");
            }
        }
        String now = Ids.now();
        SysMenu m = new SysMenu();
        m.id = Ids.uuid();
        m.menuName = menuName;
        m.menuCode = menuCode;
        m.icon = str(body, "icon");
        m.menuType = menuType;
        m.targetType = targetType;
        m.targetId = targetId;
        m.parentId = parentId;
        m.sortNo = body.get("sortNo") instanceof Number n ? n.intValue() : nextSort(parentId);
        m.status = 1;
        m.createTime = now;
        m.updateTime = now;
        mapper.insert(m);
        opLog.log("MENU_ALTER", "MENU", menuCode, m.id, "新增菜单 " + menuName);
        return m;
    }

    private int nextSort(String parentId) {
        Integer max = jdbc.queryForObject("SELECT COALESCE(MAX(sort_no),0) FROM sys_menu WHERE " +
                (parentId == null ? "parent_id IS NULL" : "parent_id=?"), Integer.class,
                parentId == null ? new Object[0] : new Object[]{parentId});
        return (max == null ? 0 : max) + 10;
    }

    private void validateTarget(String targetType, String targetId) {
        String table = switch (targetType) {
            case "TABLE" -> "sys_data_table";
            case "VIEW" -> "sys_view";
            case "REPORT" -> "sys_report";
            default -> throw BizException.badRequest("非法关联对象类型: " + targetType);
        };
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE id=?", Integer.class, targetId);
        if (n == null || n == 0) {
            throw BizException.badRequest("关联对象不存在");
        }
    }

    @Transactional
    public void update(String id, Map<String, Object> body) {
        SysMenu m = mapper.selectById(id);
        if (m == null) {
            throw BizException.notFound("菜单不存在");
        }
        if (body.containsKey("menuName")) {
            m.menuName = str(body, "menuName");
        }
        if (body.containsKey("icon")) {
            m.icon = str(body, "icon");
        }
        if (body.containsKey("menuType")) {
            m.menuType = str(body, "menuType");
        }
        if (body.containsKey("targetType")) {
            m.targetType = str(body, "targetType");
        }
        if (body.containsKey("targetId")) {
            m.targetId = str(body, "targetId");
        }
        if (!"DIR".equals(m.menuType) && m.targetType != null && m.targetId != null) {
            validateTarget(m.targetType, m.targetId);
        }
        if (body.containsKey("parentId")) {
            String parentId = str(body, "parentId");
            if (id.equals(parentId)) {
                throw BizException.badRequest("父级菜单不能是自身");
            }
            if (parentId != null) {
                SysMenu parent = mapper.selectById(parentId);
                if (parent == null || !"DIR".equals(parent.menuType)) {
                    throw BizException.badRequest("父级菜单必须为目录类型");
                }
                if (isDescendant(parentId, id)) {
                    throw BizException.badRequest("不能将菜单移动到其子级下");
                }
            }
            m.parentId = parentId;
        }
        if (body.get("sortNo") instanceof Number n) {
            m.sortNo = n.intValue();
        }
        if (body.get("status") instanceof Number n) {
            m.status = n.intValue();
        }
        m.updateTime = Ids.now();
        mapper.updateById(m);
        opLog.log("MENU_ALTER", "MENU", m.menuCode, m.id, "修改菜单");
    }

    private boolean isDescendant(String candidateParent, String ancestorId) {
        String current = candidateParent;
        int depth = 0;
        while (current != null && depth++ < 20) {
            if (current.equals(ancestorId)) {
                return true;
            }
            SysMenu node = mapper.selectById(current);
            current = node == null ? null : node.parentId;
        }
        return false;
    }

    @Transactional
    public void delete(String id) {
        SysMenu m = mapper.selectById(id);
        if (m == null) {
            throw BizException.notFound("菜单不存在");
        }
        Integer children = jdbc.queryForObject("SELECT COUNT(*) FROM sys_menu WHERE parent_id=?", Integer.class, id);
        if (children != null && children > 0) {
            throw BizException.conflict("请先删除子菜单");
        }
        mapper.deleteById(id);
        opLog.log("MENU_ALTER", "MENU", m.menuCode, m.id, "删除菜单（不影响关联对象）");
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public void sort(List<Map<String, Object>> moves) {
        for (Map<String, Object> move : moves) {
            String id = (String) move.get("id");
            SysMenu m = mapper.selectById(id);
            if (m == null) {
                continue;
            }
            if (move.containsKey("parentId")) {
                m.parentId = (String) move.get("parentId");
            }
            if (move.get("sortNo") instanceof Number n) {
                m.sortNo = n.intValue();
            }
            m.updateTime = Ids.now();
            mapper.updateById(m);
        }
        opLog.log("MENU_ALTER", "MENU", null, null, "调整菜单排序/层级");
    }

    private String str(Map<String, Object> body, String key) {
        Object v = body.get(key);
        if (v == null) {
            return null;
        }
        String s = v.toString();
        return s.isBlank() ? null : s;
    }
}