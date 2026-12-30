package com.storepilot.modules.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("inv_stocktake_item")
public class InvStocktakeItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long stocktakeId;
    private Long skuId;
    private String skuCode;
    private String skuName;
    private String unit;
    private BigDecimal systemQty;
    private BigDecimal actualQty;
    private BigDecimal diffQty;
    private BigDecimal avgCost;
    private BigDecimal diffAmount;
    private String remark;
    private LocalDateTime createdAt;
}
