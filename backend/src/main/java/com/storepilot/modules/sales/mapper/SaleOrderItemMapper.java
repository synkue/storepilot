package com.storepilot.modules.sales.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.sales.entity.SaleOrderItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;

@Mapper
public interface SaleOrderItemMapper extends BaseMapper<SaleOrderItem> {

    @Select("SELECT COALESCE(SUM(i.cost_amount), 0) FROM sale_order_item i JOIN sale_order o ON o.id = i.order_id AND o.tenant_id = i.tenant_id "
            + "WHERE o.tenant_id = #{tenantId} AND o.store_id = #{storeId} AND o.biz_date = #{bizDate}")
    BigDecimal sumCostByBizDate(@Param("tenantId") Long tenantId, @Param("storeId") Long storeId, @Param("bizDate") LocalDate bizDate);
}
