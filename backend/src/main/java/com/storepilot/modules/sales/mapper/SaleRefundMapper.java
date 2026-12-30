package com.storepilot.modules.sales.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.sales.entity.SaleRefund;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Mapper
public interface SaleRefundMapper extends BaseMapper<SaleRefund> {

    @Select("SELECT COALESCE(SUM(amount), 0) FROM sale_refund WHERE tenant_id = #{tenantId} AND store_id = #{storeId} "
            + "AND created_at >= #{start} AND created_at < #{end}")
    BigDecimal sumAmount(@Param("tenantId") Long tenantId, @Param("storeId") Long storeId,
                         @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Select("SELECT COUNT(*) FROM sale_refund WHERE tenant_id = #{tenantId} AND store_id = #{storeId} "
            + "AND created_at >= #{start} AND created_at < #{end}")
    long countInRange(@Param("tenantId") Long tenantId, @Param("storeId") Long storeId,
                      @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Select("SELECT COALESCE(SUM(cost_amount), 0) FROM sale_refund WHERE tenant_id = #{tenantId} AND store_id = #{storeId} "
            + "AND created_at >= #{start} AND created_at < #{end}")
    BigDecimal sumCost(@Param("tenantId") Long tenantId, @Param("storeId") Long storeId,
                       @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
}
