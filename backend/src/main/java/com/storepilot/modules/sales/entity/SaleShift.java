package com.storepilot.modules.sales.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("sale_shift")
public class SaleShift {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long storeId;
    private String shiftNo;
    private Long cashierId;
    private String cashierName;
    private String status;
    private BigDecimal openingCash;
    private LocalDateTime startedAt;
    private LocalDateTime endedAt;
    private Integer orderCount;
    private BigDecimal salesAmount;
    private BigDecimal refundAmount;
    private Integer refundCount;
    private BigDecimal cashSales;
    private BigDecimal cashRefund;
    private BigDecimal expectedCash;
    private BigDecimal actualCash;
    private BigDecimal cashDiff;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
