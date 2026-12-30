package com.storepilot.modules.marketing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.marketing.entity.MktCouponGrant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface MktCouponGrantMapper extends BaseMapper<MktCouponGrant> {

    /** 核销优惠券：仅允许未使用的券被核销一次，返回受影响行数用于并发校验 */
    @Update("UPDATE mkt_coupon_grant SET status = 'used', used_at = now(), order_id = #{orderId}, updated_at = now() "
            + "WHERE id = #{id} AND tenant_id = #{tenantId} AND status = 'unused'")
    int markUsed(@Param("id") Long id, @Param("tenantId") Long tenantId, @Param("orderId") Long orderId);
}
