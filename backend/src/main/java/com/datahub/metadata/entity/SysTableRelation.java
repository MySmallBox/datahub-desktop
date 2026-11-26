package com.datahub.metadata.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_table_relation")
public class SysTableRelation {
    @TableId(type = IdType.INPUT)
    public String id;
    public String sourceTableId;
    public String targetTableId;
    public String relationType;
    public String ownerFieldId;
    public String displayConfig;
    public String childConfig;
    public Integer managedField;
    public String createTime;
    public String updateTime;
}
