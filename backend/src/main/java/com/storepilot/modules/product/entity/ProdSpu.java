package com.storepilot.modules.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("prod_spu")
public class ProdSpu {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String code;
    private String name;
    private Long categoryId;
    private Long brandId;
    private String unit;
    private String auxUnit;
    private BigDecimal unitRatio;
    private String description;
    private String images;
    private BigDecimal taxRate;
    private Boolean isWeighed;
    private String status;
    private String tags;
    private Long createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime deletedAt;
}
