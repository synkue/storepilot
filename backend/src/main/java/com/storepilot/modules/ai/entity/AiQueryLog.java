package com.storepilot.modules.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ai_query_log")
public class AiQueryLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long userId;
    private String userName;
    private String question;
    private String intent;
    private String params;
    private String answer;
    private String dataSources;
    private String mode;
    private String model;
    private Integer promptTokens;
    private Integer completionTokens;
    private BigDecimal cost;
    private Integer latencyMs;
    private String status;
    private String error;
    private LocalDateTime createdAt;
}
