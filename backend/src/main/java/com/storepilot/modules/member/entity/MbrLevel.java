package com.storepilot.modules.member.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("mbr_level")
public class MbrLevel {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String name;
    private Integer minPoints;
    private BigDecimal discount;
    private BigDecimal pointsRate;
    private Boolean isDefault;
    private Integer sort;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
