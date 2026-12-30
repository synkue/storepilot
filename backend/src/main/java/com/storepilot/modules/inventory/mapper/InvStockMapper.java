package com.storepilot.modules.inventory.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.inventory.entity.InvStock;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

@Mapper
public interface InvStockMapper extends BaseMapper<InvStock> {

    @Insert("""
            INSERT INTO inv_stock (tenant_id, store_id, warehouse_id, sku_id, qty, locked_qty, avg_cost, total_cost)
            VALUES (#{tenantId}, #{storeId}, #{warehouseId}, #{skuId}, 0, 0, 0, 0)
            ON CONFLICT (tenant_id, warehouse_id, sku_id) DO NOTHING
            """)
    int insertIfAbsent(@Param("tenantId") Long tenantId, @Param("storeId") Long storeId,
                       @Param("warehouseId") Long warehouseId, @Param("skuId") Long skuId);

    /** 行级锁读取库存记录，所有库存增减必须在事务中通过此方法加锁后计算 */
    @Select("SELECT * FROM inv_stock WHERE tenant_id = #{tenantId} AND warehouse_id = #{warehouseId} AND sku_id = #{skuId} FOR UPDATE")
    InvStock selectForUpdate(@Param("tenantId") Long tenantId, @Param("warehouseId") Long warehouseId, @Param("skuId") Long skuId);

    @Select("SELECT COALESCE(SUM(qty), 0) FROM inv_stock WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND sku_id = #{skuId}")
    BigDecimal sumQtyByStoreSku(@Param("tenantId") Long tenantId, @Param("storeId") Long storeId, @Param("skuId") Long skuId);
}
