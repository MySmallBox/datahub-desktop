package com.datahub.layout.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_detail_layout")
public class SysDetailLayout {
    @TableId(type = IdType.INPUT)
    public String id;
    public String tableId;
    public String detailCode;
    public String detailName;
    public String config;
    public String createTime;
    public String updateTime;
}