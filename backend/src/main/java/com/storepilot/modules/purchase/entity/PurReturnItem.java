package com.storepilot.modules.purchase.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("pur_return_item")
public class PurReturnItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long returnId;
    private Long skuId;
    private String skuCode;
    private String skuName;
    private BigDecimal qty;
    private BigDecimal unitCost;
    private BigDecimal amount;
}
