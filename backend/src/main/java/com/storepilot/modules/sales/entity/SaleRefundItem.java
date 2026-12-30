package com.storepilot.modules.sales.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("sale_refund_item")
public class SaleRefundItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long refundId;
    private Long orderItemId;
    private Long skuId;
    private String skuCode;
    private String skuName;
    private BigDecimal qty;
    private BigDecimal amount;
    private BigDecimal costAmount;
    private Boolean restock;
}
