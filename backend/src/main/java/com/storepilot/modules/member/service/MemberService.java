package com.storepilot.modules.member.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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
import com.storepilot.modules.member.dto.MemberDtos.*;
import com.storepilot.modules.member.entity.MbrBalanceLog;
import com.storepilot.modules.member.entity.MbrLevel;
import com.storepilot.modules.member.entity.MbrMember;
import com.storepilot.modules.member.entity.MbrPointsLog;
import com.storepilot.modules.member.mapper.MbrBalanceLogMapper;
import com.storepilot.modules.member.mapper.MbrLevelMapper;
import com.storepilot.modules.member.mapper.MbrMemberMapper;
import com.storepilot.modules.member.mapper.MbrPointsLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MemberService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final MbrLevelMapper levelMapper;
    private final MbrMemberMapper memberMapper;
    private final MbrPointsLogMapper pointsLogMapper;
    private final MbrBalanceLogMapper balanceLogMapper;
    private final FinPaymentRecordMapper paymentRecordMapper;
    private final StoreScopeService storeScope;

    // ==================== 等级 ====================

    public List<LevelVO> levels() {
        Long tenantId = AuthContext.requireTenantId();
        List<MbrLevel> levels = levelMapper.selectList(new LambdaQueryWrapper<MbrLevel>()
                .eq(MbrLevel::getTenantId, tenantId).orderByAsc(MbrLevel::getSort).orderByAsc(MbrLevel::getMinPoints));
        Map<Long, Long> counts = memberMapper.selectList(new LambdaQueryWrapper<MbrMember>()
                        .eq(MbrMember::getTenantId, tenantId).isNull(MbrMember::getDeletedAt)).stream()
                .collect(Collectors.groupingBy(m -> m.getLevelId() == null ? 0L : m.getLevelId(), Collectors.counting()));
        return levels.stream().map(l -> new LevelVO(l.getId(), l.getName(), l.getMinPoints(), l.getDiscount(), l.getPointsRate(),
                l.getIsDefault(), l.getSort(), counts.getOrDefault(l.getId(), 0L))).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public LevelVO saveLevel(Long id, LevelReq req) {
        Long tenantId = AuthContext.requireTenantId();
        String name = req.name().trim();
        long dup = levelMapper.selectCount(new LambdaQueryWrapper<MbrLevel>().eq(MbrLevel::getTenantId, tenantId)
                .eq(MbrLevel::getName, name).ne(id != null, MbrLevel::getId, id));
        if (dup > 0) throw BizException.conflict("等级名称已存在");
        MbrLevel l = id == null ? new MbrLevel() : levelMapper.selectById(id);
        if (l == null || (id != null && !tenantId.equals(l.getTenantId()))) throw BizException.notFound("会员等级不存在");
        l.setTenantId(tenantId);
        l.setName(name);
        l.setMinPoints(req.minPoints());
        l.setDiscount(req.discount());
        l.setPointsRate(req.pointsRate());
        l.setSort(req.sort() == null ? 0 : req.sort());
        if (id == null) {
            if (l.getIsDefault() == null) l.setIsDefault(false);
            levelMapper.insert(l);
        } else {
            levelMapper.updateById(l);
        }
        return new LevelVO(l.getId(), l.getName(), l.getMinPoints(), l.getDiscount(), l.getPointsRate(), l.getIsDefault(),
                l.getSort(), 0);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteLevel(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        MbrLevel l = levelMapper.selectById(id);
        if (l == null || !tenantId.equals(l.getTenantId())) throw BizException.notFound("会员等级不存在");
        if (Boolean.TRUE.equals(l.getIsDefault())) throw BizException.business("默认等级不能删除");
        long cnt = memberMapper.selectCount(new LambdaQueryWrapper<MbrMember>()
                .eq(MbrMember::getTenantId, tenantId).eq(MbrMember::getLevelId, id).isNull(MbrMember::getDeletedAt));
        if (cnt > 0) throw BizException.business("该等级下仍有 " + cnt + " 位会员，无法删除");
        long levels = levelMapper.selectCount(new LambdaQueryWrapper<MbrLevel>().eq(MbrLevel::getTenantId, tenantId));
        if (levels <= 1) throw BizException.business("至少保留一个会员等级");
        levelMapper.deleteById(id);
    }

    // ==================== 会员 ====================

    public PageResult<MemberVO> listMembers(String keyword, Long levelId, String status, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<MbrMember> w = new LambdaQueryWrapper<>();
        w.eq(MbrMember::getTenantId, tenantId).isNull(MbrMember::getDeletedAt);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            w.and(q -> q.like(MbrMember::getName, kw).or().like(MbrMember::getPhone, kw).or().like(MbrMember::getMemberNo, kw));
        }
        if (levelId != null) w.eq(MbrMember::getLevelId, levelId);
        if (status != null && !status.isBlank()) w.eq(MbrMember::getStatus, status);
        w.orderByDesc(MbrMember::getId);
        Page<MbrMember> page = memberMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), w);
        Map<Long, MbrLevel> levelMap = levelMapper.selectList(new LambdaQueryWrapper<MbrLevel>().eq(MbrLevel::getTenantId, tenantId))
                .stream().collect(Collectors.toMap(MbrLevel::getId, l -> l));
        return new PageResult<>(page.getRecords().stream().map(m -> toVO(m, levelMap.get(m.getLevelId()))).toList(),
                page.getTotal(), page.getCurrent(), page.getSize());
    }

    /** POS 快速检索会员（手机号/姓名/会员编号） */
    public List<MemberVO> lookup(String keyword) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<MbrMember> w = new LambdaQueryWrapper<>();
        w.eq(MbrMember::getTenantId, tenantId).isNull(MbrMember::getDeletedAt).eq(MbrMember::getStatus, "active");
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            w.and(q -> q.like(MbrMember::getPhone, kw).or().like(MbrMember::getName, kw).or().like(MbrMember::getMemberNo, kw));
        }
        w.orderByDesc(MbrMember::getLastVisitAt).orderByDesc(MbrMember::getId).last("LIMIT 20");
        List<MbrMember> list = memberMapper.selectList(w);
        Map<Long, MbrLevel> levelMap = levelMapper.selectList(new LambdaQueryWrapper<MbrLevel>().eq(MbrLevel::getTenantId, tenantId))
                .stream().collect(Collectors.toMap(MbrLevel::getId, l -> l));
        return list.stream().map(m -> toVO(m, levelMap.get(m.getLevelId()))).toList();
    }

    public MemberVO getMember(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        MbrMember m = requireMember(tenantId, id);
        return toVO(m, levelMapper.selectById(m.getLevelId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public MemberVO createMember(MemberReq req) {
        Long tenantId = AuthContext.requireTenantId();
        String phone = req.phone().trim();
        long dup = memberMapper.selectCount(new LambdaQueryWrapper<MbrMember>().eq(MbrMember::getTenantId, tenantId).eq(MbrMember::getPhone, phone));
        if (dup > 0) throw BizException.conflict("该手机号已注册会员");
        MbrMember m = new MbrMember();
        m.setTenantId(tenantId);
        m.setMemberNo(OrderNoGenerator.next("M"));
        applyReq(m, req);
        MbrLevel level = resolveLevel(tenantId, req.levelId());
        m.setLevelId(level.getId());
        m.setPoints(0);
        m.setBalance(NumUtil.money(ZERO));
        m.setTotalConsumed(NumUtil.money(ZERO));
        m.setOrderCount(0);
        m.setTags(req.tags() == null ? "[]" : JsonUtil.toJson(req.tags()));
        m.setStatus("active");
        m.setRegisteredStoreId(storeScope.accessibleStoreIds().isEmpty() ? null : storeScope.defaultStoreId());
        memberMapper.insert(m);
        return toVO(m, level);
    }

    @Transactional(rollbackFor = Exception.class)
    public MemberVO updateMember(Long id, MemberReq req) {
        Long tenantId = AuthContext.requireTenantId();
        MbrMember m = requireMember(tenantId, id);
        String phone = req.phone().trim();
        long dup = memberMapper.selectCount(new LambdaQueryWrapper<MbrMember>().eq(MbrMember::getTenantId, tenantId)
                .eq(MbrMember::getPhone, phone).ne(MbrMember::getId, id));
        if (dup > 0) throw BizException.conflict("该手机号已被其他会员使用");
        applyReq(m, req);
        MbrLevel level = req.levelId() == null ? levelMapper.selectById(m.getLevelId()) : resolveLevel(tenantId, req.levelId());
        m.setLevelId(level.getId());
        m.setTags(req.tags() == null ? "[]" : JsonUtil.toJson(req.tags()));
        memberMapper.updateById(m);
        return toVO(m, level);
    }

    @Transactional(rollbackFor = Exception.class)
    public MemberVO updateStatus(Long id, String status) {
        Long tenantId = AuthContext.requireTenantId();
        MbrMember m = requireMember(tenantId, id);
        m.setStatus(status);
        memberMapper.updateById(m);
        return toVO(m, levelMapper.selectById(m.getLevelId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public MemberVO adjustPoints(Long id, PointsAdjustReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        if (req.points() == 0) throw BizException.badRequest("调整积分不能为 0");
        lockMember(tenantId, id);
        MbrMember m = requireMember(tenantId, id);
        int before = m.getPoints() == null ? 0 : m.getPoints();
        int after = before + req.points();
        if (after < 0) throw BizException.business("调整后积分不能为负，当前积分 " + before);
        MbrPointsLog log = new MbrPointsLog();
        log.setTenantId(tenantId);
        log.setMemberId(id);
        log.setType("adjust");
        log.setPoints(req.points());
        log.setBeforePoints(before);
        log.setAfterPoints(after);
        log.setRemark(req.remark());
        log.setOperatorId(user.getUserId());
        log.setOperatorName(user.getName());
        pointsLogMapper.insert(log);
        m.setPoints(after);
        memberMapper.updateById(m);
        return toVO(m, levelMapper.selectById(m.getLevelId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public MemberVO adjustBalance(Long id, BalanceAdjustReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        BigDecimal amount = NumUtil.money(req.amount());
        if (amount.compareTo(ZERO) == 0) throw BizException.badRequest("调整金额不能为 0");
        lockMember(tenantId, id);
        MbrMember m = requireMember(tenantId, id);
        BigDecimal before = NumUtil.nz(m.getBalance());
        BigDecimal after = NumUtil.money(before.add(amount));
        if (after.compareTo(ZERO) < 0) throw BizException.business("调整后余额不能为负，当前余额 " + NumUtil.money(before).toPlainString() + " 元");
        MbrBalanceLog log = new MbrBalanceLog();
        log.setTenantId(tenantId);
        log.setMemberId(id);
        log.setType("adjust");
        log.setAmount(amount);
        log.setBeforeBalance(before);
        log.setAfterBalance(after);
        log.setRemark(req.remark());
        log.setOperatorId(user.getUserId());
        log.setOperatorName(user.getName());
        balanceLogMapper.insert(log);
        m.setBalance(after);
        memberMapper.updateById(m);
        return toVO(m, levelMapper.selectById(m.getLevelId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public MemberVO recharge(Long id, RechargeReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        BigDecimal amount = NumUtil.money(req.amount());
        if (amount.compareTo(ZERO) <= 0) throw BizException.badRequest("充值金额必须大于 0");
        String method = req.method() == null || req.method().isBlank() ? "cash" : req.method();
        String methodName = switch (method) {
            case "cash" -> "现金";
            case "wechat" -> "微信支付";
            case "alipay" -> "支付宝";
            case "bank_card" -> "银行卡";
            default -> method;
        };
        if (storeScope.accessibleStoreIds().isEmpty()) throw BizException.forbidden("当前账号未授权任何门店，无法充值");
        Long storeId = storeScope.defaultStoreId();
        lockMember(tenantId, id);
        MbrMember m = requireMember(tenantId, id);
        if (!"active".equals(m.getStatus())) throw BizException.business("会员已停用，无法充值");
        BigDecimal before = NumUtil.nz(m.getBalance());
        BigDecimal after = NumUtil.money(before.add(amount));
        String bizNo = OrderNoGenerator.next("RC");
        MbrBalanceLog log = new MbrBalanceLog();
        log.setTenantId(tenantId);
        log.setMemberId(id);
        log.setType("recharge");
        log.setAmount(amount);
        log.setBeforeBalance(before);
        log.setAfterBalance(after);
        log.setRemark(req.remark() == null ? "储值充值" : req.remark());
        log.setOperatorId(user.getUserId());
        log.setOperatorName(user.getName());
        balanceLogMapper.insert(log);
        m.setBalance(after);
        memberMapper.updateById(m);

        FinPaymentRecord rec = new FinPaymentRecord();
        rec.setTenantId(tenantId);
        rec.setStoreId(storeId);
        rec.setBizNo(bizNo);
        rec.setBizType("recharge");
        rec.setMethod(method);
        rec.setMethodName(methodName);
        rec.setDirection("in");
        rec.setAmount(amount);
        rec.setOperatorId(user.getUserId());
        rec.setOperatorName(user.getName());
        rec.setRemark("会员 " + m.getMemberNo() + " 储值充值（线下记账）");
        rec.setOccurredAt(LocalDateTime.now());
        paymentRecordMapper.insert(rec);
        return toVO(m, levelMapper.selectById(m.getLevelId()));
    }

    public PageResult<PointsLogVO> pointsLogs(Long memberId, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        requireMember(tenantId, memberId);
        Page<MbrPointsLog> page = pointsLogMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()),
                new LambdaQueryWrapper<MbrPointsLog>().eq(MbrPointsLog::getTenantId, tenantId)
                        .eq(MbrPointsLog::getMemberId, memberId).orderByDesc(MbrPointsLog::getId));
        return new PageResult<>(page.getRecords().stream().map(l -> new PointsLogVO(l.getId(), l.getType(), l.getPoints(),
                l.getBeforePoints(), l.getAfterPoints(), l.getOrderId(), l.getRefundId(), l.getRemark(), l.getOperatorName(),
                l.getCreatedAt())).toList(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    public PageResult<BalanceLogVO> balanceLogs(Long memberId, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        requireMember(tenantId, memberId);
        Page<MbrBalanceLog> page = balanceLogMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()),
                new LambdaQueryWrapper<MbrBalanceLog>().eq(MbrBalanceLog::getTenantId, tenantId)
                        .eq(MbrBalanceLog::getMemberId, memberId).orderByDesc(MbrBalanceLog::getId));
        return new PageResult<>(page.getRecords().stream().map(l -> new BalanceLogVO(l.getId(), l.getType(), l.getAmount(),
                l.getBeforeBalance(), l.getAfterBalance(), l.getOrderId(), l.getRemark(), l.getOperatorName(),
                l.getCreatedAt())).toList(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    // ==================== 内部辅助 ====================

    private void lockMember(Long tenantId, Long id) {
        MbrMember locked = memberMapper.selectForUpdate(id, tenantId);
        if (locked == null || locked.getDeletedAt() != null) throw BizException.notFound("会员不存在");
    }

    private MbrMember requireMember(Long tenantId, Long id) {
        MbrMember m = memberMapper.selectById(id);
        if (m == null || !tenantId.equals(m.getTenantId()) || m.getDeletedAt() != null) throw BizException.notFound("会员不存在");
        return m;
    }

    private MbrLevel resolveLevel(Long tenantId, Long levelId) {
        if (levelId != null) {
            MbrLevel l = levelMapper.selectById(levelId);
            if (l == null || !tenantId.equals(l.getTenantId())) throw BizException.badRequest("会员等级不存在");
            return l;
        }
        MbrLevel def = levelMapper.selectOne(new LambdaQueryWrapper<MbrLevel>().eq(MbrLevel::getTenantId, tenantId)
                .eq(MbrLevel::getIsDefault, true).orderByAsc(MbrLevel::getSort).last("LIMIT 1"));
        if (def != null) return def;
        List<MbrLevel> all = levelMapper.selectList(new LambdaQueryWrapper<MbrLevel>().eq(MbrLevel::getTenantId, tenantId)
                .orderByAsc(MbrLevel::getSort).orderByAsc(MbrLevel::getMinPoints));
        if (all.isEmpty()) throw BizException.business("尚未配置会员等级，请先创建等级");
        return all.get(0);
    }

    private void applyReq(MbrMember m, MemberReq req) {
        m.setName(req.name().trim());
        m.setPhone(req.phone().trim());
        m.setGender(req.gender() == null ? "unknown" : req.gender());
        m.setBirthday(req.birthday());
        m.setRemark(req.remark());
    }

    private MemberVO toVO(MbrMember m, MbrLevel level) {
        List<String> tags = new ArrayList<>();
        for (Object o : JsonUtil.toList(m.getTags())) {
            if (o != null) tags.add(String.valueOf(o));
        }
        return new MemberVO(m.getId(), m.getMemberNo(), m.getName(), m.getPhone(), m.getGender(), m.getBirthday(), m.getLevelId(),
                level == null ? null : level.getName(), level == null ? null : level.getDiscount(), m.getPoints(), m.getBalance(),
                m.getTotalConsumed(), m.getOrderCount(), m.getLastVisitAt(), tags, m.getRemark(), m.getStatus(),
                m.getRegisteredStoreId(), m.getCreatedAt());
    }
}
