package com.datahub.metadata.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_serial_counter")
public class SysSerialCounter {
    @TableId(type = IdType.INPUT)
    public String id;
    public String ruleId;
    public String periodKey;
    public Integer currentValue;
    public String updateTime;
}