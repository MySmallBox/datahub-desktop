package com.datahub.metadata.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.datahub.metadata.entity.SysTableRelation;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TableRelationMapper extends BaseMapper<SysTableRelation> {
}
