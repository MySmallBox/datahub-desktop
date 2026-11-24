package com.datahub.view.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_view_write_mapping")
public class SysViewWriteMapping {
    @TableId(type = IdType.INPUT)
    public String id;
    public String viewId;
    public String targetTableId;
    public String pkFieldCode;
    public String fieldMapping;
    public Integer allowCreate;
    public Integer allowDelete;
    public String createTime;
    public String updateTime;
}