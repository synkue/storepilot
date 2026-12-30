package com.storepilot.modules.sales.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("sale_order_item")
public class SaleOrderItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long orderId;
    private Long skuId;
    private String skuCode;
    private String skuName;
    private String unit;
    private String barcode;
    private BigDecimal qty;
    private BigDecimal listPrice;
    private BigDecimal listAmount;
    private BigDecimal salePrice;
    private BigDecimal discountAmount;
    private BigDecimal couponAmount;
    private BigDecimal payableAmount;
    private BigDecimal unitCost;
    private BigDecimal costAmount;
    private BigDecimal refundedQty;
    private BigDecimal refundedAmount;
    private String promotionSnapshot;
    private LocalDateTime createdAt;
}
