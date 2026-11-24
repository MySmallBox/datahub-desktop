package com.datahub.metadata.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_data_field")
public class SysDataField {
    @TableId(type = IdType.INPUT)
    public String id;
    public String tableId;
    public String fieldName;
    public String fieldCode;
    public String description;
    public String fieldType;
    public Integer isRequired;
    public Integer isUnique;
    public String defaultValue;
    public Integer status;
    public Integer sortNo;
    public Integer isSystem;
    public String config;
    public String createTime;
    public String updateTime;
}