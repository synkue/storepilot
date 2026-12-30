package com.storepilot.modules.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("inv_transfer_item")
public class InvTransferItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long transferId;
    private Long skuId;
    private String skuCode;
    private String skuName;
    private String unit;
    private BigDecimal qty;
    private BigDecimal avgCost;
    private BigDecimal amount;
    private LocalDateTime createdAt;
}
