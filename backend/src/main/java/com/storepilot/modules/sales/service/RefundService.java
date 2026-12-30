package com.storepilot.modules.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.common.security.StoreScopeService;
import com.storepilot.common.util.NumUtil;
import com.storepilot.common.util.OrderNoGenerator;
import com.storepilot.modules.finance.entity.FinPaymentRecord;
import com.storepilot.modules.finance.mapper.FinPaymentRecordMapper;
import com.storepilot.modules.inventory.service.StockService;
import com.storepilot.modules.member.entity.MbrBalanceLog;
import com.storepilot.modules.member.entity.MbrMember;
import com.storepilot.modules.member.entity.MbrPointsLog;
import com.storepilot.modules.member.mapper.MbrBalanceLogMapper;
import com.storepilot.modules.member.mapper.MbrMemberMapper;
import com.storepilot.modules.member.mapper.MbrPointsLogMapper;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.entity.OrgWarehouse;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.product.entity.ProdSku;
import com.storepilot.modules.product.mapper.ProdSkuMapper;
import com.storepilot.modules.report.service.DailySummaryService;
import com.storepilot.modules.sales.dto.SalesDtos.*;
import com.storepilot.modules.sales.entity.*;
import com.storepilot.modules.sales.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RefundService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final SaleOrderMapper orderMapper;
    private final SaleOrderItemMapper orderItemMapper;
    private final SalePaymentMapper paymentMapper;
    private final SaleRefundMapper refundMapper;
    private final SaleRefundItemMapper refundItemMapper;
    private final SaleRefundPaymentMapper refundPaymentMapper;
    private final FinPaymentRecordMapper paymentRecordMapper;
    private final MbrMemberMapper memberMapper;
    private final MbrPointsLogMapper pointsLogMapper;
    private final MbrBalanceLogMapper balanceLogMapper;
    private final OrgStoreMapper storeMapper;
    private final ProdSkuMapper skuMapper;
    private final StockService stockService;
    private final DailySummaryService dailySummaryService;
    private final SaleService saleService;
    private final StoreScopeService storeScope;

    private record RefundLine(SaleOrderItem item, BigDecimal qty, BigDecimal amount, BigDecimal costAmount) {}

    @Transactional(rollbackFor = Exception.class)
    public RefundVO refund(RefundReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();

        if (req.clientRequestId() != null && !req.clientRequestId().isBlank()) {
            SaleRefund exist = refundMapper.selectOne(new LambdaQueryWrapper<SaleRefund>()
                    .eq(SaleRefund::getTenantId, tenantId).eq(SaleRefund::getClientRequestId, req.clientRequestId()).last("LIMIT 1"));
            if (exist != null) return getRefund(exist.getId());
        }

        SaleOrder order = orderMapper.selectForUpdate(req.orderId(), tenantId);
        if (order == null) throw BizException.notFound("订单不存在");
        if (!storeScope.canAccessStore(order.getStoreId())) throw BizException.forbidden("无权操作该门店订单");
        if ("refunded".equals(order.getStatus())) throw BizException.business("订单已全额退款");

        List<SaleOrderItem> items = orderItemMapper.selectList(new LambdaQueryWrapper<SaleOrderItem>()
                .eq(SaleOrderItem::getTenantId, tenantId).eq(SaleOrderItem::getOrderId, order.getId()).orderByAsc(SaleOrderItem::getId));
        Map<Long, SaleOrderItem> itemMap = items.stream().collect(Collectors.toMap(SaleOrderItem::getId, i -> i));

        Map<Long, BigDecimal> reqQty = new LinkedHashMap<>();
        for (RefundItemReq ri : req.items()) {
            if (!itemMap.containsKey(ri.orderItemId())) throw BizException.badRequest("退货商品不属于该订单");
            BigDecimal q = NumUtil.qty(ri.qty());
            if (q.compareTo(ZERO) <= 0) throw BizException.badRequest("退货数量必须大于 0");
            reqQty.merge(ri.orderItemId(), q, BigDecimal::add);
        }
        for (Map.Entry<Long, BigDecimal> e : reqQty.entrySet()) {
            SaleOrderItem it = itemMap.get(e.getKey());
            BigDecimal remainQty = NumUtil.qty(NumUtil.nz(it.getQty()).subtract(NumUtil.nz(it.getRefundedQty())));
            if (e.getValue().compareTo(remainQty) > 0) {
                throw BizException.business("「" + it.getSkuName() + "」退货数量超过可退数量（可退 "
                        + remainQty.stripTrailingZeros().toPlainString() + "）");
            }
        }

        boolean full = true;
        for (SaleOrderItem it : items) {
            BigDecimal remainQty = NumUtil.qty(NumUtil.nz(it.getQty()).subtract(NumUtil.nz(it.getRefundedQty())));
            if (remainQty.compareTo(ZERO) <= 0) continue;
            BigDecimal rq = reqQty.getOrDefault(it.getId(), ZERO);
            if (rq.compareTo(remainQty) != 0) {
                full = false;
                break;
            }
        }

        boolean restock = req.restock() == null || req.restock();
        String refundNo = OrderNoGenerator.next("RF");
        BigDecimal orderRemaining = NumUtil.money(NumUtil.nz(order.getPayableAmount()).subtract(NumUtil.nz(order.getRefundedAmount())));
        BigDecimal totalAmount = ZERO;
        BigDecimal totalCost = ZERO;
        List<RefundLine> lines = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal> e : reqQty.entrySet()) {
            SaleOrderItem it = itemMap.get(e.getKey());
            BigDecimal rq = e.getValue();
            BigDecimal remainQty = NumUtil.qty(NumUtil.nz(it.getQty()).subtract(NumUtil.nz(it.getRefundedQty())));
            BigDecimal itemRemainAmount = NumUtil.money(NumUtil.nz(it.getPayableAmount()).subtract(NumUtil.nz(it.getRefundedAmount())));
            BigDecimal amt;
            if (rq.compareTo(remainQty) == 0) {
                amt = itemRemainAmount;
            } else {
                BigDecimal unitPayable = NumUtil.nz(it.getPayableAmount()).divide(NumUtil.nz(it.getQty()), 6, RoundingMode.HALF_UP);
                amt = NumUtil.min(NumUtil.money(unitPayable.multiply(rq)), itemRemainAmount);
            }
            if (amt.compareTo(ZERO) < 0) amt = ZERO.setScale(2);
            if (totalAmount.add(amt).compareTo(orderRemaining) > 0) {
                amt = NumUtil.money(orderRemaining.subtract(totalAmount));
                if (amt.compareTo(ZERO) < 0) amt = ZERO.setScale(2);
            }
            BigDecimal costAmt = restock ? NumUtil.money(NumUtil.nz(it.getUnitCost()).multiply(rq)) : ZERO.setScale(2);
            lines.add(new RefundLine(it, rq, amt, costAmt));
            totalAmount = totalAmount.add(amt);
            totalCost = totalCost.add(costAmt);
        }
        totalAmount = NumUtil.money(totalAmount);
        totalCost = NumUtil.money(totalCost);

        // 退货入库：按原出库成本入库，冲回销售成本
        if (restock && !lines.isEmpty()) {
            OrgWarehouse wh = saleService.requireStoreWarehouse(tenantId, order.getStoreId());
            for (RefundLine line : lines) {
                ProdSku sku = skuMapper.selectById(line.item().getSkuId());
                if (sku == null) throw BizException.business("商品「" + line.item().getSkuName() + "」已不存在，无法退货入库");
                stockService.applyChange(tenantId, wh, sku, line.qty(), "sale_return", refundNo, line.item().getUnitCost(),
                        user.getUserId(), user.getName(), "销售退货入库");
            }
        }

        SaleRefund refund = new SaleRefund();
        refund.setTenantId(tenantId);
        refund.setStoreId(order.getStoreId());
        refund.setOrderId(order.getId());
        refund.setRefundNo(refundNo);
        refund.setType(full ? "full" : "partial");
        refund.setAmount(totalAmount);
        refund.setCostAmount(totalCost);
        refund.setReason(req.reason());
        refund.setRestock(restock);
        refund.setStatus("completed");
        refund.setOperatorId(user.getUserId());
        refund.setOperatorName(user.getName());
        refund.setClientRequestId(req.clientRequestId() == null || req.clientRequestId().isBlank() ? null : req.clientRequestId());
        refundMapper.insert(refund);

        for (RefundLine line : lines) {
            SaleRefundItem ri = new SaleRefundItem();
            ri.setTenantId(tenantId);
            ri.setRefundId(refund.getId());
            ri.setOrderItemId(line.item().getId());
            ri.setSkuId(line.item().getSkuId());
            ri.setSkuCode(line.item().getSkuCode());
            ri.setSkuName(line.item().getSkuName());
            ri.setQty(line.qty());
            ri.setAmount(line.amount());
            ri.setCostAmount(line.costAmount());
            ri.setRestock(restock);
            refundItemMapper.insert(ri);

            line.item().setRefundedQty(NumUtil.qty(NumUtil.nz(line.item().getRefundedQty()).add(line.qty())));
            line.item().setRefundedAmount(NumUtil.money(NumUtil.nz(line.item().getRefundedAmount()).add(line.amount())));
            orderItemMapper.updateById(line.item());
        }

        // 原路退款：按各支付方式剩余可退金额比例分摊（线下记账；线上渠道退款接口已预留）
        BigDecimal balanceCredit = ZERO;
        if (totalAmount.compareTo(ZERO) > 0) {
            List<SalePayment> pays = paymentMapper.selectList(new LambdaQueryWrapper<SalePayment>()
                    .eq(SalePayment::getTenantId, tenantId).eq(SalePayment::getOrderId, order.getId()).orderByAsc(SalePayment::getId));
            BigDecimal[] weights = pays.stream()
                    .map(p -> NumUtil.max(ZERO, NumUtil.nz(p.getAmount()).subtract(NumUtil.nz(p.getRefundedAmount()))))
                    .toArray(BigDecimal[]::new);
            BigDecimal totalWeight = Arrays.stream(weights).reduce(ZERO, BigDecimal::add);
            if (totalWeight.compareTo(totalAmount) < 0) {
                throw BizException.conflict("订单可退支付金额不足，无法退款，请联系管理员核对支付记录");
            }
            BigDecimal[] shares = NumUtil.allocate(totalAmount, weights);
            for (int i = 0; i < pays.size(); i++) {
                BigDecimal share = shares[i];
                if (share.compareTo(ZERO) <= 0) continue;
                SalePayment pay = pays.get(i);
                BigDecimal payRemain = weights[i];
                if (share.compareTo(payRemain) > 0) share = payRemain;
                if (share.compareTo(ZERO) <= 0) continue;

                SaleRefundPayment rp = new SaleRefundPayment();
                rp.setTenantId(tenantId);
                rp.setRefundId(refund.getId());
                rp.setPaymentId(pay.getId());
                rp.setMethod(pay.getMethod());
                rp.setMethodName(pay.getMethodName());
                rp.setAmount(share);
                refundPaymentMapper.insert(rp);

                BigDecimal newRefunded = NumUtil.money(NumUtil.nz(pay.getRefundedAmount()).add(share));
                pay.setRefundedAmount(newRefunded);
                pay.setStatus(newRefunded.compareTo(NumUtil.nz(pay.getAmount())) >= 0 ? "refunded" : "partially_refunded");
                paymentMapper.updateById(pay);

                FinPaymentRecord rec = new FinPaymentRecord();
                rec.setTenantId(tenantId);
                rec.setStoreId(order.getStoreId());
                rec.setBizNo(refundNo);
                rec.setBizType("refund");
                rec.setMethod(pay.getMethod());
                rec.setMethodName(pay.getMethodName());
                rec.setDirection("out");
                rec.setAmount(share);
                rec.setOperatorId(user.getUserId());
                rec.setOperatorName(user.getName());
                rec.setRemark("订单 " + order.getOrderNo() + " 原路退款（线下记账）");
                rec.setOccurredAt(LocalDateTime.now());
                paymentRecordMapper.insert(rec);

                if ("balance".equals(pay.getMethod())) balanceCredit = balanceCredit.add(share);
            }
        }

        boolean allRefunded = items.stream().allMatch(it -> NumUtil.qty(NumUtil.nz(it.getRefundedQty())).compareTo(NumUtil.qty(it.getQty())) >= 0);
        BigDecimal newRefundedAmount = NumUtil.money(NumUtil.nz(order.getRefundedAmount()).add(totalAmount));
        order.setRefundedAmount(newRefundedAmount);
        order.setStatus(allRefunded ? "refunded" : "partially_refunded");
        orderMapper.updateById(order);

        // 会员权益回滚：退款退回储值余额、按退款比例扣回赠送积分
        if (order.getMemberId() != null) {
            if (balanceCredit.compareTo(ZERO) > 0) {
                MbrMember m = memberMapper.selectForUpdate(order.getMemberId(), tenantId);
                if (m != null) {
                    BigDecimal before = NumUtil.nz(m.getBalance());
                    BigDecimal after = NumUtil.money(before.add(balanceCredit));
                    MbrBalanceLog log = new MbrBalanceLog();
                    log.setTenantId(tenantId);
                    log.setMemberId(m.getId());
                    log.setType("refund");
                    log.setAmount(balanceCredit);
                    log.setBeforeBalance(before);
                    log.setAfterBalance(after);
                    log.setOrderId(order.getId());
                    log.setRemark("订单 " + order.getOrderNo() + " 退款退回储值余额");
                    log.setOperatorId(user.getUserId());
                    log.setOperatorName(user.getName());
                    balanceLogMapper.insert(log);
                    m.setBalance(after);
                    memberMapper.updateById(m);
                }
            }
            int earned = order.getPointsEarned() == null ? 0 : order.getPointsEarned();
            if (earned > 0) {
                BigDecimal orderPayable = NumUtil.nz(order.getPayableAmount());
                int target;
                if (newRefundedAmount.compareTo(orderPayable) >= 0 || orderPayable.signum() <= 0) {
                    target = earned;
                } else {
                    target = newRefundedAmount.multiply(BigDecimal.valueOf(earned)).divide(orderPayable, 0, RoundingMode.DOWN).intValue();
                }
                List<MbrPointsLog> revokedLogs = pointsLogMapper.selectList(new LambdaQueryWrapper<MbrPointsLog>()
                        .eq(MbrPointsLog::getTenantId, tenantId).eq(MbrPointsLog::getOrderId, order.getId())
                        .eq(MbrPointsLog::getType, "revoke"));
                int alreadyRevoked = revokedLogs.stream().mapToInt(l -> -l.getPoints()).sum();
                int delta = target - alreadyRevoked;
                if (delta > 0) {
                    MbrMember m = memberMapper.selectForUpdate(order.getMemberId(), tenantId);
                    if (m != null) {
                        int before = m.getPoints() == null ? 0 : m.getPoints();
                        int after = before - delta;
                        MbrPointsLog log = new MbrPointsLog();
                        log.setTenantId(tenantId);
                        log.setMemberId(m.getId());
                        log.setType("revoke");
                        log.setPoints(-delta);
                        log.setBeforePoints(before);
                        log.setAfterPoints(after);
                        log.setOrderId(order.getId());
                        log.setRefundId(refund.getId());
                        log.setRemark("订单 " + order.getOrderNo() + " 退款扣回赠送积分");
                        log.setOperatorId(user.getUserId());
                        log.setOperatorName(user.getName());
                        pointsLogMapper.insert(log);
                        m.setPoints(after);
                        memberMapper.updateById(m);
                    }
                }
            }
        }

        dailySummaryService.rebuild(tenantId, order.getStoreId(), LocalDate.now());
        return getRefund(refund.getId());
    }

    public RefundVO getRefund(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        SaleRefund r = refundMapper.selectById(id);
        if (r == null || !tenantId.equals(r.getTenantId())) throw BizException.notFound("退款单不存在");
        if (!storeScope.canAccessStore(r.getStoreId())) throw BizException.forbidden("无权访问该门店退款单");
        List<SaleRefundItem> items = refundItemMapper.selectList(new LambdaQueryWrapper<SaleRefundItem>()
                .eq(SaleRefundItem::getTenantId, tenantId).eq(SaleRefundItem::getRefundId, id).orderByAsc(SaleRefundItem::getId));
        List<SaleRefundPayment> payments = refundPaymentMapper.selectList(new LambdaQueryWrapper<SaleRefundPayment>()
                .eq(SaleRefundPayment::getTenantId, tenantId).eq(SaleRefundPayment::getRefundId, id).orderByAsc(SaleRefundPayment::getId));
        SaleOrder order = orderMapper.selectById(r.getOrderId());
        OrderVO orderVO = order == null ? null : saleService.getOrder(order.getId());
        return toVO(r, items, payments, orderVO);
    }

    public PageResult<RefundVO> listRefunds(Long storeId, String keyword, LocalDate startDate, LocalDate endDate, Long orderId, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<SaleRefund> w = new LambdaQueryWrapper<>();
        w.eq(SaleRefund::getTenantId, tenantId);
        if (storeId != null) {
            w.eq(SaleRefund::getStoreId, storeScope.requireStore(storeId));
        } else {
            List<Long> ids = storeScope.accessibleStoreIds();
            if (ids.isEmpty()) return new PageResult<>(List.of(), 0, pq.safePage(), pq.safePageSize());
            w.in(SaleRefund::getStoreId, ids);
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            w.and(q -> q.like(SaleRefund::getRefundNo, kw).or().like(SaleRefund::getReason, kw).or().like(SaleRefund::getOperatorName, kw));
        }
        if (orderId != null) w.eq(SaleRefund::getOrderId, orderId);
        if (startDate != null) w.ge(SaleRefund::getCreatedAt, startDate.atStartOfDay());
        if (endDate != null) w.lt(SaleRefund::getCreatedAt, endDate.plusDays(1).atStartOfDay());
        w.orderByDesc(SaleRefund::getId);
        Page<SaleRefund> page = refundMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), w);
        if (page.getRecords().isEmpty()) return new PageResult<>(List.of(), page.getTotal(), page.getCurrent(), page.getSize());
        Set<Long> orderIds = page.getRecords().stream().map(SaleRefund::getOrderId).collect(Collectors.toSet());
        Map<Long, SaleOrder> orderMap = orderMapper.selectBatchIds(orderIds).stream().collect(Collectors.toMap(SaleOrder::getId, o -> o));
        Set<Long> storeIds = page.getRecords().stream().map(SaleRefund::getStoreId).collect(Collectors.toSet());
        Map<Long, String> storeNames = storeMapper.selectBatchIds(storeIds).stream().collect(Collectors.toMap(OrgStore::getId, OrgStore::getName));
        List<RefundVO> items = page.getRecords().stream().map(r -> {
            SaleOrder o = orderMap.get(r.getOrderId());
            return baseVO(r, storeNames.get(r.getStoreId()), o == null ? null : o.getOrderNo(), null, null);
        }).toList();
        return new PageResult<>(items, page.getTotal(), page.getCurrent(), page.getSize());
    }

    private RefundVO toVO(SaleRefund r, List<SaleRefundItem> items, List<SaleRefundPayment> payments, OrderVO order) {
        OrgStore store = storeMapper.selectById(r.getStoreId());
        return baseVO(r, store == null ? null : store.getName(), order == null ? null : order.orderNo(), items, payments, order);
    }

    private RefundVO baseVO(SaleRefund r, String storeName, String orderNo, List<SaleRefundItem> items, List<SaleRefundPayment> payments) {
        return baseVO(r, storeName, orderNo, items, payments, null);
    }

    private RefundVO baseVO(SaleRefund r, String storeName, String orderNo, List<SaleRefundItem> items,
                            List<SaleRefundPayment> payments, OrderVO order) {
        List<RefundItemVO> itemVOs = items == null ? null : items.stream().map(i -> new RefundItemVO(i.getId(), i.getOrderItemId(),
                i.getSkuId(), i.getSkuCode(), i.getSkuName(), i.getQty(), i.getAmount(), i.getCostAmount(), i.getRestock())).toList();
        List<RefundPaymentVO> payVOs = payments == null ? null : payments.stream().map(p -> new RefundPaymentVO(p.getId(),
                p.getPaymentId(), p.getMethod(), p.getMethodName(), p.getAmount())).toList();
        return new RefundVO(r.getId(), r.getOrderId(), orderNo, r.getStoreId(), storeName, r.getRefundNo(), r.getType(), r.getAmount(),
                r.getCostAmount(), r.getReason(), r.getRestock(), r.getStatus(), r.getOperatorId(), r.getOperatorName(),
                r.getCreatedAt(), itemVOs, payVOs, order);
    }
}
