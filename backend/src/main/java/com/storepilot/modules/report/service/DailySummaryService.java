package com.storepilot.modules.report.service;

import com.storepilot.common.util.NumUtil;
import com.storepilot.modules.finance.entity.FinDailySummary;
import com.storepilot.modules.finance.mapper.FinDailySummaryMapper;
import com.storepilot.modules.report.entity.RptSalesDaily;
import com.storepilot.modules.report.mapper.RptSalesDailyMapper;
import com.storepilot.modules.sales.entity.SaleOrder;
import com.storepilot.modules.sales.mapper.SaleOrderItemMapper;
import com.storepilot.modules.sales.mapper.SaleOrderMapper;
import com.storepilot.modules.sales.mapper.SalePaymentMapper;
import com.storepilot.modules.sales.mapper.SaleRefundMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 日结汇总重建：从销售订单 / 退款 / 支付原始单据重新计算 fin_daily_summary 与 rpt_sales_daily，
 * 使用 UPSERT 保证同日并发结算不会因唯一键冲突失败。
 * 口径：订单按 biz_date 归属；退款按退款发生日期冲减收入与成本（未回库的退货成本不回冲）。
 */
@Service
@RequiredArgsConstructor
public class DailySummaryService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final SaleOrderMapper orderMapper;
    private final SaleOrderItemMapper orderItemMapper;
    private final SalePaymentMapper paymentMapper;
    private final SaleRefundMapper refundMapper;
    private final FinDailySummaryMapper finMapper;
    private final RptSalesDailyMapper rptMapper;

    @Transactional(rollbackFor = Exception.class)
    public void rebuild(Long tenantId, Long storeId, LocalDate date) {
        List<SaleOrder> orders = orderMapper.selectByBizDate(tenantId, storeId, date);
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = start.plusDays(1);

        int orderCount = orders.size();
        BigDecimal totalQty = ZERO, totalAmount = ZERO, discount = ZERO, coupon = ZERO, points = ZERO, payable = ZERO, received = ZERO;
        Set<Long> memberIds = new HashSet<>();
        for (SaleOrder o : orders) {
            totalQty = totalQty.add(NumUtil.nz(o.getTotalQty()));
            totalAmount = totalAmount.add(NumUtil.nz(o.getTotalAmount()));
            discount = discount.add(NumUtil.nz(o.getDiscountAmount()));
            coupon = coupon.add(NumUtil.nz(o.getCouponAmount()));
            points = points.add(NumUtil.nz(o.getPointsAmount()));
            payable = payable.add(NumUtil.nz(o.getPayableAmount()));
            received = received.add(NumUtil.nz(o.getReceivedAmount()));
            if (o.getMemberId() != null) memberIds.add(o.getMemberId());
        }
        long refundCount = refundMapper.countInRange(tenantId, storeId, start, end);
        BigDecimal refundAmount = NumUtil.money(refundMapper.sumAmount(tenantId, storeId, start, end));
        BigDecimal refundCost = NumUtil.money(refundMapper.sumCost(tenantId, storeId, start, end));
        BigDecimal orderCost = NumUtil.money(orderItemMapper.sumCostByBizDate(tenantId, storeId, date));
        BigDecimal costAmount = NumUtil.money(orderCost.subtract(refundCost));
        BigDecimal payableM = NumUtil.money(payable);
        BigDecimal receivedM = NumUtil.money(received);
        BigDecimal grossProfit = NumUtil.money(payableM.subtract(refundAmount).subtract(costAmount));
        BigDecimal cash = NumUtil.money(paymentMapper.sumByBizDateAndMethod(tenantId, storeId, date, "cash"));
        BigDecimal digital = NumUtil.money(receivedM.subtract(cash));

        FinDailySummary f = new FinDailySummary();
        f.setTenantId(tenantId);
        f.setStoreId(storeId);
        f.setBizDate(date);
        f.setOrderCount(orderCount);
        f.setRefundCount((int) refundCount);
        f.setTotalQty(NumUtil.qty(totalQty));
        f.setTotalAmount(NumUtil.money(totalAmount));
        f.setDiscountAmount(NumUtil.money(discount));
        f.setCouponAmount(NumUtil.money(coupon));
        f.setPointsAmount(NumUtil.money(points));
        f.setPayableAmount(payableM);
        f.setReceivedAmount(receivedM);
        f.setRefundAmount(refundAmount);
        f.setCostAmount(costAmount);
        f.setGrossProfit(grossProfit);
        f.setCashAmount(cash);
        f.setDigitalAmount(digital);
        f.setMemberCount(memberIds.size());
        finMapper.upsert(f);

        RptSalesDaily r = new RptSalesDaily();
        r.setTenantId(tenantId);
        r.setStoreId(storeId);
        r.setBizDate(date);
        r.setOrderCount(orderCount);
        r.setRefundCount((int) refundCount);
        r.setTotalQty(NumUtil.qty(totalQty));
        r.setTotalAmount(NumUtil.money(totalAmount));
        r.setDiscountAmount(NumUtil.money(discount));
        r.setCouponAmount(NumUtil.money(coupon));
        r.setPointsAmount(NumUtil.money(points));
        r.setPayableAmount(payableM);
        r.setReceivedAmount(receivedM);
        r.setRefundAmount(refundAmount);
        r.setCostAmount(costAmount);
        r.setGrossProfit(grossProfit);
        rptMapper.upsert(r);
    }
}
