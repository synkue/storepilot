package com.storepilot.modules.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.util.JsonUtil;
import com.storepilot.common.util.NumUtil;
import com.storepilot.modules.marketing.entity.MktCoupon;
import com.storepilot.modules.marketing.entity.MktCouponGrant;
import com.storepilot.modules.marketing.entity.MktPromotion;
import com.storepilot.modules.marketing.mapper.MktCouponGrantMapper;
import com.storepilot.modules.marketing.mapper.MktCouponMapper;
import com.storepilot.modules.marketing.mapper.MktPromotionMapper;
import com.storepilot.modules.member.entity.MbrLevel;
import com.storepilot.modules.member.entity.MbrMember;
import com.storepilot.modules.member.mapper.MbrLevelMapper;
import com.storepilot.modules.member.mapper.MbrMemberMapper;
import com.storepilot.modules.product.entity.ProdSku;
import com.storepilot.modules.product.entity.ProdSpu;
import com.storepilot.modules.product.mapper.ProdSkuMapper;
import com.storepilot.modules.product.mapper.ProdSpuMapper;
import com.storepilot.modules.sales.dto.SalesDtos.PriceLineVO;
import com.storepilot.modules.sales.dto.SalesDtos.PricePreviewVO;
import com.storepilot.modules.tenant.service.TenantConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 收银定价引擎（所有价格均在服务端计算，不信任前端传入的单价/折扣）：
 * 会员价 → 单品/品类促销 → 会员等级折扣 → 整单促销（满减/整单折扣）→ 手工整单优惠 → 优惠券 → 积分抵扣。
 * 每笔优惠按行权重使用最大余数法分摊到分，保证行合计严格等于订单金额。
 */
@Service
@RequiredArgsConstructor
public class PricingService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal ONE = BigDecimal.ONE;

    private final ProdSkuMapper skuMapper;
    private final ProdSpuMapper spuMapper;
    private final MktPromotionMapper promotionMapper;
    private final MktCouponMapper couponMapper;
    private final MktCouponGrantMapper grantMapper;
    private final MbrLevelMapper levelMapper;
    private final MbrMemberMapper memberMapper;
    private final TenantConfigService configService;

    public static final Map<String, String> PAYMENT_METHOD_NAMES = Map.of(
            "cash", "现金",
            "wechat", "微信支付",
            "alipay", "支付宝",
            "bank_card", "银行卡",
            "balance", "会员储值余额"
    );

    public static String methodName(String method) {
        return PAYMENT_METHOD_NAMES.getOrDefault(method, method);
    }

    public record LineInput(Long skuId, BigDecimal qty) {}

    public static class PricedLine {
        public ProdSku sku;
        public Long categoryId;
        public BigDecimal qty;
        public BigDecimal listPrice;
        public BigDecimal listAmount;
        public BigDecimal current;
        public BigDecimal promoDiscount = ZERO;
        public BigDecimal memberDiscount = ZERO;
        public BigDecimal orderDiscount = ZERO;
        public BigDecimal manualDiscount = ZERO;
        public BigDecimal couponAmount = ZERO;
        public BigDecimal pointsAmount = ZERO;
        public BigDecimal discountAmount = ZERO;
        public BigDecimal payableAmount = ZERO;
        public List<String> applied = new ArrayList<>();
    }

    public static class PricedCart {
        public List<PricedLine> lines = new ArrayList<>();
        public BigDecimal totalQty = ZERO;
        public BigDecimal totalAmount = ZERO;
        public BigDecimal promotionAmount = ZERO;
        public BigDecimal memberDiscountAmount = ZERO;
        public BigDecimal orderPromotionAmount = ZERO;
        public BigDecimal manualDiscountAmount = ZERO;
        public BigDecimal couponAmount = ZERO;
        public BigDecimal pointsAmount = ZERO;
        public BigDecimal discountAmount = ZERO;
        public BigDecimal payableAmount = ZERO;
        public int pointsUsed = 0;
        public BigDecimal pointsRate = new BigDecimal("100");
        public MbrMember member;
        public MbrLevel level;
        public MktCoupon coupon;
        public MktCouponGrant grant;
        public String couponName;
        public String couponNote;
        public List<String> appliedPromotions = new ArrayList<>();
    }

    /**
     * @param strict true 用于结算（优惠券问题直接报错）；false 用于预览（优惠券问题仅提示）
     */
    public PricedCart price(Long tenantId, Long memberId, List<LineInput> inputs, String couponCode,
                            Integer pointsToUse, BigDecimal manualDiscount, boolean strict) {
        PricedCart cart = new PricedCart();
        if (inputs == null || inputs.isEmpty()) throw BizException.badRequest("请添加商品");

        Map<Long, BigDecimal> merged = new LinkedHashMap<>();
        for (LineInput in : inputs) {
            if (in.skuId() == null) throw BizException.badRequest("缺少商品");
            BigDecimal q = NumUtil.qty(in.qty());
            if (q.compareTo(ZERO) <= 0) throw BizException.badRequest("商品数量必须大于 0");
            merged.merge(in.skuId(), q, BigDecimal::add);
        }
        Map<Long, ProdSku> skuMap = skuMapper.selectBatchIds(merged.keySet()).stream()
                .filter(s -> tenantId.equals(s.getTenantId()))
                .collect(Collectors.toMap(ProdSku::getId, s -> s));
        for (Long skuId : merged.keySet()) {
            ProdSku sku = skuMap.get(skuId);
            if (sku == null) throw BizException.badRequest("商品不存在或已删除");
            if (!"active".equals(sku.getStatus())) throw BizException.business("商品「" + sku.getName() + "」已停用，无法销售");
        }

        MbrMember member = null;
        MbrLevel level = null;
        if (memberId != null) {
            member = memberMapper.selectById(memberId);
            if (member == null || !tenantId.equals(member.getTenantId()) || member.getDeletedAt() != null) {
                throw BizException.badRequest("会员不存在");
            }
            if (!"active".equals(member.getStatus())) throw BizException.business("会员已停用");
            level = levelMapper.selectById(member.getLevelId());
            if (level != null && !tenantId.equals(level.getTenantId())) level = null;
        }
        cart.member = member;
        cart.level = level;

        // 1. 行基础金额（含会员价）
        Set<Long> spuIds = skuMap.values().stream().map(ProdSku::getSpuId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Long> categoryBySpu = spuIds.isEmpty() ? Map.of() : spuMapper.selectBatchIds(spuIds).stream()
                .filter(sp -> sp.getCategoryId() != null)
                .collect(Collectors.toMap(ProdSpu::getId, ProdSpu::getCategoryId));
        for (Map.Entry<Long, BigDecimal> e : merged.entrySet()) {
            ProdSku sku = skuMap.get(e.getKey());
            PricedLine line = new PricedLine();
            line.sku = sku;
            line.categoryId = sku.getSpuId() == null ? null : categoryBySpu.get(sku.getSpuId());
            line.qty = e.getValue();
            BigDecimal base = NumUtil.money(sku.getSalePrice());
            if (member != null && sku.getMemberPrice() != null && sku.getMemberPrice().compareTo(ZERO) > 0
                    && sku.getMemberPrice().compareTo(base) < 0) {
                base = NumUtil.money(sku.getMemberPrice());
                line.applied.add("会员价");
            }
            line.listPrice = base;
            line.listAmount = NumUtil.money(base.multiply(line.qty));
            line.current = line.listAmount;
            cart.lines.add(line);
        }

        LocalDateTime now = LocalDateTime.now();
        final boolean hasMember = member != null;
        List<MktPromotion> promos = promotionMapper.selectList(new LambdaQueryWrapper<MktPromotion>()
                        .eq(MktPromotion::getTenantId, tenantId).eq(MktPromotion::getStatus, "active")
                        .isNull(MktPromotion::getDeletedAt)
                        .le(MktPromotion::getStartAt, now).ge(MktPromotion::getEndAt, now)
                        .orderByAsc(MktPromotion::getPriority).orderByAsc(MktPromotion::getId)).stream()
                .filter(p -> !Boolean.TRUE.equals(p.getMemberOnly()) || hasMember).toList();

        // 2. 单品 / 品类折扣
        for (MktPromotion p : promos) {
            boolean product = "product_discount".equals(p.getType());
            boolean category = "category_discount".equals(p.getType());
            if (!product && !category) continue;
            BigDecimal rate = p.getDiscountRate();
            if (rate == null || rate.compareTo(ZERO) <= 0 || rate.compareTo(ONE) >= 0) continue;
            List<Long> scope = JsonUtil.toLongList(p.getScopeIds());
            if (scope.isEmpty()) continue;
            boolean any = false;
            for (PricedLine line : cart.lines) {
                boolean hit = product ? scope.contains(line.sku.getId()) : scope.contains(line.categoryId);
                if (!hit) continue;
                BigDecimal d = NumUtil.min(NumUtil.money(line.current.multiply(ONE.subtract(rate))), line.current);
                if (d.compareTo(ZERO) > 0) {
                    line.current = line.current.subtract(d);
                    line.promoDiscount = line.promoDiscount.add(d);
                    line.applied.add(p.getName());
                    any = true;
                }
            }
            if (any) cart.appliedPromotions.add(p.getName());
        }

        // 3. 会员等级折扣（对当前行金额打折）
        if (level != null && level.getDiscount() != null && level.getDiscount().compareTo(ZERO) > 0
                && level.getDiscount().compareTo(ONE) < 0) {
            for (PricedLine line : cart.lines) {
                BigDecimal d = NumUtil.min(NumUtil.money(line.current.multiply(ONE.subtract(level.getDiscount()))), line.current);
                if (d.compareTo(ZERO) > 0) {
                    line.current = line.current.subtract(d);
                    line.memberDiscount = line.memberDiscount.add(d);
                }
            }
        }

        // 4. 整单促销
        for (MktPromotion p : promos) {
            boolean fullReduce = "full_reduce".equals(p.getType());
            boolean orderDiscount = "order_discount".equals(p.getType());
            if (!fullReduce && !orderDiscount) continue;
            List<PricedLine> eligible = eligibleLines(cart.lines, p.getScopeType(), JsonUtil.toLongList(p.getScopeIds()));
            if (eligible.isEmpty()) continue;
            BigDecimal subtotal = sumCurrent(eligible);
            BigDecimal d = ZERO;
            if (fullReduce) {
                BigDecimal threshold = NumUtil.nz(p.getThresholdAmount());
                if (subtotal.compareTo(threshold) >= 0 && p.getDiscountAmount() != null && p.getDiscountAmount().compareTo(ZERO) > 0) {
                    d = NumUtil.min(NumUtil.money(p.getDiscountAmount()), subtotal);
                }
            } else {
                BigDecimal rate = p.getDiscountRate();
                if (rate != null && rate.compareTo(ZERO) > 0 && rate.compareTo(ONE) < 0) {
                    d = NumUtil.min(NumUtil.money(subtotal.multiply(ONE.subtract(rate))), subtotal);
                }
            }
            if (d.compareTo(ZERO) <= 0) continue;
            allocateInto(eligible, d, "order");
            for (PricedLine l : eligible) l.applied.add(p.getName());
            cart.appliedPromotions.add(p.getName());
        }

        // 5. 手工整单优惠
        BigDecimal md = NumUtil.money(manualDiscount);
        if (md.compareTo(ZERO) > 0) {
            BigDecimal totalNow = sumCurrent(cart.lines);
            md = NumUtil.min(md, totalNow);
            if (md.compareTo(ZERO) > 0) allocateInto(cart.lines, md, "manual");
        }

        // 6. 优惠券
        if (couponCode != null && !couponCode.isBlank()) {
            String code = couponCode.trim().toUpperCase();
            String err = null;
            if (member == null) {
                err = "使用优惠券需先选择会员";
            } else {
                MktCouponGrant grant = grantMapper.selectOne(new LambdaQueryWrapper<MktCouponGrant>()
                        .eq(MktCouponGrant::getTenantId, tenantId).eq(MktCouponGrant::getCode, code).last("LIMIT 1"));
                MktCoupon coupon = grant == null ? null : couponMapper.selectById(grant.getCouponId());
                if (grant == null || coupon == null || !tenantId.equals(coupon.getTenantId()) || coupon.getDeletedAt() != null) {
                    err = "优惠券不存在";
                } else if (!member.getId().equals(grant.getMemberId())) {
                    err = "该优惠券不属于当前会员";
                } else if (!"unused".equals(grant.getStatus())) {
                    err = "优惠券已使用或已失效";
                } else if (grant.getExpireAt() != null && grant.getExpireAt().isBefore(now)) {
                    err = "优惠券已过期";
                } else if (!"active".equals(coupon.getStatus())) {
                    err = "优惠券已停用";
                } else if ((coupon.getValidFrom() != null && now.isBefore(coupon.getValidFrom()))
                        || (coupon.getValidTo() != null && now.isAfter(coupon.getValidTo()))) {
                    err = "优惠券不在有效期内";
                } else {
                    List<PricedLine> eligible = eligibleLines(cart.lines, coupon.getScopeType(), JsonUtil.toLongList(coupon.getScopeIds()));
                    BigDecimal subtotal = sumCurrent(eligible);
                    if (eligible.isEmpty() || subtotal.compareTo(ZERO) <= 0) {
                        err = "订单中没有适用该优惠券的商品";
                    } else if (subtotal.compareTo(NumUtil.nz(coupon.getMinAmount())) < 0) {
                        err = "未达到优惠券使用门槛（满 " + NumUtil.money(coupon.getMinAmount()).stripTrailingZeros().toPlainString() + " 元可用）";
                    } else {
                        BigDecimal d = ZERO;
                        if ("cash".equals(coupon.getType())) {
                            d = NumUtil.min(NumUtil.money(coupon.getFaceValue()), subtotal);
                        } else if ("discount".equals(coupon.getType())) {
                            BigDecimal rate = coupon.getFaceValue();
                            if (rate != null && rate.compareTo(ZERO) > 0 && rate.compareTo(ONE) < 0) {
                                d = NumUtil.min(NumUtil.money(subtotal.multiply(ONE.subtract(rate))), subtotal);
                            }
                        }
                        if (d.compareTo(ZERO) <= 0) {
                            err = "优惠券不满足使用条件";
                        } else {
                            allocateInto(eligible, d, "coupon");
                            cart.coupon = coupon;
                            cart.grant = grant;
                            cart.couponName = coupon.getName();
                        }
                    }
                }
            }
            if (err != null) {
                if (strict) throw BizException.business(err);
                cart.couponNote = err;
            }
        }

        // 7. 积分抵扣
        BigDecimal rate = configService.getDecimal(tenantId, TenantConfigService.POINTS_REDEEM_RATE, new BigDecimal("100"));
        if (rate.compareTo(ZERO) <= 0) rate = new BigDecimal("100");
        cart.pointsRate = rate;
        if (member != null && pointsToUse != null && pointsToUse > 0) {
            int maxPoints = Math.min(pointsToUse, Math.max(0, member.getPoints() == null ? 0 : member.getPoints()));
            BigDecimal remain = sumCurrent(cart.lines);
            BigDecimal amount = BigDecimal.valueOf(maxPoints).divide(rate, 2, RoundingMode.DOWN);
            if (amount.compareTo(remain) > 0) amount = remain;
            amount = NumUtil.money(amount);
            if (amount.compareTo(ZERO) > 0 && remain.compareTo(ZERO) > 0) {
                allocateInto(cart.lines, amount, "points");
                int used = amount.multiply(rate).setScale(0, RoundingMode.CEILING).intValueExact();
                cart.pointsUsed = Math.min(used, maxPoints);
            }
        }

        // 8. 汇总
        for (PricedLine l : cart.lines) {
            if (l.current.compareTo(ZERO) < 0) l.current = ZERO;
            l.payableAmount = NumUtil.money(l.current);
            l.discountAmount = NumUtil.money(l.promoDiscount.add(l.memberDiscount).add(l.orderDiscount)
                    .add(l.manualDiscount).add(l.pointsAmount));
        }
        cart.totalQty = cart.lines.stream().map(l -> l.qty).reduce(ZERO, BigDecimal::add);
        cart.totalAmount = NumUtil.money(cart.lines.stream().map(l -> l.listAmount).reduce(ZERO, BigDecimal::add));
        cart.promotionAmount = NumUtil.money(cart.lines.stream().map(l -> l.promoDiscount).reduce(ZERO, BigDecimal::add));
        cart.memberDiscountAmount = NumUtil.money(cart.lines.stream().map(l -> l.memberDiscount).reduce(ZERO, BigDecimal::add));
        cart.orderPromotionAmount = NumUtil.money(cart.lines.stream().map(l -> l.orderDiscount).reduce(ZERO, BigDecimal::add));
        cart.manualDiscountAmount = NumUtil.money(cart.lines.stream().map(l -> l.manualDiscount).reduce(ZERO, BigDecimal::add));
        cart.couponAmount = NumUtil.money(cart.lines.stream().map(l -> l.couponAmount).reduce(ZERO, BigDecimal::add));
        cart.pointsAmount = NumUtil.money(cart.lines.stream().map(l -> l.pointsAmount).reduce(ZERO, BigDecimal::add));
        cart.discountAmount = NumUtil.money(cart.promotionAmount.add(cart.memberDiscountAmount).add(cart.orderPromotionAmount)
                .add(cart.manualDiscountAmount).add(cart.pointsAmount));
        cart.payableAmount = NumUtil.money(cart.lines.stream().map(l -> l.payableAmount).reduce(ZERO, BigDecimal::add));
        return cart;
    }

    private List<PricedLine> eligibleLines(List<PricedLine> lines, String scopeType, List<Long> scopeIds) {
        if (scopeType == null || "all".equals(scopeType)) return new ArrayList<>(lines);
        if ("category".equals(scopeType)) {
            return lines.stream().filter(l -> scopeIds.contains(l.categoryId)).collect(Collectors.toList());
        }
        if ("product".equals(scopeType)) {
            return lines.stream().filter(l -> scopeIds.contains(l.sku.getId())).collect(Collectors.toList());
        }
        return new ArrayList<>();
    }

    private BigDecimal sumCurrent(List<PricedLine> lines) {
        return lines.stream().map(l -> l.current).reduce(ZERO, BigDecimal::add);
    }

    /** 将 discount 按各行当前金额权重分摊（最大余数法，精确到分） */
    private void allocateInto(List<PricedLine> lines, BigDecimal discount, String bucket) {
        if (discount.compareTo(ZERO) <= 0 || lines.isEmpty()) return;
        BigDecimal[] weights = lines.stream().map(l -> l.current.compareTo(ZERO) < 0 ? ZERO : l.current).toArray(BigDecimal[]::new);
        BigDecimal totalWeight = Arrays.stream(weights).reduce(ZERO, BigDecimal::add);
        if (totalWeight.compareTo(ZERO) <= 0) return;
        BigDecimal d = NumUtil.min(NumUtil.money(discount), totalWeight);
        BigDecimal[] shares = NumUtil.allocate(d, weights);
        for (int i = 0; i < lines.size(); i++) {
            BigDecimal share = shares[i];
            if (share.compareTo(ZERO) <= 0) continue;
            if (share.compareTo(lines.get(i).current) > 0) share = lines.get(i).current;
            PricedLine l = lines.get(i);
            l.current = l.current.subtract(share);
            switch (bucket) {
                case "order" -> l.orderDiscount = l.orderDiscount.add(share);
                case "manual" -> l.manualDiscount = l.manualDiscount.add(share);
                case "coupon" -> l.couponAmount = l.couponAmount.add(share);
                case "points" -> l.pointsAmount = l.pointsAmount.add(share);
                default -> { }
            }
        }
    }

    public PricePreviewVO toPreviewVO(PricedCart cart) {
        List<PriceLineVO> lines = cart.lines.stream().map(l -> new PriceLineVO(
                l.sku.getId(), l.sku.getCode(), l.sku.getName(), l.sku.getPrimaryBarcode(), l.sku.getUnit(), l.qty,
                l.listPrice, l.listAmount, l.discountAmount, l.couponAmount, l.payableAmount,
                l.qty.signum() > 0 ? l.payableAmount.divide(l.qty, 4, RoundingMode.HALF_UP) : ZERO,
                List.copyOf(new LinkedHashSet<>(l.applied)))).toList();
        return new PricePreviewVO(lines, cart.totalQty, cart.totalAmount, cart.promotionAmount, cart.memberDiscountAmount,
                cart.orderPromotionAmount, cart.manualDiscountAmount, cart.couponAmount, cart.pointsAmount, cart.discountAmount,
                cart.payableAmount, cart.pointsUsed, cart.pointsRate, cart.couponName, cart.couponNote,
                cart.member == null ? null : cart.member.getId(), cart.member == null ? null : cart.member.getName(),
                cart.level == null ? null : cart.level.getName(), cart.level == null ? null : cart.level.getDiscount(),
                cart.member == null ? null : cart.member.getPoints(), cart.member == null ? null : cart.member.getBalance());
    }
}
