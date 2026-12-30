package com.storepilot.modules.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ai_recommendation")
public class AiRecommendation {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long skuId;
    private String type;
    private String title;
    private BigDecimal suggestQty;
    private BigDecimal currentQty;
    private BigDecimal avgDailySales;
    private BigDecimal daysOfSupply;
    private BigDecimal stockAmount;
    private String reason;
    private BigDecimal confidence;
    private BigDecimal score;
    private String status;
    private String meta;
    private String batchNo;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
