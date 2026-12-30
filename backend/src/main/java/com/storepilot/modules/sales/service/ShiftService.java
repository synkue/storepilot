package com.storepilot.modules.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.common.security.StoreScopeService;
import com.storepilot.common.util.NumUtil;
import com.storepilot.common.util.OrderNoGenerator;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.sales.dto.SalesDtos.ShiftCloseReq;
import com.storepilot.modules.sales.dto.SalesDtos.ShiftOpenReq;
import com.storepilot.modules.sales.dto.SalesDtos.ShiftVO;
import com.storepilot.modules.sales.entity.SaleOrder;
import com.storepilot.modules.sales.entity.SalePayment;
import com.storepilot.modules.sales.entity.SaleRefund;
import com.storepilot.modules.sales.entity.SaleRefundPayment;
import com.storepilot.modules.sales.entity.SaleShift;
import com.storepilot.modules.sales.mapper.SaleOrderMapper;
import com.storepilot.modules.sales.mapper.SalePaymentMapper;
import com.storepilot.modules.sales.mapper.SaleRefundMapper;
import com.storepilot.modules.sales.mapper.SaleRefundPaymentMapper;
import com.storepilot.modules.sales.mapper.SaleShiftMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ShiftService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final SaleShiftMapper shiftMapper;
    private final SaleOrderMapper orderMapper;
    private final SalePaymentMapper paymentMapper;
    private final SaleRefundMapper refundMapper;
    private final SaleRefundPaymentMapper refundPaymentMapper;
    private final OrgStoreMapper storeMapper;
    private final StoreScopeService storeScope;

    private record Stats(int orderCount, BigDecimal salesAmount, BigDecimal cashSales, int refundCount,
                         BigDecimal refundAmount, BigDecimal cashRefund) {}

    /** 收银时若无当班班次则自动开班（备用金 0），也可通过开班接口显式录入备用金 */
    public SaleShift ensureOpenShift(Long tenantId, Long storeId, LoginUser user) {
        SaleShift open = findOpen(tenantId, storeId, user.getUserId());
        if (open != null) return open;
        SaleShift s = new SaleShift();
        s.setTenantId(tenantId);
        s.setStoreId(storeId);
        s.setShiftNo(OrderNoGenerator.next("SH"));
        s.setCashierId(user.getUserId());
        s.setCashierName(user.getName());
        s.setStatus("open");
        s.setOpeningCash(NumUtil.money(ZERO));
        s.setStartedAt(LocalDateTime.now());
        s.setOrderCount(0);
        s.setSalesAmount(NumUtil.money(ZERO));
        s.setRefundAmount(NumUtil.money(ZERO));
        s.setRefundCount(0);
        s.setCashSales(NumUtil.money(ZERO));
        s.setCashRefund(NumUtil.money(ZERO));
        s.setExpectedCash(NumUtil.money(ZERO));
        shiftMapper.insert(s);
        return s;
    }

    @Transactional(rollbackFor = Exception.class)
    public ShiftVO open(ShiftOpenReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        Long storeId = storeScope.requireStore(req.storeId());
        SaleShift exist = findOpen(tenantId, storeId, user.getUserId());
        if (exist != null) throw BizException.conflict("当前门店已有未交班的班次，请先交班");
        SaleShift s = new SaleShift();
        s.setTenantId(tenantId);
        s.setStoreId(storeId);
        s.setShiftNo(OrderNoGenerator.next("SH"));
        s.setCashierId(user.getUserId());
        s.setCashierName(user.getName());
        s.setStatus("open");
        s.setOpeningCash(NumUtil.money(req.openingCash() == null ? ZERO : req.openingCash()));
        s.setStartedAt(LocalDateTime.now());
        s.setOrderCount(0);
        s.setSalesAmount(NumUtil.money(ZERO));
        s.setRefundAmount(NumUtil.money(ZERO));
        s.setRefundCount(0);
        s.setCashSales(NumUtil.money(ZERO));
        s.setCashRefund(NumUtil.money(ZERO));
        s.setExpectedCash(s.getOpeningCash());
        shiftMapper.insert(s);
        return toVO(s, storeName(s.getStoreId()), true, s.getOpeningCash(), ZERO, ZERO);
    }

    public ShiftVO current(Long storeId) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        Long sid = storeId == null ? storeScope.defaultStoreId() : storeScope.requireStore(storeId);
        SaleShift s = findOpen(tenantId, sid, user.getUserId());
        if (s == null) return null;
        return liveVO(s);
    }

    @Transactional(rollbackFor = Exception.class)
    public ShiftVO close(Long id, ShiftCloseReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        SaleShift s = shiftMapper.selectById(id);
        if (s == null || !tenantId.equals(s.getTenantId())) throw BizException.notFound("班次不存在");
        if (!storeScope.canAccessStore(s.getStoreId())) throw BizException.forbidden("无权访问该门店班次");
        if (!"open".equals(s.getStatus())) throw BizException.conflict("该班次已交班，不能重复交班");
        if (!s.getCashierId().equals(user.getUserId()) && !isTenantAdmin(user)) {
            throw BizException.forbidden("只能由当班收银员本人交班");
        }
        LocalDateTime now = LocalDateTime.now();
        Stats st = computeStats(s, now);
        BigDecimal actual = NumUtil.money(req.actualCash());
        BigDecimal expected = NumUtil.money(NumUtil.nz(s.getOpeningCash()).add(st.cashSales()).subtract(st.cashRefund()));
        BigDecimal diff = NumUtil.money(actual.subtract(expected));
        int updated = shiftMapper.update(null, new LambdaUpdateWrapper<SaleShift>()
                .eq(SaleShift::getId, id).eq(SaleShift::getTenantId, tenantId).eq(SaleShift::getStatus, "open")
                .set(SaleShift::getStatus, "closed")
                .set(SaleShift::getEndedAt, now)
                .set(SaleShift::getOrderCount, st.orderCount())
                .set(SaleShift::getSalesAmount, NumUtil.money(st.salesAmount()))
                .set(SaleShift::getRefundAmount, NumUtil.money(st.refundAmount()))
                .set(SaleShift::getRefundCount, st.refundCount())
                .set(SaleShift::getCashSales, NumUtil.money(st.cashSales()))
                .set(SaleShift::getCashRefund, NumUtil.money(st.cashRefund()))
                .set(SaleShift::getExpectedCash, expected)
                .set(SaleShift::getActualCash, actual)
                .set(SaleShift::getCashDiff, diff)
                .set(SaleShift::getRemark, req.remark()));
        if (updated != 1) throw BizException.conflict("该班次已交班，不能重复交班");
        SaleShift closed = shiftMapper.selectById(id);
        return new ShiftVO(closed.getId(), closed.getShiftNo(), closed.getStoreId(), storeName(closed.getStoreId()),
                closed.getCashierId(), closed.getCashierName(), closed.getStatus(), closed.getOpeningCash(),
                closed.getStartedAt(), closed.getEndedAt(), closed.getOrderCount(), closed.getSalesAmount(),
                closed.getRefundAmount(), closed.getRefundCount(), closed.getCashSales(), closed.getCashRefund(),
                closed.getExpectedCash(), closed.getActualCash(), closed.getCashDiff(), closed.getRemark(), false);
    }

    public PageResult<ShiftVO> list(Long storeId, String status, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<SaleShift> w = new LambdaQueryWrapper<>();
        w.eq(SaleShift::getTenantId, tenantId);
        if (storeId != null) {
            w.eq(SaleShift::getStoreId, storeScope.requireStore(storeId));
        } else {
            List<Long> ids = storeScope.accessibleStoreIds();
            if (ids.isEmpty()) return new PageResult<>(List.of(), 0, pq.safePage(), pq.safePageSize());
            w.in(SaleShift::getStoreId, ids);
        }
        if (status != null && !status.isBlank()) w.eq(SaleShift::getStatus, status);
        w.orderByDesc(SaleShift::getId);
        Page<SaleShift> page = shiftMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), w);
        List<ShiftVO> items = page.getRecords().stream().map(s -> "open".equals(s.getStatus()) ? liveVO(s) : toVO(s, storeName(s.getStoreId()), false, ZERO, ZERO, ZERO)).toList();
        return new PageResult<>(items, page.getTotal(), page.getCurrent(), page.getSize());
    }

    private SaleShift findOpen(Long tenantId, Long storeId, Long cashierId) {
        return shiftMapper.selectOne(new LambdaQueryWrapper<SaleShift>()
                .eq(SaleShift::getTenantId, tenantId).eq(SaleShift::getStoreId, storeId)
                .eq(SaleShift::getCashierId, cashierId).eq(SaleShift::getStatus, "open")
                .orderByDesc(SaleShift::getId).last("LIMIT 1"));
    }

    private ShiftVO liveVO(SaleShift s) {
        LocalDateTime now = LocalDateTime.now();
        Stats st = computeStats(s, now);
        BigDecimal expected = NumUtil.money(NumUtil.nz(s.getOpeningCash()).add(st.cashSales()).subtract(st.cashRefund()));
        return toVO(s, storeName(s.getStoreId()), true, expected, ZERO, ZERO, st);
    }

    private ShiftVO toVO(SaleShift s, String storeName, boolean live, BigDecimal expectedCash, BigDecimal actualCash, BigDecimal cashDiff) {
        return new ShiftVO(s.getId(), s.getShiftNo(), s.getStoreId(), storeName, s.getCashierId(), s.getCashierName(), s.getStatus(),
                s.getOpeningCash(), s.getStartedAt(), s.getEndedAt(), s.getOrderCount(), s.getSalesAmount(), s.getRefundAmount(),
                s.getRefundCount(), s.getCashSales(), s.getCashRefund(), s.getExpectedCash() == null ? expectedCash : s.getExpectedCash(),
                s.getActualCash(), s.getCashDiff(), s.getRemark(), live);
    }

    private ShiftVO toVO(SaleShift s, String storeName, boolean live, BigDecimal expectedCash, BigDecimal actualCash, BigDecimal cashDiff, Stats st) {
        return new ShiftVO(s.getId(), s.getShiftNo(), s.getStoreId(), storeName, s.getCashierId(), s.getCashierName(), s.getStatus(),
                s.getOpeningCash(), s.getStartedAt(), s.getEndedAt(), st.orderCount(), NumUtil.money(st.salesAmount()),
                NumUtil.money(st.refundAmount()), st.refundCount(), NumUtil.money(st.cashSales()), NumUtil.money(st.cashRefund()),
                expectedCash, null, null, s.getRemark(), live);
    }

    private Stats computeStats(SaleShift s, LocalDateTime end) {
        Long tenantId = s.getTenantId();
        List<SaleOrder> orders = orderMapper.selectList(new LambdaQueryWrapper<SaleOrder>()
                .eq(SaleOrder::getTenantId, tenantId).eq(SaleOrder::getShiftId, s.getId()));
        int orderCount = orders.size();
        BigDecimal salesAmount = orders.stream().map(o -> NumUtil.nz(o.getPayableAmount())).reduce(ZERO, BigDecimal::add);
        BigDecimal cashSales = ZERO;
        if (!orders.isEmpty()) {
            List<Long> orderIds = orders.stream().map(SaleOrder::getId).toList();
            List<SalePayment> pays = paymentMapper.selectList(new LambdaQueryWrapper<SalePayment>()
                    .eq(SalePayment::getTenantId, tenantId).in(SalePayment::getOrderId, orderIds).eq(SalePayment::getMethod, "cash"));
            cashSales = pays.stream().map(p -> NumUtil.nz(p.getAmount())).reduce(ZERO, BigDecimal::add);
        }
        List<SaleRefund> refunds = refundMapper.selectList(new LambdaQueryWrapper<SaleRefund>()
                .eq(SaleRefund::getTenantId, tenantId).eq(SaleRefund::getStoreId, s.getStoreId())
                .eq(SaleRefund::getOperatorId, s.getCashierId())
                .ge(SaleRefund::getCreatedAt, s.getStartedAt()).le(SaleRefund::getCreatedAt, end));
        int refundCount = refunds.size();
        BigDecimal refundAmount = refunds.stream().map(r -> NumUtil.nz(r.getAmount())).reduce(ZERO, BigDecimal::add);
        BigDecimal cashRefund = ZERO;
        if (!refunds.isEmpty()) {
            List<Long> refundIds = refunds.stream().map(SaleRefund::getId).toList();
            List<SaleRefundPayment> rps = refundPaymentMapper.selectList(new LambdaQueryWrapper<SaleRefundPayment>()
                    .eq(SaleRefundPayment::getTenantId, tenantId).in(SaleRefundPayment::getRefundId, refundIds)
                    .eq(SaleRefundPayment::getMethod, "cash"));
            cashRefund = rps.stream().map(p -> NumUtil.nz(p.getAmount())).reduce(ZERO, BigDecimal::add);
        }
        return new Stats(orderCount, NumUtil.money(salesAmount), NumUtil.money(cashSales), refundCount,
                NumUtil.money(refundAmount), NumUtil.money(cashRefund));
    }

    private boolean isTenantAdmin(LoginUser user) {
        return user.getPermissions() != null && user.getPermissions().contains("*");
    }

    private String storeName(Long storeId) {
        OrgStore s = storeMapper.selectById(storeId);
        return s == null ? null : s.getName();
    }
}
