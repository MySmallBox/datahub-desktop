package com.datahub.layout.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_list_layout_item")
public class SysListLayoutItem {
    @TableId(type = IdType.INPUT)
    public String id;
    public String layoutId;
    public String fieldId;
    public String relationId;
    public Integer sortNo;
    public Integer width;
    public String align;
    public String fixed;
    public Integer sortable;
    public Integer visible;
    public Integer isQuery;
    public String queryOperator;
    public Integer querySortNo;
    public Integer queryWidth;
    public String defaultQueryValue;
    public String relationFieldCode;
}