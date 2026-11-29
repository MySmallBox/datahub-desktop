package com.datahub.layout.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_list_layout")
public class SysListLayout {
    @TableId(type = IdType.INPUT)
    public String id;
    public String tableId;
    public String listCode;
    public String listName;
    public Integer pageSize;
    public Integer defaultSearchExpanded;
    public Integer searchColumns;
    public Integer keywordSearchEnabled;
    public String defaultSort;
    public String keywordFields;
    public String createTime;
    public String updateTime;
}