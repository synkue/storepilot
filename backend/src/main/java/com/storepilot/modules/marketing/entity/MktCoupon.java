package com.storepilot.modules.marketing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("mkt_coupon")
public class MktCoupon {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String name;
    private String type;
    private BigDecimal faceValue;
    private BigDecimal minAmount;
    private Integer totalQty;
    private Integer issuedQty;
    private Integer usedQty;
    private Integer perMemberLimit;
    private LocalDateTime validFrom;
    private LocalDateTime validTo;
    private String scopeType;
    private String scopeIds;
    private String status;
    private String description;
    private Long createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime deletedAt;
}
