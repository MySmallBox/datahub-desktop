package com.datahub.view.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_view_field")
public class SysViewField {
    @TableId(type = IdType.INPUT)
    public String id;
    public String viewId;
    public String fieldName;
    public String fieldCode;
    public String description;
    public String fieldType;
    public Integer visible;
    public Integer filterable;
    public Integer sortable;
    public Integer sortNo;
}