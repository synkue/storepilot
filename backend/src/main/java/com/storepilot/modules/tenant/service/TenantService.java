package com.storepilot.modules.tenant.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.redis.RedisService;
import com.storepilot.common.security.AuthUserService;
import com.storepilot.common.util.OrderNoGenerator;
import com.storepilot.modules.member.entity.MbrLevel;
import com.storepilot.modules.member.mapper.MbrLevelMapper;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.entity.OrgWarehouse;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.org.mapper.OrgWarehouseMapper;
import com.storepilot.modules.system.entity.*;
import com.storepilot.modules.system.mapper.*;
import com.storepilot.modules.tenant.dto.TenantDtos.*;
import com.storepilot.modules.tenant.entity.TntPlan;
import com.storepilot.modules.tenant.entity.TntSubscription;
import com.storepilot.modules.tenant.entity.TntTenant;
import com.storepilot.modules.tenant.mapper.TntPlanMapper;
import com.storepilot.modules.tenant.mapper.TntSubscriptionMapper;
import com.storepilot.modules.tenant.mapper.TntTenantMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TenantService {

    private final TntTenantMapper tenantMapper;
    private final TntPlanMapper planMapper;
    private final TntSubscriptionMapper subscriptionMapper;
    private final OrgStoreMapper storeMapper;
    private final OrgWarehouseMapper warehouseMapper;
    private final SysRoleMapper roleMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysUserStoreMapper userStoreMapper;
    private final MbrLevelMapper levelMapper;
    private final PasswordEncoder passwordEncoder;
    private final AuthUserService authUserService;
    private final RedisService redis;

    /** 租户初始化角色模板（权限点集中在后端定义） */
    public record RoleTemplate(String code, String name, String description, String dataScope, List<String> perms) {}

    public static final List<RoleTemplate> ROLE_TEMPLATES = List.of(
            new RoleTemplate("tenant_admin", "租户管理员", "拥有租户全部业务权限与全部门店数据权限", "all", List.of("*")),
            new RoleTemplate("store_manager", "店长", "管理本门店商品、采购、库存、收银、会员与报表", "assigned",
                    List.of("dashboard:view", "product:view", "product:manage", "purchase:view", "purchase:manage", "purchase:approve",
                            "inventory:view", "inventory:manage", "inventory:approve", "pos:use", "sale:view", "sale:refund",
                            "sale:shift", "member:view", "member:manage", "marketing:view", "marketing:manage", "report:view",
                            "ai:use", "staff:view", "audit:view")),
            new RoleTemplate("cashier", "收银员", "负责 POS 收银、订单退款、会员查询与交班", "self",
                    List.of("dashboard:view", "product:view", "inventory:view", "pos:use", "sale:view", "sale:refund",
                            "sale:shift", "member:view", "member:manage")),
            new RoleTemplate("warehouse", "库管员", "负责采购入库、库存盘点、调拨与报损报溢", "assigned",
                    List.of("dashboard:view", "product:view", "purchase:view", "purchase:manage", "inventory:view",
                            "inventory:manage", "inventory:approve", "report:view")),
            new RoleTemplate("purchaser", "采购员", "负责供应商与采购单管理、库存查询", "all",
                    List.of("dashboard:view", "product:view", "product:manage", "purchase:view", "purchase:manage",
                            "inventory:view", "report:view", "ai:use"))
    );

    public static final List<MbrLevel> DEFAULT_LEVELS = List.of(
            buildLevel("普通会员", 0, "1.00", "1.00", true, 1),
            buildLevel("银卡会员", 500, "0.98", "1.20", false, 2),
            buildLevel("金卡会员", 2000, "0.95", "1.50", false, 3)
    );

    private static MbrLevel buildLevel(String name, int minPoints, String discount, String rate, boolean def, int sort) {
        MbrLevel l = new MbrLevel();
        l.setName(name);
        l.setMinPoints(minPoints);
        l.setDiscount(new BigDecimal(discount));
        l.setPointsRate(new BigDecimal(rate));
        l.setIsDefault(def);
        l.setSort(sort);
        return l;
    }

    public TntPlan requirePlan(Long planId) {
        TntPlan plan = planMapper.selectById(planId);
        if (plan == null) throw BizException.notFound("套餐不存在");
        return plan;
    }

    public TntTenant requireTenant(Long tenantId) {
        TntTenant t = tenantMapper.selectById(tenantId);
        if (t == null || t.getDeletedAt() != null) throw BizException.notFound("租户不存在");
        return t;
    }

    public String effectiveStatus(TntTenant t) {
        return AuthUserService.effectiveStatus(t, LocalDateTime.now());
    }

    public UsageVO usage(Long tenantId) {
        TntTenant t = requireTenant(tenantId);
        TntPlan plan = t.getPlanId() == null ? null : planMapper.selectById(t.getPlanId());
        long stores = storeMapper.selectCount(new LambdaQueryWrapper<OrgStore>()
                .eq(OrgStore::getTenantId, tenantId).eq(OrgStore::getStatus, "active"));
        long users = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getTenantId, tenantId).eq(SysUser::getStatus, "active"));
        return new UsageVO(stores, plan == null ? 0 : plan.getMaxStores(), users, plan == null ? 0 : plan.getMaxUsers());
    }

    public TenantInfoVO info(Long tenantId) {
        TntTenant t = requireTenant(tenantId);
        TntPlan plan = t.getPlanId() == null ? null : planMapper.selectById(t.getPlanId());
        UsageVO usage = usage(tenantId);
        String eff = effectiveStatus(t);
        LocalDateTime deadline = "trial".equals(eff) || "trial".equals(t.getStatus()) && t.getTrialEndsAt() != null
                ? t.getTrialEndsAt() : t.getPlanExpiresAt();
        Long daysLeft = null;
        if (deadline != null) {
            long hours = Duration.between(LocalDateTime.now(), deadline).toHours();
            daysLeft = hours <= 0 ? 0 : (hours + 23) / 24;
        }
        Map<String, Object> planMap = new LinkedHashMap<>();
        List<String> features = List.of();
        if (plan != null) {
            planMap.put("id", plan.getId());
            planMap.put("code", plan.getCode());
            planMap.put("name", plan.getName());
            planMap.put("priceMonthly", plan.getPriceMonthly());
            planMap.put("priceYearly", plan.getPriceYearly());
            planMap.put("maxStores", plan.getMaxStores());
            planMap.put("maxUsers", plan.getMaxUsers());
            try {
                @SuppressWarnings("unchecked")
                List<String> f = com.storepilot.common.util.JsonUtil.mapper().readValue(plan.getFeatures(), List.class);
                features = f == null ? List.of() : f;
            } catch (Exception ignored) {
            }
            planMap.put("features", features);
        }
        return new TenantInfoVO(t.getId(), t.getCode(), t.getName(), t.getIndustry(), t.getContactName(), t.getContactPhone(),
                t.getContactEmail(), t.getStatus(), eff, t.getPlanId(), plan == null ? null : plan.getName(),
                t.getPlanExpiresAt(), t.getTrialEndsAt(), daysLeft, t.getRemark(), usage, features, planMap, t.getCreatedAt());
    }

    public void assertCanAddStore(Long tenantId) {
        UsageVO u = usage(tenantId);
        if (u.maxStores() > 0 && u.stores() >= u.maxStores()) {
            throw BizException.business("已达到当前套餐门店数量上限（" + u.maxStores() + " 家），请升级套餐");
        }
    }

    public void assertCanAddUser(Long tenantId) {
        UsageVO u = usage(tenantId);
        if (u.maxUsers() > 0 && u.users() >= u.maxUsers()) {
            throw BizException.business("已达到当前套餐员工数量上限（" + u.maxUsers() + " 人），请升级套餐");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public CreateTenantResult createTenant(TenantCreateReq req, Long operatorId) {
        String code = req.code().trim().toLowerCase();
        if (tenantMapper.selectCount(new LambdaQueryWrapper<TntTenant>().eq(TntTenant::getCode, code)) > 0) {
            throw BizException.conflict("租户编码已存在");
        }
        if (userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, req.adminUsername().trim())) > 0) {
            throw BizException.conflict("管理员用户名已被占用");
        }
        TntPlan plan = requirePlan(req.planId());
        if (!Boolean.TRUE.equals(plan.getIsActive())) throw BizException.business("所选套餐已停用");
        LocalDateTime now = LocalDateTime.now();
        boolean paidMode = req.durationMonths() != null && req.durationMonths() > 0;

        TntTenant tenant = new TntTenant();
        tenant.setCode(code);
        tenant.setName(req.name().trim());
        tenant.setIndustry(req.industry());
        tenant.setContactName(req.contactName());
        tenant.setContactPhone(blankToNull(req.contactPhone()));
        tenant.setContactEmail(blankToNull(req.contactEmail()));
        tenant.setPlanId(plan.getId());
        tenant.setRemark(req.remark());
        if (paidMode) {
            tenant.setStatus("active");
            tenant.setPlanExpiresAt(now.plusMonths(req.durationMonths()));
        } else {
            tenant.setStatus("trial");
            tenant.setTrialEndsAt(now.plusDays(plan.getTrialDays() == null ? 14 : plan.getTrialDays()));
        }
        tenantMapper.insert(tenant);
        Long tenantId = tenant.getId();

        // 订阅记录
        TntSubscription sub = new TntSubscription();
        sub.setTenantId(tenantId);
        sub.setPlanId(plan.getId());
        sub.setStatus("active");
        sub.setStartAt(now);
        if (paidMode) {
            sub.setEndAt(tenant.getPlanExpiresAt());
            sub.setAmount(plan.getPriceMonthly().multiply(BigDecimal.valueOf(req.durationMonths())));
            sub.setPaymentStatus(Boolean.TRUE.equals(req.paid()) ? "offline_paid" : "pending");
            sub.setPaymentChannel(blankToNull(req.paymentChannel()));
            sub.setRemark("新建租户订阅 " + req.durationMonths() + " 个月");
        } else {
            sub.setEndAt(tenant.getTrialEndsAt());
            sub.setAmount(BigDecimal.ZERO);
            sub.setPaymentStatus("waived");
            sub.setRemark("试用期 " + (plan.getTrialDays() == null ? 14 : plan.getTrialDays()) + " 天");
        }
        sub.setCreatedBy(operatorId);
        subscriptionMapper.insert(sub);

        // 默认门店 + 门店仓
        OrgStore store = new OrgStore();
        store.setTenantId(tenantId);
        store.setCode("S001");
        store.setName(req.storeName() == null || req.storeName().isBlank() ? "总店" : req.storeName().trim());
        store.setStatus("active");
        store.setIsMain(true);
        store.setOpenedAt(now.toLocalDate());
        storeMapper.insert(store);

        OrgWarehouse wh = new OrgWarehouse();
        wh.setTenantId(tenantId);
        wh.setStoreId(store.getId());
        wh.setCode("WH001");
        wh.setName("门店仓");
        wh.setType("store");
        wh.setStatus("active");
        warehouseMapper.insert(wh);

        // 角色与权限
        Map<String, Long> roleIds = initRoles(tenantId);

        // 默认会员等级
        for (MbrLevel l : DEFAULT_LEVELS) {
            MbrLevel copy = buildLevel(l.getName(), l.getMinPoints(), l.getDiscount().toPlainString(), l.getPointsRate().toPlainString(), l.getIsDefault(), l.getSort());
            copy.setTenantId(tenantId);
            levelMapper.insert(copy);
        }

        // 管理员账号
        String rawPassword = req.adminPassword() == null || req.adminPassword().isBlank()
                ? generatePassword() : req.adminPassword();
        if (rawPassword.length() < 8) throw BizException.badRequest("初始密码长度至少 8 位");
        SysUser admin = new SysUser();
        admin.setTenantId(tenantId);
        admin.setUsername(req.adminUsername().trim());
        admin.setPasswordHash(passwordEncoder.encode(rawPassword));
        admin.setName(req.adminName().trim());
        admin.setPhone(blankToNull(req.contactPhone()));
        admin.setStatus("active");
        admin.setIsPlatformAdmin(false);
        admin.setMustChangePassword(true);
        admin.setTokenVersion(0);
        admin.setFailedLoginCount(0);
        userMapper.insert(admin);

        SysUserRole ur = new SysUserRole();
        ur.setTenantId(tenantId);
        ur.setUserId(admin.getId());
        ur.setRoleId(roleIds.get("tenant_admin"));
        userRoleMapper.insert(ur);

        SysUserStore us = new SysUserStore();
        us.setTenantId(tenantId);
        us.setUserId(admin.getId());
        us.setStoreId(store.getId());
        us.setIsDefault(true);
        userStoreMapper.insert(us);

        return new CreateTenantResult(info(tenantId), admin.getUsername(),
                req.adminPassword() == null || req.adminPassword().isBlank() ? rawPassword : null, store.getId());
    }

    public Map<String, Long> initRoles(Long tenantId) {
        Map<String, Long> result = new LinkedHashMap<>();
        List<SysPermission> allPerms = permissionMapper.selectList(null);
        Map<String, Long> permIds = allPerms.stream().collect(Collectors.toMap(SysPermission::getCode, SysPermission::getId));
        for (RoleTemplate tpl : ROLE_TEMPLATES) {
            SysRole role = new SysRole();
            role.setTenantId(tenantId);
            role.setCode(tpl.code());
            role.setName(tpl.name());
            role.setDescription(tpl.description());
            role.setDataScope(tpl.dataScope());
            role.setIsSystem(true);
            roleMapper.insert(role);
            result.put(tpl.code(), role.getId());
            for (String p : tpl.perms()) {
                if ("*".equals(p)) {
                    for (Long pid : permIds.values()) {
                        SysRolePermission rp = new SysRolePermission();
                        rp.setTenantId(tenantId);
                        rp.setRoleId(role.getId());
                        rp.setPermissionId(pid);
                        rolePermissionMapper.insert(rp);
                    }
                } else {
                    Long pid = permIds.get(p);
                    if (pid != null) {
                        SysRolePermission rp = new SysRolePermission();
                        rp.setTenantId(tenantId);
                        rp.setRoleId(role.getId());
                        rp.setPermissionId(pid);
                        rolePermissionMapper.insert(rp);
                    }
                }
            }
        }
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public TenantInfoVO updateInfo(Long tenantId, TenantUpdateReq req) {
        TntTenant t = requireTenant(tenantId);
        t.setName(req.name().trim());
        t.setIndustry(req.industry());
        t.setContactName(req.contactName());
        t.setContactPhone(blankToNull(req.contactPhone()));
        t.setContactEmail(blankToNull(req.contactEmail()));
        t.setRemark(req.remark());
        tenantMapper.updateById(t);
        authUserService.evictTenant(tenantId);
        return info(tenantId);
    }

    @Transactional(rollbackFor = Exception.class)
    public TenantInfoVO changeStatus(Long tenantId, TenantStatusReq req, String operator) {
        TntTenant t = requireTenant(tenantId);
        t.setStatus(req.status());
        if (req.remark() != null) t.setRemark(req.remark());
        tenantMapper.updateById(t);
        authUserService.evictTenant(tenantId);
        return info(tenantId);
    }

    @Transactional(rollbackFor = Exception.class)
    public TenantInfoVO renew(Long tenantId, RenewReq req, Long operatorId) {
        TntTenant t = requireTenant(tenantId);
        TntPlan plan = requirePlan(req.planId());
        if (!Boolean.TRUE.equals(plan.getIsActive())) throw BizException.business("所选套餐已停用，无法续费");
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime base = t.getPlanExpiresAt() != null && t.getPlanExpiresAt().isAfter(now) ? t.getPlanExpiresAt() : now;
        LocalDateTime end = base.plusMonths(req.months());
        BigDecimal amount = req.amount() != null ? req.amount() : plan.getPriceMonthly().multiply(BigDecimal.valueOf(req.months()));
        String payStatus = req.paymentStatus() == null ? "pending" : req.paymentStatus();

        // 旧的有效订阅标记为已过期（保留历史记录）
        subscriptionMapper.update(null, new LambdaUpdateWrapper<TntSubscription>()
                .eq(TntSubscription::getTenantId, tenantId).eq(TntSubscription::getStatus, "active")
                .set(TntSubscription::getStatus, "expired"));
        TntSubscription sub = new TntSubscription();
        sub.setTenantId(tenantId);
        sub.setPlanId(plan.getId());
        sub.setStatus("active");
        sub.setStartAt(now);
        sub.setEndAt(end);
        sub.setAmount(amount);
        sub.setPaymentStatus(payStatus);
        sub.setPaymentChannel(blankToNull(req.paymentChannel()));
        sub.setRemark(req.remark() == null ? ("续费 " + req.months() + " 个月（线下记账，未接入在线支付）") : req.remark());
        sub.setCreatedBy(operatorId);
        subscriptionMapper.insert(sub);

        t.setPlanId(plan.getId());
        t.setStatus("active");
        t.setPlanExpiresAt(end);
        tenantMapper.updateById(t);
        authUserService.evictTenant(tenantId);
        return info(tenantId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteTenant(Long tenantId) {
        TntTenant t = requireTenant(tenantId);
        t.setDeletedAt(LocalDateTime.now());
        t.setStatus("cancelled");
        tenantMapper.updateById(t);
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getTenantId, tenantId)
                .set(SysUser::getStatus, "disabled"));
        // 递增 tokenVersion 使旧会话失效
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getTenantId, tenantId)
                .setSql("token_version = token_version + 1"));
        authUserService.evictTenant(tenantId);
    }

    public List<SubscriptionVO> subscriptions(Long tenantId) {
        requireTenant(tenantId);
        List<TntSubscription> list = subscriptionMapper.selectList(new LambdaQueryWrapper<TntSubscription>()
                .eq(TntSubscription::getTenantId, tenantId).orderByDesc(TntSubscription::getCreatedAt));
        Map<Long, String> planNames = planMapper.selectList(null).stream()
                .collect(Collectors.toMap(TntPlan::getId, TntPlan::getName));
        return list.stream().map(s -> new SubscriptionVO(s.getId(), s.getPlanId(), planNames.get(s.getPlanId()), s.getStatus(),
                s.getStartAt(), s.getEndAt(), s.getAmount(), s.getPaymentStatus(), s.getPaymentChannel(), s.getRemark(), s.getCreatedAt())).toList();
    }

    public TntTenant requireActiveTenantByCode(String code) {
        TntTenant t = tenantMapper.selectOne(new LambdaQueryWrapper<TntTenant>().eq(TntTenant::getCode, code).last("limit 1"));
        if (t == null) throw BizException.notFound("租户不存在");
        return t;
    }

    public String generatePassword() {
        String upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
        String lower = "abcdefghijkmnpqrstuvwxyz";
        String digits = "23456789";
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        sb.append(upper.charAt(rnd.nextInt(upper.length())));
        sb.append(lower.charAt(rnd.nextInt(lower.length())));
        sb.append(digits.charAt(rnd.nextInt(digits.length())));
        sb.append('@');
        String all = upper + lower + digits;
        for (int i = 0; i < 6; i++) sb.append(all.charAt(rnd.nextInt(all.length())));
        return sb.toString();
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
