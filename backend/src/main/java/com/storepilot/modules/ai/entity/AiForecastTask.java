package com.storepilot.modules.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ai_forecast_task")
public class AiForecastTask {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long skuId;
    private Integer horizonDays;
    private String status;
    private String algorithm;
    private Integer dataDays;
    private BigDecimal mae;
    private BigDecimal mape;
    private String result;
    private String params;
    private String error;
    private Integer retryCount;
    private Long createdBy;
    private String createdByName;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
