package com.datahub.layout.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_table_button")
public class SysTableButton {
    @TableId(type = IdType.INPUT)
    public String id;
    public String tableId;
    public String listCode;
    public String buttonKey;
    public String label;
    public String zone;
    public String style;
    public String color;
    public Integer sortNo;
    public String enableWhen;
    public String action;
    public String formCode;
    public String detailCode;
    public String templateCode;
    public String createTime;
    public String updateTime;
}