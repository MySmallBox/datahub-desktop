package com.datahub.metadata.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_serial_rule")
public class SysSerialRule {
    @TableId(type = IdType.INPUT)
    public String id;
    public String fieldId;
    public String prefix;
    public String dateFormat;
    public Integer seqDigits;
    public String resetRule;
    public Integer allowManual;
    public String createTime;
    public String updateTime;
}