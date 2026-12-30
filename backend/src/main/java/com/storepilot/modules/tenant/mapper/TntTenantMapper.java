package com.storepilot.modules.tenant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.tenant.entity.TntTenant;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TntTenantMapper extends BaseMapper<TntTenant> {
}
