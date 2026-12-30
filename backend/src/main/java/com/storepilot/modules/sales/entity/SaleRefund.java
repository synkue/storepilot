package com.storepilot.modules.sales.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("sale_refund")
public class SaleRefund {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long orderId;
    private String refundNo;
    private String type;
    private BigDecimal amount;
    private BigDecimal costAmount;
    private String reason;
    private Boolean restock;
    private String status;
    private Long operatorId;
    private String operatorName;
    private String clientRequestId;
    private LocalDateTime createdAt;
}
