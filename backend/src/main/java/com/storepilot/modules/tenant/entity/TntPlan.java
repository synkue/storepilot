package com.storepilot.modules.tenant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("tnt_plan")
public class TntPlan {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    private String description;
    private BigDecimal priceMonthly;
    private BigDecimal priceYearly;
    private Integer trialDays;
    private Integer maxStores;
    private Integer maxUsers;
    private String features;
    private Boolean isActive;
    private Integer sort;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
