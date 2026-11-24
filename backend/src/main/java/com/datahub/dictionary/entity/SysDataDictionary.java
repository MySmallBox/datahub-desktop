package com.datahub.dictionary.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_data_dictionary")
public class SysDataDictionary {
    @TableId(type = IdType.INPUT)
    public String id;
    public String dictName;
    public String dictCode;
    public String description;
    public Integer status;
    public String createTime;
    public String updateTime;
}