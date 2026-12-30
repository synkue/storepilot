package com.storepilot.common.security;

import com.storepilot.common.redis.RedisService;
import com.storepilot.common.util.JsonUtil;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.system.entity.*;
import com.storepilot.modules.system.mapper.*;
import com.storepilot.modules.tenant.entity.TntTenant;
import com.storepilot.modules.tenant.mapper.TntTenantMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 认证主体加载：用户状态、tokenVersion、角色权限、数据范围、门店授权均在服务端解析。
 */
@Service
@RequiredArgsConstructor
public class AuthUserService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysUserStoreMapper userStoreMapper;
    private final OrgStoreMapper storeMapper;
    private final TntTenantMapper tenantMapper;
    private final RedisService redis;

    public LoginUser loadForAuth(Long userId, Integer tokenVersion, Long tenantId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null || user.getDeletedAt() != null) return null;
        if (!"active".equals(user.getStatus())) return null;
        if (!Objects.equals(user.getTokenVersion() == null ? 0 : user.getTokenVersion(), tokenVersion == null ? 0 : tokenVersion)) {
            return null;
        }
        if (tenantId != null && !Objects.equals(tenantId, user.getTenantId())) return null;
        String cacheKey = cacheKey(user);
        String cached = redis.get(cacheKey);
        if (cached != null) {
            LoginUser lu = JsonUtil.fromJson(cached, LoginUser.class);
            if (lu != null) return lu;
        }
        LoginUser lu = buildUser(user);
        if (lu != null) {
            redis.set(cacheKey, JsonUtil.toJson(lu), 300);
        }
        return lu;
    }

    public String cacheKey(SysUser user) {
        long tid = user.getTenantId() == null ? 0L : user.getTenantId();
        int tv = user.getTokenVersion() == null ? 0 : user.getTokenVersion();
        return "sp:auth:t:" + tid + ":u:" + user.getId() + ":" + tv;
    }

    public LoginUser buildUser(SysUser user) {
        if (Boolean.TRUE.equals(user.getIsPlatformAdmin())) {
            return LoginUser.builder()
                    .userId(user.getId())
                    .username(user.getUsername())
                    .name(user.getName())
                    .phone(user.getPhone())
                    .platformAdmin(true)
                    .permissions(new LinkedHashSet<>(List.of("*")))
                    .dataScope("all")
                    .storeIds(new ArrayList<>())
                    .tokenVersion(user.getTokenVersion())
                    .mustChangePassword(Boolean.TRUE.equals(user.getMustChangePassword()))
                    .tenantStatus("active")
                    .roleNames("平台管理员")
                    .build();
        }
        Long tenantId = user.getTenantId();
        if (tenantId == null) return null;
        TntTenant tenant = tenantMapper.selectById(tenantId);
        if (tenant == null || tenant.getDeletedAt() != null) return null;

        List<SysUserRole> urs = userRoleMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SysUserRole>()
                        .eq(SysUserRole::getTenantId, tenantId).eq(SysUserRole::getUserId, user.getId()));
        List<Long> roleIds = urs.stream().map(SysUserRole::getRoleId).distinct().toList();
        List<SysRole> roles = roleIds.isEmpty() ? List.of() : roleMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SysRole>()
                        .eq(SysRole::getTenantId, tenantId).in(SysRole::getId, roleIds).isNull(SysRole::getDeletedAt));
        Set<Long> validRoleIds = roles.stream().map(SysRole::getId).collect(Collectors.toSet());

        Set<String> perms = new LinkedHashSet<>();
        if (!validRoleIds.isEmpty()) {
            List<SysRolePermission> rps = rolePermissionMapper.selectList(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SysRolePermission>()
                            .eq(SysRolePermission::getTenantId, tenantId).in(SysRolePermission::getRoleId, validRoleIds));
            Set<Long> permIds = rps.stream().map(SysRolePermission::getPermissionId).collect(Collectors.toSet());
            if (!permIds.isEmpty()) {
                permissionMapper.selectBatchIds(permIds).forEach(p -> perms.add(p.getCode()));
            }
        }

        String dataScope = "self";
        if (roles.stream().anyMatch(r -> "all".equals(r.getDataScope()))) {
            dataScope = "all";
        } else if (roles.stream().anyMatch(r -> "assigned".equals(r.getDataScope()))) {
            dataScope = "assigned";
        }

        List<OrgStore> tenantStores = storeMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<OrgStore>()
                        .eq(OrgStore::getTenantId, tenantId).isNull(OrgStore::getDeletedAt).orderByAsc(OrgStore::getId));
        Map<Long, OrgStore> storeMap = tenantStores.stream().collect(Collectors.toMap(OrgStore::getId, s -> s));

        List<SysUserStore> assigned = userStoreMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SysUserStore>()
                        .eq(SysUserStore::getTenantId, tenantId).eq(SysUserStore::getUserId, user.getId()));

        List<Long> accessible;
        if ("all".equals(dataScope)) {
            accessible = tenantStores.stream().filter(s -> "active".equals(s.getStatus())).map(OrgStore::getId).toList();
        } else {
            accessible = assigned.stream().map(SysUserStore::getStoreId)
                    .filter(storeMap::containsKey)
                    .filter(id -> "active".equals(storeMap.get(id).getStatus()))
                    .distinct().toList();
        }
        Long defaultStoreId = assigned.stream().filter(a -> Boolean.TRUE.equals(a.getIsDefault()))
                .map(SysUserStore::getStoreId).filter(accessible::contains).findFirst()
                .orElse(accessible.isEmpty() ? null : accessible.get(0));

        String effectiveStatus = effectiveStatus(tenant, LocalDateTime.now());
        return LoginUser.builder()
                .userId(user.getId())
                .tenantId(tenantId)
                .username(user.getUsername())
                .name(user.getName())
                .phone(user.getPhone())
                .platformAdmin(false)
                .permissions(perms)
                .dataScope(dataScope)
                .storeIds(new ArrayList<>(accessible))
                .defaultStoreId(defaultStoreId)
                .tokenVersion(user.getTokenVersion())
                .mustChangePassword(Boolean.TRUE.equals(user.getMustChangePassword()))
                .tenantName(tenant.getName())
                .tenantStatus(effectiveStatus)
                .planExpiresAt(tenant.getPlanExpiresAt())
                .roleNames(roles.stream().map(SysRole::getName).collect(Collectors.joining("、")))
                .build();
    }

    public static String effectiveStatus(TntTenant tenant, LocalDateTime now) {
        if (tenant == null) return "expired";
        if ("suspended".equals(tenant.getStatus()) || "cancelled".equals(tenant.getStatus())) return tenant.getStatus();
        if (tenant.getPlanExpiresAt() != null && tenant.getPlanExpiresAt().isBefore(now)) return "expired";
        if ("trial".equals(tenant.getStatus()) && tenant.getTrialEndsAt() != null && tenant.getTrialEndsAt().isBefore(now)) {
            return "expired";
        }
        return tenant.getStatus();
    }

    public void evictUser(Long tenantId, Long userId) {
        long tid = tenantId == null ? 0L : tenantId;
        redis.deleteByPattern("sp:auth:t:" + tid + ":u:" + userId + ":*");
    }

    public void evictTenant(Long tenantId) {
        redis.deleteByPattern("sp:auth:t:" + tenantId + ":*");
        redis.deleteByPattern("sp:tenant:status:" + tenantId);
    }
}
