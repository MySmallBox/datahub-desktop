package com.datahub.menu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_menu")
public class SysMenu {
    @TableId(type = IdType.INPUT)
    public String id;
    public String menuName;
    public String menuCode;
    public String icon;
    public String menuType;
    public String targetType;
    public String targetId;
    public String parentId;
    public Integer sortNo;
    public Integer status;
    public String createTime;
    public String updateTime;
}