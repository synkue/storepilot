package com.storepilot.modules.purchase.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("pur_receipt_item")
public class PurReceiptItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long receiptId;
    private Long orderItemId;
    private Long skuId;
    private String skuCode;
    private String skuName;
    private BigDecimal qty;
    private BigDecimal unitCost;
    private BigDecimal amount;
}
