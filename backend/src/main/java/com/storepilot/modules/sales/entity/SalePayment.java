package com.storepilot.modules.sales.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("sale_payment")
public class SalePayment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long orderId;
    private String method;
    private String methodName;
    private BigDecimal amount;
    private BigDecimal tenderedAmount;
    private BigDecimal changeAmount;
    private String status;
    private BigDecimal refundedAmount;
    private String channelMode;
    private String transactionNo;
    private LocalDateTime paidAt;
    private LocalDateTime createdAt;
}
