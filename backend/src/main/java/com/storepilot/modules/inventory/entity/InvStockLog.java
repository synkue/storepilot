package com.storepilot.modules.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("inv_stock_log")
public class InvStockLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long warehouseId;
    private Long skuId;
    private String bizType;
    private String orderNo;
    private BigDecimal qtyBefore;
    private BigDecimal changeQty;
    private BigDecimal qtyAfter;
    private BigDecimal unitCost;
    private BigDecimal amount;
    private Long operatorId;
    private String operatorName;
    private String remark;
    private LocalDateTime createdAt;
}
