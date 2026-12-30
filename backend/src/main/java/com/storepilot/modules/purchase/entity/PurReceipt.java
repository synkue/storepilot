package com.storepilot.modules.purchase.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("pur_receipt")
public class PurReceipt {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long warehouseId;
    private Long orderId;
    private String receiptNo;
    private Long receivedBy;
    private String receivedByName;
    private LocalDateTime receivedAt;
    private BigDecimal totalQty;
    private BigDecimal totalAmount;
    private String remark;
    private String idempotencyKey;
    private LocalDateTime createdAt;
}
