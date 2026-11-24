package com.datahub.metadata.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_data_index")
public class SysDataIndex {
    @TableId(type = IdType.INPUT)
    public String id;
    public String tableId;
    public String indexName;
    public String fieldCodes;
    public Integer isUnique;
    public String createTime;
    public String updateTime;
}