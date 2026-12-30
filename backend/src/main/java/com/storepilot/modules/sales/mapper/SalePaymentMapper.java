package com.storepilot.modules.sales.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.sales.entity.SalePayment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;

@Mapper
public interface SalePaymentMapper extends BaseMapper<SalePayment> {

    @Select("SELECT COALESCE(SUM(p.amount), 0) FROM sale_payment p JOIN sale_order o ON o.id = p.order_id AND o.tenant_id = p.tenant_id "
            + "WHERE o.tenant_id = #{tenantId} AND o.store_id = #{storeId} AND o.biz_date = #{bizDate} AND p.method = #{method}")
    BigDecimal sumByBizDateAndMethod(@Param("tenantId") Long tenantId, @Param("storeId") Long storeId,
                                     @Param("bizDate") LocalDate bizDate, @Param("method") String method);
}
