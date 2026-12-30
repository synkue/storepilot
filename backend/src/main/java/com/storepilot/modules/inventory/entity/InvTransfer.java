package com.storepilot.modules.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("inv_transfer")
public class InvTransfer {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String transferNo;
    private Long fromStoreId;
    private Long fromWarehouseId;
    private Long toStoreId;
    private Long toWarehouseId;
    private String status;
    private BigDecimal totalQty;
    private BigDecimal totalAmount;
    private String remark;
    private Long createdBy;
    private String createdByName;
    private Long approvedBy;
    private String approvedByName;
    private LocalDateTime approvedAt;
    private String rejectReason;
    private LocalDateTime shippedAt;
    private LocalDateTime completedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
