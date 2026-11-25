package com.datahub.layout.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_form_layout")
public class SysFormLayout {
    @TableId(type = IdType.INPUT)
    public String id;
    public String tableId;
    public String formCode;
    public String formName;
    public Integer columns;
    public String createMode;
    public String createTime;
    public String updateTime;
}