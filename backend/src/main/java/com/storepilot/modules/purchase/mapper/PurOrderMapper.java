package com.storepilot.modules.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.purchase.entity.PurOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PurOrderMapper extends BaseMapper<PurOrder> {

    /** 行锁读取采购单，串行化并发收货 */
    @Select("SELECT * FROM pur_order WHERE id = #{id} AND tenant_id = #{tenantId} FOR UPDATE")
    PurOrder selectForUpdate(@Param("id") Long id, @Param("tenantId") Long tenantId);
}
