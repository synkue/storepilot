package com.storepilot.modules.sales.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.sales.entity.SaleOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface SaleOrderMapper extends BaseMapper<SaleOrder> {

    @Select("SELECT * FROM sale_order WHERE id = #{id} AND tenant_id = #{tenantId} FOR UPDATE")
    SaleOrder selectForUpdate(@Param("id") Long id, @Param("tenantId") Long tenantId);

    @Select("SELECT * FROM sale_order WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND biz_date = #{bizDate}")
    List<SaleOrder> selectByBizDate(@Param("tenantId") Long tenantId, @Param("storeId") Long storeId, @Param("bizDate") LocalDate bizDate);
}
