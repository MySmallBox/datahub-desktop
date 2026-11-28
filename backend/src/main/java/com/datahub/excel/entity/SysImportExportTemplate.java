package com.datahub.excel.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_import_export_template")
public class SysImportExportTemplate {
    @TableId(type = IdType.INPUT)
    public String id;
    public String tableId;
    public String templateName;
    public String templateType;
    public String templateCode;
    public Integer isDefault;
    public String config;
    public String createTime;
    public String updateTime;
}
