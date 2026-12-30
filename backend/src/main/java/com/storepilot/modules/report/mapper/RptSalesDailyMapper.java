package com.storepilot.modules.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.report.entity.RptSalesDaily;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RptSalesDailyMapper extends BaseMapper<RptSalesDaily> {

    @Insert("""
            INSERT INTO rpt_sales_daily (tenant_id, store_id, biz_date, order_count, refund_count, total_qty, total_amount,
              discount_amount, coupon_amount, points_amount, payable_amount, received_amount, refund_amount, cost_amount, gross_profit)
            VALUES (#{s.tenantId}, #{s.storeId}, #{s.bizDate}, #{s.orderCount}, #{s.refundCount}, #{s.totalQty}, #{s.totalAmount},
              #{s.discountAmount}, #{s.couponAmount}, #{s.pointsAmount}, #{s.payableAmount}, #{s.receivedAmount}, #{s.refundAmount},
              #{s.costAmount}, #{s.grossProfit})
            ON CONFLICT (tenant_id, store_id, biz_date) DO UPDATE SET
              order_count = EXCLUDED.order_count, refund_count = EXCLUDED.refund_count, total_qty = EXCLUDED.total_qty,
              total_amount = EXCLUDED.total_amount, discount_amount = EXCLUDED.discount_amount, coupon_amount = EXCLUDED.coupon_amount,
              points_amount = EXCLUDED.points_amount, payable_amount = EXCLUDED.payable_amount, received_amount = EXCLUDED.received_amount,
              refund_amount = EXCLUDED.refund_amount, cost_amount = EXCLUDED.cost_amount, gross_profit = EXCLUDED.gross_profit,
              updated_at = now()
            """)
    int upsert(@Param("s") RptSalesDaily s);
}
