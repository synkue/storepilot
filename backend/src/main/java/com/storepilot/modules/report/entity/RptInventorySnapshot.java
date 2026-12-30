package com.storepilot.modules.report.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("rpt_inventory_snapshot")
public class RptInventorySnapshot {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long storeId;
    private LocalDate snapshotDate;
    private Integer skuCount;
    private BigDecimal totalQty;
    private BigDecimal totalCost;
    private LocalDateTime createdAt;
}
