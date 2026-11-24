package com.datahub.view.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_view")
public class SysView {
    @TableId(type = IdType.INPUT)
    public String id;
    public String viewName;
    public String viewCode;
    public String description;
    public String sqlText;
    public Integer status;
    public String createTime;
    public String updateTime;
}