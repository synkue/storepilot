package com.storepilot.modules.tenant.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.util.JsonUtil;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.system.entity.AudOperationLog;
import com.storepilot.modules.system.entity.SysUser;
import com.storepilot.modules.system.mapper.AudOperationLogMapper;
import com.storepilot.modules.system.mapper.SysUserMapper;
import com.storepilot.modules.tenant.dto.PlatformDtos.*;
import com.storepilot.modules.tenant.dto.TenantDtos.PlanReq;
import com.storepilot.modules.tenant.dto.TenantDtos.TenantInfoVO;
import com.storepilot.modules.tenant.entity.TntPlan;
import com.storepilot.modules.tenant.entity.TntSubscription;
import com.storepilot.modules.tenant.entity.TntTenant;
import com.storepilot.modules.tenant.mapper.TntPlanMapper;
import com.storepilot.modules.tenant.mapper.TntSubscriptionMapper;
import com.storepilot.modules.tenant.mapper.TntTenantMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PlatformService {

    private final TntPlanMapper planMapper;
    private final TntTenantMapper tenantMapper;
    private final TntSubscriptionMapper subscriptionMapper;
    private final OrgStoreMapper storeMapper;
    private final SysUserMapper userMapper;
    private final AudOperationLogMapper auditMapper;
    private final TenantService tenantService;

    public List<PlanVO> listPlans() {
        List<TntPlan> plans = planMapper.selectList(new LambdaQueryWrapper<TntPlan>().orderByAsc(TntPlan::getSort).orderByAsc(TntPlan::getId));
        Map<Long, Long> counts = new HashMap<>();
        for (TntTenant t : tenantMapper.selectList(new LambdaQueryWrapper<TntTenant>().isNull(TntTenant::getDeletedAt))) {
            if (t.getPlanId() != null) counts.merge(t.getPlanId(), 1L, Long::sum);
        }
        return plans.stream().map(p -> toPlanVO(p, counts.getOrDefault(p.getId(), 0L))).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public PlanVO savePlan(Long id, PlanReq req) {
        TntPlan existing = planMapper.selectOne(new LambdaQueryWrapper<TntPlan>().eq(TntPlan::getCode, req.code()).last("limit 1"));
        if (existing != null && !existing.getId().equals(id)) {
            throw BizException.conflict("套餐编码已存在");
        }
        TntPlan p = id == null ? new TntPlan() : planMapper.selectById(id);
        if (p == null) throw BizException.notFound("套餐不存在");
        p.setCode(req.code());
        p.setName(req.name());
        p.setDescription(req.description());
        p.setPriceMonthly(req.priceMonthly());
        p.setPriceYearly(req.priceYearly());
        p.setTrialDays(req.trialDays());
        p.setMaxStores(req.maxStores());
        p.setMaxUsers(req.maxUsers());
        p.setFeatures(JsonUtil.toJson(req.features() == null ? List.of() : req.features()));
        p.setIsActive(req.isActive() == null ? Boolean.TRUE : req.isActive());
        p.setSort(req.sort() == null ? 0 : req.sort());
        if (id == null) {
            planMapper.insert(p);
        } else {
            planMapper.updateById(p);
        }
        long cnt = tenantMapper.selectCount(new LambdaQueryWrapper<TntTenant>().eq(TntTenant::getPlanId, p.getId()).isNull(TntTenant::getDeletedAt));
        return toPlanVO(p, cnt);
    }

    @Transactional(rollbackFor = Exception.class)
    public PlanVO togglePlan(Long id, Boolean active) {
        TntPlan p = planMapper.selectById(id);
        if (p == null) throw BizException.notFound("套餐不存在");
        p.setIsActive(Boolean.TRUE.equals(active));
        planMapper.updateById(p);
        long cnt = tenantMapper.selectCount(new LambdaQueryWrapper<TntTenant>().eq(TntTenant::getPlanId, id).isNull(TntTenant::getDeletedAt));
        return toPlanVO(p, cnt);
    }

    private PlanVO toPlanVO(TntPlan p, long tenantCount) {
        List<String> features = new ArrayList<>();
        try {
            features = JsonUtil.mapper().readValue(p.getFeatures(), new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
        } catch (Exception ignored) {
        }
        return new PlanVO(p.getId(), p.getCode(), p.getName(), p.getDescription(), p.getPriceMonthly(), p.getPriceYearly(),
                p.getTrialDays(), p.getMaxStores(), p.getMaxUsers(), features, p.getIsActive(), p.getSort(), tenantCount);
    }

    public PageResult<TenantInfoVO> listTenants(String keyword, String status, PageQuery pq) {
        LambdaQueryWrapper<TntTenant> qw = new LambdaQueryWrapper<TntTenant>()
                .isNull(TntTenant::getDeletedAt)
                .and(keyword != null && !keyword.isBlank(), w -> w.like(TntTenant::getName, keyword.trim())
                        .or().like(TntTenant::getCode, keyword.trim())
                        .or().like(TntTenant::getContactName, keyword.trim()))
                .orderByDesc(TntTenant::getCreatedAt);
        if (status != null && !status.isBlank()) {
            qw.eq(TntTenant::getStatus, status);
        }
        Page<TntTenant> p = tenantMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        List<TenantInfoVO> items = p.getRecords().stream().map(t -> tenantService.info(t.getId())).toList();
        if (status != null && !status.isBlank() && Set.of("active", "trial", "expired").contains(status)) {
            // 按有效状态过滤（试用到期/订阅到期会在展示时归为 expired）
            items = items.stream().filter(i -> status.equals(i.effectiveStatus())).toList();
        }
        return PageResult.of(items, p.getTotal(), p.getCurrent(), p.getSize());
    }

    public PlatformDashboard dashboard() {
        List<TntTenant> tenants = tenantMapper.selectList(new LambdaQueryWrapper<TntTenant>().isNull(TntTenant::getDeletedAt));
        LocalDateTime now = LocalDateTime.now();
        long active = 0, trial = 0, suspended = 0, expired = 0;
        Map<Long, Long> planCounts = new HashMap<>();
        for (TntTenant t : tenants) {
            String eff = tenantService.effectiveStatus(t);
            switch (eff) {
                case "active" -> active++;
                case "trial" -> trial++;
                case "suspended", "cancelled" -> suspended++;
                default -> expired++;
            }
            if (t.getPlanId() != null) planCounts.merge(t.getPlanId(), 1L, Long::sum);
        }
        long totalStores = storeMapper.selectCount(new LambdaQueryWrapper<OrgStore>().isNull(OrgStore::getDeletedAt));
        long totalUsers = userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getIsPlatformAdmin, false).isNull(SysUser::getDeletedAt));
        List<TntPlan> plans = planMapper.selectList(new LambdaQueryWrapper<TntPlan>().orderByAsc(TntPlan::getSort));
        Map<Long, TntPlan> planMap = plans.stream().collect(Collectors.toMap(TntPlan::getId, p -> p));

        List<TntSubscription> subs = subscriptionMapper.selectList(new LambdaQueryWrapper<TntSubscription>().orderByDesc(TntSubscription::getCreatedAt));
        BigDecimal collected = BigDecimal.ZERO, pending = BigDecimal.ZERO;
        long activeSubs = 0;
        for (TntSubscription s : subs) {
            if ("offline_paid".equals(s.getPaymentStatus())) collected = collected.add(s.getAmount());
            if ("pending".equals(s.getPaymentStatus())) pending = pending.add(s.getAmount());
            if ("active".equals(s.getStatus())) activeSubs++;
        }
        // 月度经常性收入估算：有效租户按套餐月付价汇总
        BigDecimal mrr = BigDecimal.ZERO;
        for (TntTenant t : tenants) {
            String eff = tenantService.effectiveStatus(t);
            if ("active".equals(eff) || "trial".equals(eff)) {
                TntPlan plan = planMap.get(t.getPlanId());
                if (plan != null && !"basic".equals(plan.getCode())) mrr = mrr.add(plan.getPriceMonthly());
            }
        }

        List<Map<String, Object>> planDist = plans.stream().map(p -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("planId", p.getId());
            m.put("planName", p.getName());
            m.put("code", p.getCode());
            m.put("count", planCounts.getOrDefault(p.getId(), 0L));
            return m;
        }).toList();

        List<Map<String, Object>> recentTenants = tenants.stream()
                .sorted(Comparator.comparing(TntTenant::getCreatedAt).reversed()).limit(6).map(t -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", t.getId());
                    m.put("code", t.getCode());
                    m.put("name", t.getName());
                    m.put("status", t.getStatus());
                    m.put("effectiveStatus", tenantService.effectiveStatus(t));
                    TntPlan p = planMap.get(t.getPlanId());
                    m.put("planName", p == null ? "-" : p.getName());
                    m.put("createdAt", t.getCreatedAt());
                    m.put("planExpiresAt", t.getPlanExpiresAt());
                    m.put("trialEndsAt", t.getTrialEndsAt());
                    return m;
                }).toList();

        Map<Long, String> tenantNames = tenants.stream().collect(Collectors.toMap(TntTenant::getId, TntTenant::getName));
        List<Map<String, Object>> recentSubs = subs.stream().limit(6).map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("tenantId", s.getTenantId());
            m.put("tenantName", tenantNames.getOrDefault(s.getTenantId(), "已删除租户"));
            TntPlan p = planMap.get(s.getPlanId());
            m.put("planName", p == null ? "-" : p.getName());
            m.put("amount", s.getAmount());
            m.put("paymentStatus", s.getPaymentStatus());
            m.put("status", s.getStatus());
            m.put("startAt", s.getStartAt());
            m.put("endAt", s.getEndAt());
            m.put("createdAt", s.getCreatedAt());
            return m;
        }).toList();

        List<Map<String, Object>> growth = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            YearMonth ym = YearMonth.from(now).minusMonths(i);
            long cnt = tenants.stream().filter(t -> YearMonth.from(t.getCreatedAt()).equals(ym)).count();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("month", ym.toString());
            m.put("count", cnt);
            growth.add(m);
        }

        return new PlatformDashboard(tenants.size(), active, trial, suspended, expired, totalStores, totalUsers, plans.size(),
                activeSubs, collected, pending, mrr, planDist, recentTenants, recentSubs, growth);
    }

    public PageResult<AuditLogVO> auditLogs(String keyword, String module, PageQuery pq) {
        LambdaQueryWrapper<AudOperationLog> qw = new LambdaQueryWrapper<AudOperationLog>()
                .like(keyword != null && !keyword.isBlank(), AudOperationLog::getSummary, keyword)
                .eq(module != null && !module.isBlank(), AudOperationLog::getModule, module)
                .orderByDesc(AudOperationLog::getCreatedAt);
        Page<AudOperationLog> p = auditMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        Map<Long, String> tenantNames = tenantMapper.selectList(null).stream().collect(Collectors.toMap(TntTenant::getId, TntTenant::getName));
        List<AuditLogVO> items = p.getRecords().stream().map(l -> new AuditLogVO(l.getId(), l.getTenantId(),
                l.getTenantId() == null ? null : tenantNames.get(l.getTenantId()), l.getUserId(), l.getUsername(), l.getModule(),
                l.getAction(), l.getSummary(), l.getMethod(), l.getPath(), l.getTargetType(), l.getTargetId(), l.getDetail(),
                l.getIp(), l.getSuccess(), l.getCreatedAt())).toList();
        return PageResult.of(items, p.getTotal(), p.getCurrent(), p.getSize());
    }
}
