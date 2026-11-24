package com.datahub.file.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_file")
public class SysFile {
    @TableId(type = IdType.INPUT)
    public String id;
    public String fileName;
    public String mimeType;
    public String extension;
    public Long fileSize;
    public String storagePath;
    public String sha256;
    public String uploadTime;
}