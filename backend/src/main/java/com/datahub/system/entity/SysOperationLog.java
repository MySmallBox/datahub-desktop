package com.datahub.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_operation_log")
public class SysOperationLog {
    @TableId(type = IdType.INPUT)
    public String id;
    public String operTime;
    public String operType;
    public String targetType;
    public String targetCode;
    public String targetId;
    public String detail;
    public String result;
    public String message;
    public String operator;
}