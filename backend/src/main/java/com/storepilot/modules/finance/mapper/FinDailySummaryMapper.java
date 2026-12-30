package com.storepilot.modules.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.finance.entity.FinDailySummary;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FinDailySummaryMapper extends BaseMapper<FinDailySummary> {

    @Insert("""
            INSERT INTO fin_daily_summary (tenant_id, store_id, biz_date, order_count, refund_count, total_qty, total_amount,
              discount_amount, coupon_amount, points_amount, payable_amount, received_amount, refund_amount, cost_amount,
              gross_profit, cash_amount, digital_amount, member_count)
            VALUES (#{s.tenantId}, #{s.storeId}, #{s.bizDate}, #{s.orderCount}, #{s.refundCount}, #{s.totalQty}, #{s.totalAmount},
              #{s.discountAmount}, #{s.couponAmount}, #{s.pointsAmount}, #{s.payableAmount}, #{s.receivedAmount}, #{s.refundAmount},
              #{s.costAmount}, #{s.grossProfit}, #{s.cashAmount}, #{s.digitalAmount}, #{s.memberCount})
            ON CONFLICT (tenant_id, store_id, biz_date) DO UPDATE SET
              order_count = EXCLUDED.order_count, refund_count = EXCLUDED.refund_count, total_qty = EXCLUDED.total_qty,
              total_amount = EXCLUDED.total_amount, discount_amount = EXCLUDED.discount_amount, coupon_amount = EXCLUDED.coupon_amount,
              points_amount = EXCLUDED.points_amount, payable_amount = EXCLUDED.payable_amount, received_amount = EXCLUDED.received_amount,
              refund_amount = EXCLUDED.refund_amount, cost_amount = EXCLUDED.cost_amount, gross_profit = EXCLUDED.gross_profit,
              cash_amount = EXCLUDED.cash_amount, digital_amount = EXCLUDED.digital_amount, member_count = EXCLUDED.member_count,
              updated_at = now()
            """)
    int upsert(@Param("s") FinDailySummary s);
}
