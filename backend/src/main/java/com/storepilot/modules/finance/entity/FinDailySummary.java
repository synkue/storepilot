package com.storepilot.modules.finance.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("fin_daily_summary")
public class FinDailySummary {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long storeId;
    private LocalDate bizDate;
    private Integer orderCount;
    private Integer refundCount;
    private BigDecimal totalQty;
    private BigDecimal totalAmount;
    private BigDecimal discountAmount;
    private BigDecimal couponAmount;
    private BigDecimal pointsAmount;
    private BigDecimal payableAmount;
    private BigDecimal receivedAmount;
    private BigDecimal refundAmount;
    private BigDecimal costAmount;
    private BigDecimal grossProfit;
    private BigDecimal cashAmount;
    private BigDecimal digitalAmount;
    private Integer memberCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
