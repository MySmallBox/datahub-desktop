package com.datahub.filter;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_saved_filter")
public class SysSavedFilter {
    @TableId(type = IdType.INPUT)
    public String id;
    public String tableId;
    public String listCode;
    public String name;
    public String requestJson;
    public String createTime;
    public String updateTime;
}
