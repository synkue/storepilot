package com.storepilot.modules.marketing.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.common.util.JsonUtil;
import com.storepilot.common.util.NumUtil;
import com.storepilot.modules.marketing.dto.MarketingDtos.*;
import com.storepilot.modules.marketing.entity.MktCoupon;
import com.storepilot.modules.marketing.entity.MktCouponGrant;
import com.storepilot.modules.marketing.entity.MktPromotion;
import com.storepilot.modules.marketing.mapper.MktCouponGrantMapper;
import com.storepilot.modules.marketing.mapper.MktCouponMapper;
import com.storepilot.modules.marketing.mapper.MktPromotionMapper;
import com.storepilot.modules.member.entity.MbrMember;
import com.storepilot.modules.member.mapper.MbrMemberMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class MarketingService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final MktCouponMapper couponMapper;
    private final MktCouponGrantMapper grantMapper;
    private final MktPromotionMapper promotionMapper;
    private final MbrMemberMapper memberMapper;

    // ==================== 优惠券 ====================

    public PageResult<CouponVO> listCoupons(String keyword, String status, String type, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<MktCoupon> w = new LambdaQueryWrapper<>();
        w.eq(MktCoupon::getTenantId, tenantId).isNull(MktCoupon::getDeletedAt);
        if (keyword != null && !keyword.isBlank()) w.like(MktCoupon::getName, keyword.trim());
        if (status != null && !status.isBlank()) w.eq(MktCoupon::getStatus, status);
        if (type != null && !type.isBlank()) w.eq(MktCoupon::getType, type);
        w.orderByDesc(MktCoupon::getId);
        Page<MktCoupon> page = couponMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), w);
        return new PageResult<>(page.getRecords().stream().map(this::toCouponVO).toList(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Transactional(rollbackFor = Exception.class)
    public CouponVO saveCoupon(Long id, CouponReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        validateCoupon(req);
        MktCoupon c = id == null ? new MktCoupon() : requireCoupon(tenantId, id);
        if (id != null && req.totalQty() < c.getIssuedQty()) {
            throw BizException.business("发放总量不能小于已发放数量（" + c.getIssuedQty() + " 张）");
        }
        c.setTenantId(tenantId);
        c.setName(req.name().trim());
        c.setType(req.type());
        c.setFaceValue(req.faceValue());
        c.setMinAmount(NumUtil.money(req.minAmount() == null ? ZERO : req.minAmount()));
        if (id == null) {
            c.setTotalQty(req.totalQty());
            c.setIssuedQty(0);
            c.setUsedQty(0);
        } else if (req.totalQty() < c.getIssuedQty()) {
            throw BizException.business("发放总量不能小于已发放数量");
        } else {
            c.setTotalQty(req.totalQty());
        }
        c.setPerMemberLimit(req.perMemberLimit() == null ? 1 : req.perMemberLimit());
        c.setValidFrom(req.validFrom());
        c.setValidTo(req.validTo());
        c.setScopeType(req.scopeType() == null ? "all" : req.scopeType());
        c.setScopeIds(JsonUtil.toJson(req.scopeIds() == null ? List.of() : req.scopeIds()));
        c.setStatus(req.status() == null ? "active" : req.status());
        c.setDescription(req.description());
        if (id == null) {
            c.setCreatedBy(user.getUserId());
            couponMapper.insert(c);
        } else {
            couponMapper.updateById(c);
        }
        return toCouponVO(c);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteCoupon(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        MktCoupon c = requireCoupon(tenantId, id);
        if ((c.getUsedQty() == null ? 0 : c.getUsedQty()) > 0) {
            throw BizException.business("该优惠券已被使用，无法删除，可改为停用");
        }
        int updated = couponMapper.update(null, new LambdaUpdateWrapper<MktCoupon>()
                .eq(MktCoupon::getId, id).eq(MktCoupon::getTenantId, tenantId)
                .set(MktCoupon::getDeletedAt, LocalDateTime.now()).set(MktCoupon::getStatus, "inactive"));
        if (updated != 1) throw BizException.notFound("优惠券不存在");
        // 同时撤销未使用的券
        grantMapper.update(null, new LambdaUpdateWrapper<MktCouponGrant>()
                .eq(MktCouponGrant::getTenantId, tenantId).eq(MktCouponGrant::getCouponId, id)
                .eq(MktCouponGrant::getStatus, "unused").set(MktCouponGrant::getStatus, "revoked"));
    }

    public PageResult<GrantVO> listGrants(Long couponId, Long memberId, String status, String keyword, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<MktCouponGrant> w = new LambdaQueryWrapper<>();
        w.eq(MktCouponGrant::getTenantId, tenantId);
        if (couponId != null) w.eq(MktCouponGrant::getCouponId, couponId);
        if (memberId != null) w.eq(MktCouponGrant::getMemberId, memberId);
        if (status != null && !status.isBlank()) w.eq(MktCouponGrant::getStatus, status);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            w.and(q -> q.like(MktCouponGrant::getCode, kw).or().like(MktCouponGrant::getMemberName, kw)
                    .or().like(MktCouponGrant::getMemberPhone, kw));
        }
        w.orderByDesc(MktCouponGrant::getId);
        Page<MktCouponGrant> page = grantMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), w);
        if (page.getRecords().isEmpty()) return new PageResult<>(List.of(), page.getTotal(), page.getCurrent(), page.getSize());
        Set<Long> couponIds = page.getRecords().stream().map(MktCouponGrant::getCouponId).collect(java.util.stream.Collectors.toSet());
        Map<Long, MktCoupon> coupons = couponMapper.selectBatchIds(couponIds).stream()
                .collect(java.util.stream.Collectors.toMap(MktCoupon::getId, c -> c));
        return new PageResult<>(page.getRecords().stream().map(g -> toGrantVO(g, coupons.get(g.getCouponId()))).toList(),
                page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Transactional(rollbackFor = Exception.class)
    public List<GrantVO> grant(Long couponId, GrantReq req) {
        Long tenantId = AuthContext.requireTenantId();
        MktCoupon c = requireCoupon(tenantId, couponId);
        if (!"active".equals(c.getStatus())) throw BizException.business("优惠券已停用，无法发放");
        LocalDateTime now = LocalDateTime.now();
        if (c.getValidTo() != null && c.getValidTo().isBefore(now)) throw BizException.business("优惠券已过期，无法发放");
        MbrMember m = memberMapper.selectById(req.memberId());
        if (m == null || !tenantId.equals(m.getTenantId()) || m.getDeletedAt() != null) throw BizException.badRequest("会员不存在");
        if (!"active".equals(m.getStatus())) throw BizException.business("会员已停用，无法领券");
        int count = req.count() == null ? 1 : req.count();
        int limit = c.getPerMemberLimit() == null ? 1 : c.getPerMemberLimit();
        long held = grantMapper.selectCount(new LambdaQueryWrapper<MktCouponGrant>()
                .eq(MktCouponGrant::getTenantId, tenantId).eq(MktCouponGrant::getCouponId, couponId)
                .eq(MktCouponGrant::getMemberId, m.getId()).in(MktCouponGrant::getStatus, "unused", "used"));
        if (held + count > limit) {
            throw BizException.business("超出每人限领数量（每人限领 " + limit + " 张，已领取 " + held + " 张）");
        }
        List<GrantVO> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int upd = couponMapper.incrementIssued(couponId, tenantId);
            if (upd != 1) throw BizException.business("优惠券库存不足");
            MktCouponGrant g = null;
            for (int attempt = 0; attempt < 5; attempt++) {
                g = new MktCouponGrant();
                g.setTenantId(tenantId);
                g.setCouponId(couponId);
                g.setMemberId(m.getId());
                g.setMemberName(m.getName());
                g.setMemberPhone(m.getPhone());
                g.setCode(newCode());
                g.setStatus("unused");
                g.setReceivedAt(now);
                g.setExpireAt(c.getValidTo());
                try {
                    grantMapper.insert(g);
                    break;
                } catch (DuplicateKeyException e) {
                    g = null;
                }
            }
            if (g == null) throw new BizException(50000, 500, "券码生成失败，请重试");
            result.add(toGrantVO(g, c));
        }
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public GrantVO revokeGrant(Long grantId) {
        Long tenantId = AuthContext.requireTenantId();
        MktCouponGrant g = grantMapper.selectById(grantId);
        if (g == null || !tenantId.equals(g.getTenantId())) throw BizException.notFound("优惠券记录不存在");
        if ("used".equals(g.getStatus())) throw BizException.business("优惠券已核销使用，无法撤销");
        if ("revoked".equals(g.getStatus())) throw BizException.conflict("优惠券已撤销");
        int updated = grantMapper.update(null, new LambdaUpdateWrapper<MktCouponGrant>()
                .eq(MktCouponGrant::getId, grantId).eq(MktCouponGrant::getTenantId, tenantId)
                .in(MktCouponGrant::getStatus, "unused", "expired")
                .set(MktCouponGrant::getStatus, "revoked"));
        if (updated != 1) throw BizException.conflict("优惠券状态已变化，请刷新后重试");
        couponMapper.decrementIssued(g.getCouponId(), tenantId);
        g.setStatus("revoked");
        return toGrantVO(g, couponMapper.selectById(g.getCouponId()));
    }

    public List<GrantVO> memberCoupons(Long memberId) {
        Long tenantId = AuthContext.requireTenantId();
        List<MktCouponGrant> grants = grantMapper.selectList(new LambdaQueryWrapper<MktCouponGrant>()
                .eq(MktCouponGrant::getTenantId, tenantId).eq(MktCouponGrant::getMemberId, memberId)
                .eq(MktCouponGrant::getStatus, "unused").orderByAsc(MktCouponGrant::getExpireAt));
        if (grants.isEmpty()) return List.of();
        Map<Long, MktCoupon> coupons = couponMapper.selectBatchIds(grants.stream().map(MktCouponGrant::getCouponId).toList())
                .stream().collect(java.util.stream.Collectors.toMap(MktCoupon::getId, c -> c));
        LocalDateTime now = LocalDateTime.now();
        return grants.stream().filter(g -> coupons.get(g.getCouponId()) != null
                        && (g.getExpireAt() == null || g.getExpireAt().isAfter(now)))
                .map(g -> toGrantVO(g, coupons.get(g.getCouponId()))).toList();
    }

    // ==================== 促销活动 ====================

    public PageResult<PromotionVO> listPromotions(String keyword, String status, String type, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<MktPromotion> w = new LambdaQueryWrapper<>();
        w.eq(MktPromotion::getTenantId, tenantId).isNull(MktPromotion::getDeletedAt);
        if (keyword != null && !keyword.isBlank()) w.like(MktPromotion::getName, keyword.trim());
        if (status != null && !status.isBlank()) w.eq(MktPromotion::getStatus, status);
        if (type != null && !type.isBlank()) w.eq(MktPromotion::getType, type);
        w.orderByDesc(MktPromotion::getPriority).orderByDesc(MktPromotion::getId);
        Page<MktPromotion> page = promotionMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), w);
        return new PageResult<>(page.getRecords().stream().map(this::toPromotionVO).toList(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Transactional(rollbackFor = Exception.class)
    public PromotionVO savePromotion(Long id, PromotionReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        validatePromotion(req);
        MktPromotion p = id == null ? new MktPromotion() : requirePromotion(tenantId, id);
        p.setTenantId(tenantId);
        p.setName(req.name().trim());
        p.setType(req.type());
        p.setThresholdAmount(NumUtil.money(req.thresholdAmount() == null ? ZERO : req.thresholdAmount()));
        p.setDiscountAmount(NumUtil.money(req.discountAmount() == null ? ZERO : req.discountAmount()));
        p.setDiscountRate(req.discountRate());
        p.setScopeType(req.scopeType() == null ? "all" : req.scopeType());
        p.setScopeIds(JsonUtil.toJson(req.scopeIds() == null ? List.of() : req.scopeIds()));
        p.setStartAt(req.startAt());
        p.setEndAt(req.endAt());
        p.setStatus(req.status() == null ? "active" : req.status());
        p.setPriority(req.priority() == null ? 0 : req.priority());
        p.setMemberOnly(Boolean.TRUE.equals(req.memberOnly()));
        p.setRemark(req.remark());
        if (id == null) {
            p.setCreatedBy(user.getUserId());
            promotionMapper.insert(p);
        } else {
            promotionMapper.updateById(p);
        }
        return toPromotionVO(p);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deletePromotion(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        requirePromotion(tenantId, id);
        int updated = promotionMapper.update(null, new LambdaUpdateWrapper<MktPromotion>()
                .eq(MktPromotion::getId, id).eq(MktPromotion::getTenantId, tenantId)
                .set(MktPromotion::getDeletedAt, LocalDateTime.now()).set(MktPromotion::getStatus, "inactive"));
        if (updated != 1) throw BizException.notFound("促销活动不存在");
    }

    // ==================== 内部辅助 ====================

    private void validateCoupon(CouponReq req) {
        if (!req.validTo().isAfter(req.validFrom())) throw BizException.badRequest("失效时间必须晚于生效时间");
        if ("discount".equals(req.type()) && (req.faceValue().compareTo(new BigDecimal("0.01")) < 0
                || req.faceValue().compareTo(new BigDecimal("0.99")) > 0)) {
            throw BizException.badRequest("折扣券折扣率需在 0.01~0.99 之间（如 0.85 表示 85 折）");
        }
        if ("cash".equals(req.type()) && req.minAmount() != null && req.faceValue().compareTo(req.minAmount()) > 0) {
            throw BizException.badRequest("满减券面值不能大于使用门槛");
        }
        String scope = req.scopeType() == null ? "all" : req.scopeType();
        if (!"all".equals(scope) && (req.scopeIds() == null || req.scopeIds().isEmpty())) {
            throw BizException.badRequest("请选择优惠券适用商品或分类范围");
        }
    }

    private void validatePromotion(PromotionReq req) {
        if (!req.endAt().isAfter(req.startAt())) throw BizException.badRequest("结束时间必须晚于开始时间");
        switch (req.type()) {
            case "full_reduce" -> {
                if (req.discountAmount() == null || req.discountAmount().compareTo(ZERO) <= 0) {
                    throw BizException.badRequest("满减活动请填写大于 0 的优惠金额");
                }
            }
            case "order_discount" -> {
                if (req.discountRate() == null) throw BizException.badRequest("整单折扣活动请填写折扣率（如 0.90 表示 9 折）");
            }
            case "category_discount", "product_discount" -> {
                if (req.discountRate() == null) throw BizException.badRequest("品类/商品折扣活动请填写折扣率（如 0.90 表示 9 折）");
                if (!"category".equals(req.scopeType()) && !"product".equals(req.scopeType())) {
                    throw BizException.badRequest("请设置适用范围为指定分类或指定商品");
                }
                if (req.scopeIds() == null || req.scopeIds().isEmpty()) throw BizException.badRequest("请选择活动适用的分类或商品");
            }
            default -> throw BizException.badRequest("不支持的活动类型");
        }
    }

    private MktCoupon requireCoupon(Long tenantId, Long id) {
        MktCoupon c = couponMapper.selectById(id);
        if (c == null || !tenantId.equals(c.getTenantId()) || c.getDeletedAt() != null) throw BizException.notFound("优惠券不存在");
        return c;
    }

    private MktPromotion requirePromotion(Long tenantId, Long id) {
        MktPromotion p = promotionMapper.selectById(id);
        if (p == null || !tenantId.equals(p.getTenantId()) || p.getDeletedAt() != null) throw BizException.notFound("促销活动不存在");
        return p;
    }

    private String newCode() {
        StringBuilder sb = new StringBuilder("C");
        for (int i = 0; i < 9; i++) sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        return sb.toString();
    }

    private CouponVO toCouponVO(MktCoupon c) {
        int issued = c.getIssuedQty() == null ? 0 : c.getIssuedQty();
        int total = c.getTotalQty() == null ? 0 : c.getTotalQty();
        return new CouponVO(c.getId(), c.getName(), c.getType(), c.getFaceValue(), c.getMinAmount(), total, issued,
                c.getUsedQty() == null ? 0 : c.getUsedQty(), Math.max(0, total - issued), c.getPerMemberLimit(),
                c.getValidFrom(), c.getValidTo(), c.getScopeType(), JsonUtil.toLongList(c.getScopeIds()), c.getStatus(),
                c.getDescription(), c.getCreatedAt());
    }

    private GrantVO toGrantVO(MktCouponGrant g, MktCoupon c) {
        return new GrantVO(g.getId(), g.getCouponId(), c == null ? null : c.getName(), c == null ? null : c.getType(),
                c == null ? null : c.getFaceValue(), c == null ? null : c.getMinAmount(), g.getMemberId(), g.getMemberName(),
                g.getMemberPhone(), g.getCode(), g.getStatus(), g.getReceivedAt(), g.getExpireAt(), g.getUsedAt(), g.getOrderId());
    }

    private PromotionVO toPromotionVO(MktPromotion p) {
        LocalDateTime now = LocalDateTime.now();
        String state;
        if (!"active".equals(p.getStatus())) state = "inactive";
        else if (p.getStartAt() != null && now.isBefore(p.getStartAt())) state = "upcoming";
        else if (p.getEndAt() != null && now.isAfter(p.getEndAt())) state = "ended";
        else state = "running";
        return new PromotionVO(p.getId(), p.getName(), p.getType(), p.getThresholdAmount(), p.getDiscountAmount(),
                p.getDiscountRate(), p.getScopeType(), JsonUtil.toLongList(p.getScopeIds()), p.getStartAt(), p.getEndAt(),
                p.getStatus(), p.getPriority(), p.getMemberOnly(), p.getRemark(), state, p.getCreatedAt());
    }
}
