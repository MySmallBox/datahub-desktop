package com.datahub.metadata.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_data_relation")
public class SysDataRelation {
    @TableId(type = IdType.INPUT)
    public String id;
    public String fieldId;
    public String targetTableId;
    public String targetFieldId;
    public String displayFieldIds;
    public String listFieldIds;
    public String searchFieldIds;
    public String onDelete;
    public String createTime;
    public String updateTime;
}