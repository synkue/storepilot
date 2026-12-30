package com.storepilot.modules.purchase.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("pur_order_item")
public class PurOrderItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long orderId;
    private Long skuId;
    private String skuCode;
    private String skuName;
    private String unit;
    private BigDecimal qty;
    private BigDecimal receivedQty;
    private BigDecimal unitCost;
    private BigDecimal amount;
    private String remark;
    private LocalDateTime createdAt;
}
