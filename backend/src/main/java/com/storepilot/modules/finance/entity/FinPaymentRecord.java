package com.storepilot.modules.finance.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("fin_payment_record")
public class FinPaymentRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long storeId;
    private String bizNo;
    private String bizType;
    private String method;
    private String methodName;
    private String direction;
    private BigDecimal amount;
    private Long operatorId;
    private String operatorName;
    private String remark;
    private LocalDateTime occurredAt;
    private LocalDateTime createdAt;
}
