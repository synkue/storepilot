package com.storepilot.modules.marketing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.marketing.entity.MktCoupon;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface MktCouponMapper extends BaseMapper<MktCoupon> {

    @Update("UPDATE mkt_coupon SET used_qty = used_qty + 1, updated_at = now() WHERE id = #{id} AND tenant_id = #{tenantId}")
    int incrementUsed(@Param("id") Long id, @Param("tenantId") Long tenantId);

    @Update("UPDATE mkt_coupon SET issued_qty = issued_qty + 1, updated_at = now() WHERE id = #{id} AND tenant_id = #{tenantId} AND issued_qty < total_qty")
    int incrementIssued(@Param("id") Long id, @Param("tenantId") Long tenantId);

    @Update("UPDATE mkt_coupon SET issued_qty = GREATEST(issued_qty - 1, 0), updated_at = now() WHERE id = #{id} AND tenant_id = #{tenantId}")
    int decrementIssued(@Param("id") Long id, @Param("tenantId") Long tenantId);
}
