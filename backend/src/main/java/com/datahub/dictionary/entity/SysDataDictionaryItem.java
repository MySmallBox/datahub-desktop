package com.datahub.dictionary.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_data_dictionary_item")
public class SysDataDictionaryItem {
    @TableId(type = IdType.INPUT)
    public String id;
    public String dictionaryId;
    public String itemName;
    public String itemCode;
    public Integer sortNo;
    public Integer status;
    public String description;
    public String createTime;
    public String updateTime;
}