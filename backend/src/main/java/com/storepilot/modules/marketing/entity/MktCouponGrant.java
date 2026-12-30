package com.storepilot.modules.marketing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("mkt_coupon_grant")
public class MktCouponGrant {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long couponId;
    private Long memberId;
    private String memberName;
    private String memberPhone;
    private String code;
    private String status;
    private LocalDateTime receivedAt;
    private LocalDateTime expireAt;
    private LocalDateTime usedAt;
    private Long orderId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
