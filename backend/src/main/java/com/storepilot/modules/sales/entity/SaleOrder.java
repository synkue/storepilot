package com.storepilot.modules.sales.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("sale_order")
public class SaleOrder {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long warehouseId;
    private String orderNo;
    private Long cashierId;
    private String cashierName;
    private Long shiftId;
    private Long memberId;
    private String memberName;
    private String memberPhone;
    private String status;
    private BigDecimal totalQty;
    private BigDecimal totalAmount;
    private BigDecimal discountAmount;
    private BigDecimal couponAmount;
    private BigDecimal pointsAmount;
    private BigDecimal payableAmount;
    private BigDecimal receivedAmount;
    private BigDecimal changeAmount;
    private BigDecimal refundedAmount;
    private Integer pointsEarned;
    private Integer pointsUsed;
    private String pricingDetail;
    private LocalDate bizDate;
    private String remark;
    private String clientRequestId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
