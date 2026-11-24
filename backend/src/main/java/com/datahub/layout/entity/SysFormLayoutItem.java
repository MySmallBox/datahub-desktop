package com.datahub.layout.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_form_layout_item")
public class SysFormLayoutItem {
    @TableId(type = IdType.INPUT)
    public String id;
    public String layoutId;
    public String fieldId;
    public String label;
    public Integer span;
    public Integer sortNo;
    public Integer visible;
    public Integer readonly;
    public Integer required;
    public Integer disabled;
    public String placeholder;
    public String defaultValue;
    public String validationMessage;
    public String sceneConfig;
    public String linkageConfig;
}