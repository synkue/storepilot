package com.storepilot.modules.inventory.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.inventory.entity.InvStockLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface InvStockLogMapper extends BaseMapper<InvStockLog> {
}
