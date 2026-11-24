package com.datahub.metadata.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_data_table")
public class SysDataTable {
    @TableId(type = IdType.INPUT)
    public String id;
    public String tableName;
    public String tableCode;
    public String physicalName;
    public String description;
    public Integer status;
    public String createTime;
    public String updateTime;
}