package com.storepilot.modules.report.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("rpt_sales_daily")
public class RptSalesDaily {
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
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
