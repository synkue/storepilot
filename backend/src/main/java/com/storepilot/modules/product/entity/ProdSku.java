package com.storepilot.modules.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("prod_sku")
public class ProdSku {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long spuId;
    private String code;
    private String name;
    private String specs;
    private String primaryBarcode;
    private BigDecimal salePrice;
    private BigDecimal purchasePrice;
    private BigDecimal memberPrice;
    private String unit;
    private Boolean isWeighed;
    private Long defaultSupplierId;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime deletedAt;
}
