package com.storepilot.modules.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.common.security.StoreScopeService;
import com.storepilot.common.util.JsonUtil;
import com.storepilot.common.util.NumUtil;
import com.storepilot.common.util.OrderNoGenerator;
import com.storepilot.modules.finance.entity.FinPaymentRecord;
import com.storepilot.modules.finance.mapper.FinPaymentRecordMapper;
import com.storepilot.modules.inventory.service.StockService;
import com.storepilot.modules.inventory.service.StockService.StockChangeResult;
import com.storepilot.modules.marketing.entity.MktCoupon;
import com.storepilot.modules.marketing.mapper.MktCouponGrantMapper;
import com.storepilot.modules.marketing.mapper.MktCouponMapper;
import com.storepilot.modules.member.entity.MbrBalanceLog;
import com.storepilot.modules.member.entity.MbrLevel;
import com.storepilot.modules.member.entity.MbrMember;
import com.storepilot.modules.member.entity.MbrPointsLog;
import com.storepilot.modules.member.mapper.MbrBalanceLogMapper;
import com.storepilot.modules.member.mapper.MbrLevelMapper;
import com.storepilot.modules.member.mapper.MbrMemberMapper;
import com.storepilot.modules.member.mapper.MbrPointsLogMapper;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.entity.OrgWarehouse;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.org.mapper.OrgWarehouseMapper;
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
public class SaleService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final SaleOrderMapper orderMapper;
    private final SaleOrderItemMapper orderItemMapper;
    private final SalePaymentMapper paymentMapper;
    private final SaleHoldMapper holdMapper;
    private final SaleShiftMapper shiftMapper;
    private final FinPaymentRecordMapper paymentRecordMapper;
    private final OrgStoreMapper storeMapper;
    private final OrgWarehouseMapper warehouseMapper;
    private final ProdSkuMapper skuMapper;
    private final MbrMemberMapper memberMapper;
    private final MbrLevelMapper levelMapper;
    private final MbrPointsLogMapper pointsLogMapper;
    private final MbrBalanceLogMapper balanceLogMapper;
    private final MktCouponMapper couponMapper;
    private final MktCouponGrantMapper grantMapper;
    private final PricingService pricingService;
    private final StockService stockService;
    private final ShiftService shiftService;
    private final DailySummaryService dailySummaryService;
    private final StoreScopeService storeScope;

    // ==================== 预览 / 结算 ====================

    public PricePreviewVO preview(PricePreviewReq req) {
        Long tenantId = AuthContext.requireTenantId();
        storeScope.requireStore(req.storeId());
        List<PricingService.LineInput> lines = req.items().stream().map(i -> new PricingService.LineInput(i.skuId(), i.qty())).toList();
        PricingService.PricedCart cart = pricingService.price(tenantId, req.memberId(), lines, req.couponCode(),
                req.pointsToUse(), req.manualDiscount(), false);
        return pricingService.toPreviewVO(cart);
    }

    @Transactional(rollbackFor = Exception.class)
    public OrderVO checkout(CheckoutReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        Long storeId = storeScope.requireStore(req.storeId());

        // 幂等：相同 clientRequestId 直接返回已生成订单
        if (req.clientRequestId() != null && !req.clientRequestId().isBlank()) {
            SaleOrder exist = orderMapper.selectOne(new LambdaQueryWrapper<SaleOrder>()
                    .eq(SaleOrder::getTenantId, tenantId).eq(SaleOrder::getClientRequestId, req.clientRequestId()).last("LIMIT 1"));
            if (exist != null) return getOrder(exist.getId());
        }

        OrgStore store = requireActiveStore(tenantId, storeId);
        OrgWarehouse wh = requireStoreWarehouse(tenantId, storeId);

        List<PricingService.LineInput> lines = req.items().stream().map(i -> new PricingService.LineInput(i.skuId(), i.qty())).toList();
        PricingService.PricedCart cart = pricingService.price(tenantId, req.memberId(), lines, req.couponCode(),
                req.pointsToUse(), req.manualDiscount(), true);

        // 支付校验
        List<PaymentReq> reqPayments = req.payments() == null ? List.of() : req.payments();
        BigDecimal paySum = ZERO;
        BigDecimal cashChange = ZERO;
        BigDecimal balancePay = ZERO;
        record NormPay(String method, BigDecimal amount, BigDecimal tendered, BigDecimal change) {}
        List<NormPay> pays = new ArrayList<>();
        for (PaymentReq p : reqPayments) {
            if (p == null || p.method() == null || !PricingService.PAYMENT_METHOD_NAMES.containsKey(p.method())) {
                throw BizException.badRequest("不支持的支付方式");
            }
            BigDecimal amt = NumUtil.money(p.amount());
            if (amt.compareTo(ZERO) <= 0) throw BizException.badRequest("支付金额必须大于 0");
            BigDecimal tendered = amt;
            BigDecimal change = ZERO;
            if ("cash".equals(p.method())) {
                tendered = p.tenderedAmount() == null ? amt : NumUtil.money(p.tenderedAmount());
                if (tendered.compareTo(amt) < 0) throw BizException.badRequest("现金实收金额不能小于支付金额");
                change = NumUtil.money(tendered.subtract(amt));
                cashChange = cashChange.add(change);
            }
            if ("balance".equals(p.method())) balancePay = balancePay.add(amt);
            paySum = paySum.add(amt);
            pays.add(new NormPay(p.method(), amt, tendered, change));
        }
        if (paySum.compareTo(cart.payableAmount) != 0) {
            throw BizException.business("支付金额合计 " + paySum.toPlainString() + " 元与应收金额 "
                    + cart.payableAmount.toPlainString() + " 元不一致");
        }
        if (balancePay.compareTo(ZERO) > 0 && cart.member == null) {
            throw BizException.business("使用储值余额支付需先选择会员");
        }

        // 锁定会员并复核积分与余额
        MbrMember member = null;
        if (cart.member != null) {
            member = memberMapper.selectForUpdate(cart.member.getId(), tenantId);
            if (member == null || member.getDeletedAt() != null) throw BizException.business("会员不存在");
            if (!"active".equals(member.getStatus())) throw BizException.business("会员已停用");
            if (cart.pointsUsed > 0 && (member.getPoints() == null ? 0 : member.getPoints()) < cart.pointsUsed) {
                throw BizException.conflict("会员积分不足，请刷新后重试");
            }
            if (balancePay.compareTo(NumUtil.nz(member.getBalance())) > 0) {
                throw BizException.business("会员储值余额不足，当前余额 " + NumUtil.money(member.getBalance()).toPlainString() + " 元");
            }
        }

        SaleShift shift = shiftService.ensureOpenShift(tenantId, storeId, user);
        String orderNo = OrderNoGenerator.next("SO");
        LocalDate bizDate = LocalDate.now();
        int pointsEarned = 0;
        if (member != null && cart.level != null && cart.level.getPointsRate() != null) {
            pointsEarned = cart.payableAmount.multiply(cart.level.getPointsRate()).setScale(0, RoundingMode.DOWN).intValue();
            if (pointsEarned < 0) pointsEarned = 0;
        }

        SaleOrder order = new SaleOrder();
        order.setTenantId(tenantId);
        order.setStoreId(storeId);
        order.setWarehouseId(wh.getId());
        order.setOrderNo(orderNo);
        order.setCashierId(user.getUserId());
        order.setCashierName(user.getName());
        order.setShiftId(shift.getId());
        if (member != null) {
            order.setMemberId(member.getId());
            order.setMemberName(member.getName());
            order.setMemberPhone(member.getPhone());
        }
        order.setStatus("paid");
        order.setTotalQty(cart.totalQty);
        order.setTotalAmount(cart.totalAmount);
        order.setDiscountAmount(cart.discountAmount);
        order.setCouponAmount(cart.couponAmount);
        order.setPointsAmount(cart.pointsAmount);
        order.setPayableAmount(cart.payableAmount);
        order.setReceivedAmount(NumUtil.money(paySum));
        order.setChangeAmount(NumUtil.money(cashChange));
        order.setRefundedAmount(NumUtil.money(ZERO));
        order.setPointsEarned(pointsEarned);
        order.setPointsUsed(cart.pointsUsed);
        order.setPricingDetail(buildPricingDetail(cart));
        order.setBizDate(bizDate);
        order.setRemark(req.remark());
        order.setClientRequestId(req.clientRequestId() == null || req.clientRequestId().isBlank() ? null : req.clientRequestId());
        orderMapper.insert(order);

        // 扣减库存（行锁 + 成本结转）并写入订单明细
        for (PricingService.PricedLine line : cart.lines) {
            StockChangeResult cr = stockService.applyChange(tenantId, wh, line.sku, line.qty.negate(), "sale_out",
                    orderNo, null, user.getUserId(), user.getName(), "POS 销售");
            SaleOrderItem it = new SaleOrderItem();
            it.setTenantId(tenantId);
            it.setOrderId(order.getId());
            it.setSkuId(line.sku.getId());
            it.setSkuCode(line.sku.getCode());
            it.setSkuName(line.sku.getName());
            it.setUnit(line.sku.getUnit());
            it.setBarcode(line.sku.getPrimaryBarcode());
            it.setQty(line.qty);
            it.setListPrice(line.listPrice);
            it.setListAmount(line.listAmount);
            it.setSalePrice(line.qty.signum() > 0 ? line.payableAmount.divide(line.qty, 4, RoundingMode.HALF_UP) : ZERO.setScale(4));
            it.setDiscountAmount(line.discountAmount);
            it.setCouponAmount(line.couponAmount);
            it.setPayableAmount(line.payableAmount);
            it.setUnitCost(NumUtil.cost(cr.unitCost()));
            it.setCostAmount(NumUtil.money(cr.costAmount()));
            it.setRefundedQty(NumUtil.qty(ZERO));
            it.setRefundedAmount(NumUtil.money(ZERO));
            Map<String, Object> snap = new LinkedHashMap<>();
            snap.put("applied", line.applied);
            snap.put("listPrice", line.listPrice);
            snap.put("unitCost", NumUtil.cost(cr.unitCost()));
            it.setPromotionSnapshot(JsonUtil.toJson(snap));
            orderItemMapper.insert(it);
        }

        // 支付记录
        for (NormPay p : pays) {
            SalePayment pay = new SalePayment();
            pay.setTenantId(tenantId);
            pay.setOrderId(order.getId());
            pay.setMethod(p.method());
            pay.setMethodName(PricingService.methodName(p.method()));
            pay.setAmount(p.amount());
            pay.setTenderedAmount(p.tendered());
            pay.setChangeAmount(p.change());
            pay.setStatus("success");
            pay.setRefundedAmount(NumUtil.money(ZERO));
            pay.setChannelMode("offline_record");
            pay.setPaidAt(LocalDateTime.now());
            paymentMapper.insert(pay);

            FinPaymentRecord rec = new FinPaymentRecord();
            rec.setTenantId(tenantId);
            rec.setStoreId(storeId);
            rec.setBizNo(orderNo);
            rec.setBizType("sale");
            rec.setMethod(p.method());
            rec.setMethodName(PricingService.methodName(p.method()));
            rec.setDirection("in");
            rec.setAmount(p.amount());
            rec.setOperatorId(user.getUserId());
            rec.setOperatorName(user.getName());
            rec.setRemark("线下记账收款（未接入线上支付渠道）");
            rec.setOccurredAt(LocalDateTime.now());
            paymentRecordMapper.insert(rec);
        }

        // 优惠券核销
        if (cart.grant != null) {
            int updated = grantMapper.markUsed(cart.grant.getId(), tenantId, order.getId());
            if (updated != 1) throw BizException.conflict("优惠券已被使用或已失效，请重新选择");
            couponMapper.incrementUsed(cart.coupon.getId(), tenantId);
        }

        // 会员积分 / 余额 / 累计消费
        if (member != null) {
            int beforePoints = member.getPoints() == null ? 0 : member.getPoints();
            int afterPoints = beforePoints;
            if (cart.pointsUsed > 0) {
                afterPoints -= cart.pointsUsed;
                MbrPointsLog log = new MbrPointsLog();
                log.setTenantId(tenantId);
                log.setMemberId(member.getId());
                log.setType("redeem");
                log.setPoints(-cart.pointsUsed);
                log.setBeforePoints(beforePoints);
                log.setAfterPoints(afterPoints);
                log.setOrderId(order.getId());
                log.setRemark("订单 " + orderNo + " 积分抵扣");
                log.setOperatorId(user.getUserId());
                log.setOperatorName(user.getName());
                pointsLogMapper.insert(log);
            }
            if (pointsEarned > 0) {
                int before = afterPoints;
                afterPoints += pointsEarned;
                MbrPointsLog log = new MbrPointsLog();
                log.setTenantId(tenantId);
                log.setMemberId(member.getId());
                log.setType("earn");
                log.setPoints(pointsEarned);
                log.setBeforePoints(before);
                log.setAfterPoints(afterPoints);
                log.setOrderId(order.getId());
                log.setRemark("订单 " + orderNo + " 消费赠送积分");
                log.setOperatorId(user.getUserId());
                log.setOperatorName(user.getName());
                pointsLogMapper.insert(log);
            }
            member.setPoints(afterPoints);
            BigDecimal beforeBalance = NumUtil.nz(member.getBalance());
            if (balancePay.compareTo(ZERO) > 0) {
                BigDecimal afterBalance = NumUtil.money(beforeBalance.subtract(balancePay));
                MbrBalanceLog log = new MbrBalanceLog();
                log.setTenantId(tenantId);
                log.setMemberId(member.getId());
                log.setType("consume");
                log.setAmount(balancePay.negate());
                log.setBeforeBalance(beforeBalance);
                log.setAfterBalance(afterBalance);
                log.setOrderId(order.getId());
                log.setRemark("订单 " + orderNo + " 储值消费");
                log.setOperatorId(user.getUserId());
                log.setOperatorName(user.getName());
                balanceLogMapper.insert(log);
                member.setBalance(afterBalance);
            }
            member.setTotalConsumed(NumUtil.money(NumUtil.nz(member.getTotalConsumed()).add(cart.payableAmount)));
            member.setOrderCount((member.getOrderCount() == null ? 0 : member.getOrderCount()) + 1);
            member.setLastVisitAt(LocalDateTime.now());
            // 根据最新积分自动升级等级（取满足条件的最高等级）
            List<MbrLevel> levels = levelMapper.selectList(new LambdaQueryWrapper<MbrLevel>()
                    .eq(MbrLevel::getTenantId, tenantId).orderByDesc(MbrLevel::getMinPoints));
            MbrLevel newLevel = null;
            for (MbrLevel lv : levels) {
                if (lv.getMinPoints() != null && afterPoints >= lv.getMinPoints()) {
                    newLevel = lv;
                    break;
                }
            }
            if (newLevel != null && !newLevel.getId().equals(member.getLevelId())) {
                member.setLevelId(newLevel.getId());
            }
            memberMapper.updateById(member);
        }

        dailySummaryService.rebuild(tenantId, storeId, bizDate);
        return getOrder(order.getId());
    }

    private String buildPricingDetail(PricingService.PricedCart cart) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("appliedPromotions", cart.appliedPromotions);
        detail.put("promotionAmount", cart.promotionAmount);
        detail.put("memberDiscountAmount", cart.memberDiscountAmount);
        detail.put("orderPromotionAmount", cart.orderPromotionAmount);
        detail.put("manualDiscountAmount", cart.manualDiscountAmount);
        detail.put("couponAmount", cart.couponAmount);
        detail.put("pointsAmount", cart.pointsAmount);
        if (cart.coupon != null) {
            Map<String, Object> cp = new LinkedHashMap<>();
            cp.put("id", cart.coupon.getId());
            cp.put("name", cart.coupon.getName());
            cp.put("type", cart.coupon.getType());
            cp.put("faceValue", cart.coupon.getFaceValue());
            cp.put("grantCode", cart.grant == null ? null : cart.grant.getCode());
            detail.put("coupon", cp);
        }
        if (cart.member != null) {
            detail.put("memberId", cart.member.getId());
            detail.put("memberLevelId", cart.member.getLevelId());
            detail.put("memberLevelName", cart.level == null ? null : cart.level.getName());
            detail.put("levelDiscount", cart.level == null ? null : cart.level.getDiscount());
        }
        detail.put("pointsRate", cart.pointsRate);
        return JsonUtil.toJson(detail);
    }

    // ==================== 订单查询 ====================

    public PageResult<OrderVO> listOrders(Long storeId, String keyword, String status, LocalDate startDate, LocalDate endDate,
                                          Long memberId, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<SaleOrder> w = new LambdaQueryWrapper<>();
        w.eq(SaleOrder::getTenantId, tenantId);
        if (storeId != null) {
            w.eq(SaleOrder::getStoreId, storeScope.requireStore(storeId));
        } else {
            List<Long> ids = storeScope.accessibleStoreIds();
            if (ids.isEmpty()) return new PageResult<>(List.of(), 0, pq.safePage(), pq.safePageSize());
            w.in(SaleOrder::getStoreId, ids);
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            w.and(q -> q.like(SaleOrder::getOrderNo, kw).or().like(SaleOrder::getMemberName, kw).or().like(SaleOrder::getMemberPhone, kw)
                    .or().like(SaleOrder::getCashierName, kw));
        }
        if (status != null && !status.isBlank()) w.eq(SaleOrder::getStatus, status);
        if (startDate != null) w.ge(SaleOrder::getBizDate, startDate);
        if (endDate != null) w.le(SaleOrder::getBizDate, endDate);
        if (memberId != null) w.eq(SaleOrder::getMemberId, memberId);
        w.orderByDesc(SaleOrder::getId);
        Page<SaleOrder> page = orderMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), w);
        return new PageResult<>(toOrderVOs(page.getRecords()), page.getTotal(), page.getCurrent(), page.getSize());
    }

    public OrderVO getOrder(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        SaleOrder o = orderMapper.selectById(id);
        if (o == null || !tenantId.equals(o.getTenantId())) throw BizException.notFound("订单不存在");
        if (!storeScope.canAccessStore(o.getStoreId())) throw BizException.forbidden("无权访问该门店订单");
        List<SaleOrderItem> items = orderItemMapper.selectList(new LambdaQueryWrapper<SaleOrderItem>()
                .eq(SaleOrderItem::getTenantId, tenantId).eq(SaleOrderItem::getOrderId, id).orderByAsc(SaleOrderItem::getId));
        List<SalePayment> payments = paymentMapper.selectList(new LambdaQueryWrapper<SalePayment>()
                .eq(SalePayment::getTenantId, tenantId).eq(SalePayment::getOrderId, id).orderByAsc(SalePayment::getId));
        List<OrderVO> list = buildOrderVOs(List.of(o), items, payments);
        return list.get(0);
    }

    /** 供退款模块复用的订单 VO 组装 */
    public List<OrderVO> toOrderVOs(List<SaleOrder> orders) {
        return buildOrderVOs(orders, null, null);
    }

    private List<OrderVO> buildOrderVOs(List<SaleOrder> orders, List<SaleOrderItem> items, List<SalePayment> payments) {
        if (orders.isEmpty()) return List.of();
        Set<Long> storeIds = orders.stream().map(SaleOrder::getStoreId).collect(Collectors.toSet());
        Set<Long> shiftIds = orders.stream().map(SaleOrder::getShiftId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> storeNames = storeIds.isEmpty() ? Map.of() : storeMapper.selectBatchIds(storeIds).stream()
                .collect(Collectors.toMap(OrgStore::getId, OrgStore::getName));
        Map<Long, String> shiftNos = shiftIds.isEmpty() ? Map.of() : shiftMapper.selectBatchIds(shiftIds).stream()
                .collect(Collectors.toMap(SaleShift::getId, SaleShift::getShiftNo));
        Map<Long, List<SaleOrderItem>> itemMap = items == null ? Map.of() : items.stream().collect(Collectors.groupingBy(SaleOrderItem::getOrderId));
        Map<Long, List<SalePayment>> payMap = payments == null ? Map.of() : payments.stream().collect(Collectors.groupingBy(SalePayment::getOrderId));
        return orders.stream().map(o -> new OrderVO(o.getId(), o.getOrderNo(), o.getStoreId(), storeNames.get(o.getStoreId()),
                o.getWarehouseId(), o.getShiftId(), o.getShiftId() == null ? null : shiftNos.get(o.getShiftId()), o.getCashierId(),
                o.getCashierName(), o.getMemberId(), o.getMemberName(), o.getMemberPhone(), o.getStatus(), o.getTotalQty(),
                o.getTotalAmount(), o.getDiscountAmount(), o.getCouponAmount(), o.getPointsAmount(), o.getPayableAmount(),
                o.getReceivedAmount(), o.getChangeAmount(), o.getRefundedAmount(), o.getPointsEarned(), o.getPointsUsed(),
                o.getBizDate(), o.getRemark(), o.getCreatedAt(),
                items == null ? null : itemMap.getOrDefault(o.getId(), List.of()).stream().map(this::toItemVO).toList(),
                payments == null ? null : payMap.getOrDefault(o.getId(), List.of()).stream().map(this::toPaymentVO).toList()))
                .toList();
    }

    private OrderItemVO toItemVO(SaleOrderItem i) {
        return new OrderItemVO(i.getId(), i.getSkuId(), i.getSkuCode(), i.getSkuName(), i.getUnit(), i.getBarcode(), i.getQty(),
                i.getListPrice(), i.getListAmount(), i.getSalePrice(), i.getDiscountAmount(), i.getCouponAmount(), i.getPayableAmount(),
                i.getUnitCost(), i.getCostAmount(), i.getRefundedQty(), i.getRefundedAmount(), i.getPromotionSnapshot());
    }

    private PaymentVO toPaymentVO(SalePayment p) {
        return new PaymentVO(p.getId(), p.getMethod(), p.getMethodName(), p.getAmount(), p.getTenderedAmount(), p.getChangeAmount(),
                p.getStatus(), p.getRefundedAmount(), p.getChannelMode(), p.getTransactionNo(), p.getPaidAt());
    }

    // ==================== 挂单 ====================

    @Transactional(rollbackFor = Exception.class)
    public HoldVO createHold(HoldReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        Long storeId = storeScope.requireStore(req.storeId());

        Map<Long, BigDecimal> merged = new LinkedHashMap<>();
        for (CartItemReq it : req.items()) {
            BigDecimal q = NumUtil.qty(it.qty());
            if (q.compareTo(ZERO) <= 0) throw BizException.badRequest("商品数量必须大于 0");
            merged.merge(it.skuId(), q, BigDecimal::add);
        }
        Map<Long, ProdSku> skus = skuMapper.selectBatchIds(merged.keySet()).stream()
                .filter(s -> tenantId.equals(s.getTenantId())).collect(Collectors.toMap(ProdSku::getId, s -> s));
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal> e : merged.entrySet()) {
            ProdSku sku = skus.get(e.getKey());
            if (sku == null) throw BizException.badRequest("商品不存在或已删除");
            if (!"active".equals(sku.getStatus())) throw BizException.business("商品「" + sku.getName() + "」已停用");
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("skuId", sku.getId());
            m.put("skuCode", sku.getCode());
            m.put("skuName", sku.getName());
            m.put("barcode", sku.getPrimaryBarcode());
            m.put("unit", sku.getUnit());
            m.put("qty", e.getValue());
            m.put("listPrice", NumUtil.money(sku.getSalePrice()));
            items.add(m);
        }
        MbrMember member = null;
        if (req.memberId() != null) {
            member = memberMapper.selectById(req.memberId());
            if (member == null || !tenantId.equals(member.getTenantId()) || member.getDeletedAt() != null) {
                throw BizException.badRequest("会员不存在");
            }
        }
        SaleHold h = new SaleHold();
        h.setTenantId(tenantId);
        h.setStoreId(storeId);
        h.setHoldNo(OrderNoGenerator.next("HD"));
        h.setCashierId(user.getUserId());
        h.setCashierName(user.getName());
        if (member != null) {
            h.setMemberId(member.getId());
            h.setMemberName(member.getName());
            h.setMemberPhone(member.getPhone());
        }
        h.setItems(JsonUtil.toJson(items));
        h.setRemark(req.remark());
        h.setStatus("held");
        holdMapper.insert(h);
        return toHoldVO(h);
    }

    public PageResult<HoldVO> listHolds(Long storeId, String status, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<SaleHold> w = new LambdaQueryWrapper<>();
        w.eq(SaleHold::getTenantId, tenantId);
        if (storeId != null) {
            w.eq(SaleHold::getStoreId, storeScope.requireStore(storeId));
        } else {
            List<Long> ids = storeScope.accessibleStoreIds();
            if (ids.isEmpty()) return new PageResult<>(List.of(), 0, pq.safePage(), pq.safePageSize());
            w.in(SaleHold::getStoreId, ids);
        }
        if (status != null && !status.isBlank()) w.eq(SaleHold::getStatus, status);
        w.orderByDesc(SaleHold::getId);
        Page<SaleHold> page = holdMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), w);
        return new PageResult<>(page.getRecords().stream().map(this::toHoldVO).toList(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Transactional(rollbackFor = Exception.class)
    public HoldVO resumeHold(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        SaleHold h = requireHold(tenantId, id);
        if (!"held".equals(h.getStatus())) throw BizException.conflict("该挂单已处理，无法恢复");
        h.setStatus("resumed");
        h.setResumedAt(LocalDateTime.now());
        int updated = holdMapper.update(h, new LambdaQueryWrapper<SaleHold>()
                .eq(SaleHold::getId, id).eq(SaleHold::getTenantId, tenantId).eq(SaleHold::getStatus, "held"));
        if (updated != 1) throw BizException.conflict("该挂单已处理，无法恢复");
        return toHoldVO(h);
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancelHold(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        SaleHold h = requireHold(tenantId, id);
        if (!"held".equals(h.getStatus())) throw BizException.conflict("该挂单已处理，无法取消");
        h.setStatus("cancelled");
        int updated = holdMapper.update(h, new LambdaQueryWrapper<SaleHold>()
                .eq(SaleHold::getId, id).eq(SaleHold::getTenantId, tenantId).eq(SaleHold::getStatus, "held"));
        if (updated != 1) throw BizException.conflict("该挂单已处理，无法取消");
    }

    private SaleHold requireHold(Long tenantId, Long id) {
        SaleHold h = holdMapper.selectById(id);
        if (h == null || !tenantId.equals(h.getTenantId())) throw BizException.notFound("挂单不存在");
        if (!storeScope.canAccessStore(h.getStoreId())) throw BizException.forbidden("无权访问该门店挂单");
        return h;
    }

    private HoldVO toHoldVO(SaleHold h) {
        OrgStore store = storeMapper.selectById(h.getStoreId());
        List<HoldItemVO> items;
        try {
            items = JsonUtil.mapper().readValue(h.getItems(), new TypeReference<List<HoldItemVO>>() {});
        } catch (Exception e) {
            items = List.of();
        }
        return new HoldVO(h.getId(), h.getHoldNo(), h.getStoreId(), store == null ? null : store.getName(), h.getCashierId(),
                h.getCashierName(), h.getMemberId(), h.getMemberName(), h.getMemberPhone(), items, h.getRemark(), h.getStatus(),
                h.getCreatedAt(), h.getResumedAt());
    }

    // ==================== 门店 / 仓库辅助 ====================

    public OrgStore requireActiveStore(Long tenantId, Long storeId) {
        OrgStore store = storeMapper.selectById(storeId);
        if (store == null || !tenantId.equals(store.getTenantId()) || store.getDeletedAt() != null) {
            throw BizException.badRequest("门店不存在");
        }
        if (!"active".equals(store.getStatus())) throw BizException.business("门店已停用，无法收银");
        return store;
    }

    public OrgWarehouse requireStoreWarehouse(Long tenantId, Long storeId) {
        OrgWarehouse wh = warehouseMapper.selectOne(new LambdaQueryWrapper<OrgWarehouse>()
                .eq(OrgWarehouse::getTenantId, tenantId).eq(OrgWarehouse::getStoreId, storeId)
                .eq(OrgWarehouse::getType, "store").eq(OrgWarehouse::getStatus, "active")
                .isNull(OrgWarehouse::getDeletedAt).orderByAsc(OrgWarehouse::getId).last("LIMIT 1"));
        if (wh == null) throw BizException.business("门店尚未配置门店仓库，无法收银");
        return wh;
    }
}
