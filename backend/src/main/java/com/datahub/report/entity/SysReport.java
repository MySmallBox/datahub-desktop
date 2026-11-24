package com.datahub.report.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_report")
public class SysReport {
    @TableId(type = IdType.INPUT)
    public String id;
    public String reportName;
    public String reportCode;
    public String description;
    public String sourceType;
    public String sourceId;
    public String filterConfig;
    public String groupConfig;
    public String metricConfig;
    public String sortConfig;
    public String chartType;
    public String chartConfig;
    public Integer status;
    public String createTime;
    public String updateTime;
}