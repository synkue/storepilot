package com.storepilot.modules.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("prod_barcode")
public class ProdBarcode {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long skuId;
    private String barcode;
    private String type;
    private Boolean isPrimary;
    private LocalDateTime createdAt;
}
