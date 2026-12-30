package com.storepilot.modules.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.AuthUserService;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.system.dto.StaffDtos.*;
import com.storepilot.modules.system.entity.*;
import com.storepilot.modules.system.mapper.*;
import com.storepilot.modules.tenant.service.TenantService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StaffService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysUserStoreMapper userStoreMapper;
    private final SysLoginLogMapper loginLogMapper;
    private final OrgStoreMapper storeMapper;
    private final PasswordEncoder passwordEncoder;
    private final TenantService tenantService;
    private final AuthUserService authUserService;

    public PageResult<UserVO> listUsers(String keyword, String status, Long roleId, Long storeId, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        List<SysUserRole> tenantUserRoles = userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getTenantId, tenantId));
        List<SysUserStore> tenantUserStores = userStoreMapper.selectList(new LambdaQueryWrapper<SysUserStore>().eq(SysUserStore::getTenantId, tenantId));
        Set<Long> filterUserIds = null;
        if (roleId != null) {
            filterUserIds = tenantUserRoles.stream().filter(r -> r.getRoleId().equals(roleId)).map(SysUserRole::getUserId).collect(Collectors.toSet());
            if (filterUserIds.isEmpty()) return PageResult.of(List.of(), 0, pq.safePage(), pq.safePageSize());
        }
        if (storeId != null) {
            Set<Long> ids = tenantUserStores.stream().filter(s -> s.getStoreId().equals(storeId)).map(SysUserStore::getUserId).collect(Collectors.toSet());
            if (filterUserIds == null) filterUserIds = ids;
            else filterUserIds.retainAll(ids);
            if (filterUserIds.isEmpty()) return PageResult.of(List.of(), 0, pq.safePage(), pq.safePageSize());
        }
        LambdaQueryWrapper<SysUser> qw = new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getTenantId, tenantId)
                .eq(SysUser::getIsPlatformAdmin, false)
                .and(keyword != null && !keyword.isBlank(), w -> w.like(SysUser::getName, keyword.trim())
                        .or().like(SysUser::getUsername, keyword.trim()).or().like(SysUser::getPhone, keyword.trim()))
                .eq(status != null && !status.isBlank(), SysUser::getStatus, status)
                .in(filterUserIds != null, SysUser::getId, filterUserIds == null ? List.of() : filterUserIds)
                .orderByDesc(SysUser::getCreatedAt);
        Page<SysUser> p = userMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);

        Map<Long, SysRole> roleMap = roleMapper.selectList(new LambdaQueryWrapper<SysRole>().eq(SysRole::getTenantId, tenantId))
                .stream().collect(Collectors.toMap(SysRole::getId, r -> r));
        Map<Long, OrgStore> storeMap = storeMapper.selectList(new LambdaQueryWrapper<OrgStore>().eq(OrgStore::getTenantId, tenantId))
                .stream().collect(Collectors.toMap(OrgStore::getId, s -> s));
        Map<Long, List<SysUserRole>> urByUser = tenantUserRoles.stream().collect(Collectors.groupingBy(SysUserRole::getUserId));
        Map<Long, List<SysUserStore>> usByUser = tenantUserStores.stream().collect(Collectors.groupingBy(SysUserStore::getUserId));

        List<UserVO> items = p.getRecords().stream().map(u -> {
            List<SimpleRoleVO> roles = urByUser.getOrDefault(u.getId(), List.of()).stream()
                    .map(ur -> roleMap.get(ur.getRoleId())).filter(Objects::nonNull)
                    .map(r -> new SimpleRoleVO(r.getId(), r.getCode(), r.getName(), r.getDataScope(), r.getIsSystem())).toList();
            List<SysUserStore> us = usByUser.getOrDefault(u.getId(), List.of());
            List<Long> storeIds = us.stream().map(SysUserStore::getStoreId).filter(storeMap::containsKey).toList();
            Long defaultStore = us.stream().filter(x -> Boolean.TRUE.equals(x.getIsDefault())).map(SysUserStore::getStoreId).findFirst()
                    .orElse(storeIds.isEmpty() ? null : storeIds.get(0));
            List<String> storeNames = storeIds.stream().map(id -> storeMap.get(id).getName()).toList();
            return new UserVO(u.getId(), u.getUsername(), u.getName(), u.getPhone(), u.getEmail(), u.getStatus(),
                    u.getMustChangePassword(), u.getRemark(), u.getLastLoginAt(), u.getLastLoginIp(), u.getCreatedAt(),
                    roles, storeIds, defaultStore, storeNames);
        }).toList();
        return PageResult.of(items, p.getTotal(), p.getCurrent(), p.getSize());
    }

    public UserVO getUser(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        SysUser u = requireUser(id, tenantId);
        List<SysUserRole> urs = userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getTenantId, tenantId).eq(SysUserRole::getUserId, id));
        List<SimpleRoleVO> roles = urs.stream().map(ur -> roleMapper.selectById(ur.getRoleId())).filter(Objects::nonNull)
                .map(r -> new SimpleRoleVO(r.getId(), r.getCode(), r.getName(), r.getDataScope(), r.getIsSystem())).toList();
        List<SysUserStore> us = userStoreMapper.selectList(new LambdaQueryWrapper<SysUserStore>().eq(SysUserStore::getTenantId, tenantId).eq(SysUserStore::getUserId, id));
        List<Long> storeIds = us.stream().map(SysUserStore::getStoreId).toList();
        List<String> storeNames = storeIds.stream().map(sid -> storeMapper.selectById(sid)).filter(Objects::nonNull).map(OrgStore::getName).toList();
        Long def = us.stream().filter(x -> Boolean.TRUE.equals(x.getIsDefault())).map(SysUserStore::getStoreId).findFirst().orElse(storeIds.isEmpty() ? null : storeIds.get(0));
        return new UserVO(u.getId(), u.getUsername(), u.getName(), u.getPhone(), u.getEmail(), u.getStatus(), u.getMustChangePassword(),
                u.getRemark(), u.getLastLoginAt(), u.getLastLoginIp(), u.getCreatedAt(), roles, storeIds, def, storeNames);
    }

    @Transactional(rollbackFor = Exception.class)
    public ResetPasswordResult createUser(UserCreateReq req) {
        Long tenantId = AuthContext.requireTenantId();
        tenantService.assertCanAddUser(tenantId);
        String username = req.username().trim();
        if (userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username)) > 0) {
            throw BizException.conflict("用户名已被占用");
        }
        String phone = req.phone() == null || req.phone().isBlank() ? null : req.phone().trim();
        if (phone != null && userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getTenantId, tenantId).eq(SysUser::getPhone, phone)) > 0) {
            throw BizException.conflict("该手机号已被其他员工使用");
        }
        validateRoles(tenantId, req.roleIds());
        List<Long> storeIds = validateStores(tenantId, req.storeIds());
        Long defaultStore = req.defaultStoreId() != null && storeIds.contains(req.defaultStoreId()) ? req.defaultStoreId() : storeIds.get(0);
        String rawPassword = req.password() == null || req.password().isBlank() ? tenantService.generatePassword() : req.password();
        if (rawPassword.length() < 8) throw BizException.badRequest("密码长度至少 8 位");

        SysUser u = new SysUser();
        u.setTenantId(tenantId);
        u.setUsername(username);
        u.setPasswordHash(passwordEncoder.encode(rawPassword));
        u.setName(req.name().trim());
        u.setPhone(phone);
        u.setEmail(blankToNull(req.email()));
        u.setStatus("active");
        u.setIsPlatformAdmin(false);
        u.setMustChangePassword(true);
        u.setTokenVersion(0);
        u.setFailedLoginCount(0);
        u.setRemark(req.remark());
        userMapper.insert(u);
        saveRelations(tenantId, u.getId(), req.roleIds(), storeIds, defaultStore);
        return new ResetPasswordResult(req.password() == null || req.password().isBlank() ? rawPassword : null);
    }

    @Transactional(rollbackFor = Exception.class)
    public UserVO updateUser(Long id, UserUpdateReq req) {
        Long tenantId = AuthContext.requireTenantId();
        SysUser u = requireUser(id, tenantId);
        String phone = req.phone() == null || req.phone().isBlank() ? null : req.phone().trim();
        if (phone != null && userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getTenantId, tenantId)
                .eq(SysUser::getPhone, phone).ne(SysUser::getId, id)) > 0) {
            throw BizException.conflict("该手机号已被其他员工使用");
        }
        validateRoles(tenantId, req.roleIds());
        List<Long> storeIds = validateStores(tenantId, req.storeIds());
        Long defaultStore = req.defaultStoreId() != null && storeIds.contains(req.defaultStoreId()) ? req.defaultStoreId() : storeIds.get(0);
        u.setName(req.name().trim());
        u.setPhone(phone);
        u.setEmail(blankToNull(req.email()));
        u.setRemark(req.remark());
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>().eq(SysUser::getId, id)
                .set(SysUser::getName, u.getName()).set(SysUser::getPhone, phone)
                .set(SysUser::getEmail, u.getEmail()).set(SysUser::getRemark, u.getRemark()));
        userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getTenantId, tenantId).eq(SysUserRole::getUserId, id));
        userStoreMapper.delete(new LambdaQueryWrapper<SysUserStore>().eq(SysUserStore::getTenantId, tenantId).eq(SysUserStore::getUserId, id));
        saveRelations(tenantId, id, req.roleIds(), storeIds, defaultStore);
        // 权限与门店变更后使该用户会话缓存立即失效
        authUserService.evictUser(tenantId, id);
        return getUser(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public String resetPassword(Long id, String newPassword) {
        Long tenantId = AuthContext.requireTenantId();
        requireUser(id, tenantId);
        String pwd = newPassword == null || newPassword.isBlank() ? tenantService.generatePassword() : newPassword;
        if (pwd.length() < 8) throw BizException.badRequest("密码长度至少 8 位");
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>().eq(SysUser::getId, id)
                .set(SysUser::getPasswordHash, passwordEncoder.encode(pwd))
                .set(SysUser::getMustChangePassword, true)
                .set(SysUser::getFailedLoginCount, 0)
                .set(SysUser::getLockedUntil, null)
                .setSql("token_version = token_version + 1"));
        authUserService.evictUser(tenantId, id);
        return newPassword == null || newPassword.isBlank() ? pwd : null;
    }

    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, String status) {
        Long tenantId = AuthContext.requireTenantId();
        SysUser u = requireUser(id, tenantId);
        if (u.getId().equals(AuthContext.userId()) && "disabled".equals(status)) {
            throw BizException.business("不能禁用当前登录账号");
        }
        if ("disabled".equals(status)) {
            userMapper.update(null, new LambdaUpdateWrapper<SysUser>().eq(SysUser::getId, id)
                    .set(SysUser::getStatus, "disabled").setSql("token_version = token_version + 1"));
        } else {
            userMapper.update(null, new LambdaUpdateWrapper<SysUser>().eq(SysUser::getId, id)
                    .set(SysUser::getStatus, "active").set(SysUser::getFailedLoginCount, 0).set(SysUser::getLockedUntil, null));
        }
        authUserService.evictUser(tenantId, id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteUser(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        SysUser u = requireUser(id, tenantId);
        if (u.getId().equals(AuthContext.userId())) throw BizException.business("不能删除当前登录账号");
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>().eq(SysUser::getId, id)
                .set(SysUser::getStatus, "disabled").setSql("token_version = token_version + 1"));
        userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getTenantId, tenantId).eq(SysUserRole::getUserId, id));
        userStoreMapper.delete(new LambdaQueryWrapper<SysUserStore>().eq(SysUserStore::getTenantId, tenantId).eq(SysUserStore::getUserId, id));
        userMapper.deleteById(id);
        authUserService.evictUser(tenantId, id);
    }

    private SysUser requireUser(Long id, Long tenantId) {
        SysUser u = userMapper.selectById(id);
        if (u == null || !tenantId.equals(u.getTenantId())) throw BizException.notFound("员工不存在");
        return u;
    }

    private void validateRoles(Long tenantId, List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) throw BizException.badRequest("请至少选择一个角色");
        Set<Long> ids = new HashSet<>(roleIds);
        long cnt = roleMapper.selectCount(new LambdaQueryWrapper<SysRole>().eq(SysRole::getTenantId, tenantId).in(SysRole::getId, ids));
        if (cnt != ids.size()) throw BizException.badRequest("包含无效的角色");
    }

    private List<Long> validateStores(Long tenantId, List<Long> storeIds) {
        if (storeIds == null || storeIds.isEmpty()) throw BizException.badRequest("请至少授权一个门店");
        Set<Long> ids = new LinkedHashSet<>(storeIds);
        long cnt = storeMapper.selectCount(new LambdaQueryWrapper<OrgStore>().eq(OrgStore::getTenantId, tenantId).in(OrgStore::getId, ids));
        if (cnt != ids.size()) throw BizException.badRequest("包含无效的门店");
        return new ArrayList<>(ids);
    }

    private void saveRelations(Long tenantId, Long userId, List<Long> roleIds, List<Long> storeIds, Long defaultStoreId) {
        for (Long rid : new LinkedHashSet<>(roleIds)) {
            SysUserRole ur = new SysUserRole();
            ur.setTenantId(tenantId);
            ur.setUserId(userId);
            ur.setRoleId(rid);
            userRoleMapper.insert(ur);
        }
        for (Long sid : storeIds) {
            SysUserStore us = new SysUserStore();
            us.setTenantId(tenantId);
            us.setUserId(userId);
            us.setStoreId(sid);
            us.setIsDefault(sid.equals(defaultStoreId));
            userStoreMapper.insert(us);
        }
    }

    // ---------------- 角色与权限 ----------------

    public List<RoleVO> listRoles() {
        Long tenantId = AuthContext.requireTenantId();
        List<SysRole> roles = roleMapper.selectList(new LambdaQueryWrapper<SysRole>().eq(SysRole::getTenantId, tenantId).orderByAsc(SysRole::getId));
        List<SysRolePermission> rps = rolePermissionMapper.selectList(new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getTenantId, tenantId));
        List<SysPermission> perms = permissionMapper.selectList(null);
        Map<Long, SysPermission> permMap = perms.stream().collect(Collectors.toMap(SysPermission::getId, p -> p));
        Map<Long, List<Long>> permIdsByRole = rps.stream().collect(Collectors.groupingBy(SysRolePermission::getRoleId,
                Collectors.mapping(SysRolePermission::getPermissionId, Collectors.toList())));
        List<SysUserRole> urs = userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getTenantId, tenantId));
        Map<Long, Long> userCountByRole = new HashMap<>();
        for (SysUserRole ur : urs) {
            SysUser u = userMapper.selectById(ur.getUserId());
            if (u != null && "active".equals(u.getStatus())) userCountByRole.merge(ur.getRoleId(), 1L, Long::sum);
        }
        return roles.stream().map(r -> {
            List<Long> pids = permIdsByRole.getOrDefault(r.getId(), List.of());
            List<String> pcs = pids.stream().map(permMap::get).filter(Objects::nonNull).map(SysPermission::getCode).sorted().toList();
            return new RoleVO(r.getId(), r.getCode(), r.getName(), r.getDescription(), r.getDataScope(), r.getIsSystem(),
                    pids, pcs, userCountByRole.getOrDefault(r.getId(), 0L), r.getCreatedAt());
        }).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public RoleVO saveRole(Long id, RoleReq req) {
        Long tenantId = AuthContext.requireTenantId();
        SysRole existing = id == null ? null : roleMapper.selectById(id);
        if (id != null && (existing == null || !tenantId.equals(existing.getTenantId()))) throw BizException.notFound("角色不存在");
        if (existing != null && Boolean.TRUE.equals(existing.getIsSystem()) && !existing.getCode().equals(req.code())) {
            throw BizException.business("系统内置角色不允许修改编码");
        }
        if (existing != null && "tenant_admin".equals(existing.getCode()) && !"all".equals(req.dataScope())) {
            throw BizException.business("租户管理员角色必须保持全部门店数据范围");
        }
        Long dup = roleMapper.selectCount(new LambdaQueryWrapper<SysRole>().eq(SysRole::getTenantId, tenantId)
                .eq(SysRole::getCode, req.code()).ne(id != null, SysRole::getId, id));
        if (dup > 0) throw BizException.conflict("角色编码已存在");
        List<Long> permIds = req.permissionIds() == null ? List.of() : req.permissionIds().stream().distinct().toList();
        if (!permIds.isEmpty()) {
            long cnt = permissionMapper.selectCount(new LambdaQueryWrapper<SysPermission>().in(SysPermission::getId, permIds));
            if (cnt != permIds.size()) throw BizException.badRequest("包含无效的权限点");
        }
        SysRole role = existing == null ? new SysRole() : existing;
        role.setTenantId(tenantId);
        role.setCode(req.code());
        role.setName(req.name().trim());
        role.setDescription(req.description());
        role.setDataScope(req.dataScope());
        if (existing == null) {
            role.setIsSystem(false);
            roleMapper.insert(role);
        } else {
            roleMapper.updateById(role);
            rolePermissionMapper.delete(new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getTenantId, tenantId).eq(SysRolePermission::getRoleId, id));
        }
        for (Long pid : permIds) {
            SysRolePermission rp = new SysRolePermission();
            rp.setTenantId(tenantId);
            rp.setRoleId(role.getId());
            rp.setPermissionId(pid);
            rolePermissionMapper.insert(rp);
        }
        // 角色权限变化后清除租户下所有用户会话缓存
        authUserService.evictTenant(tenantId);
        return listRoles().stream().filter(r -> r.id().equals(role.getId())).findFirst().orElse(null);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRole(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        SysRole role = roleMapper.selectById(id);
        if (role == null || !tenantId.equals(role.getTenantId())) throw BizException.notFound("角色不存在");
        if (Boolean.TRUE.equals(role.getIsSystem())) throw BizException.business("系统内置角色不可删除");
        long used = userRoleMapper.selectCount(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getTenantId, tenantId).eq(SysUserRole::getRoleId, id));
        if (used > 0) throw BizException.business("该角色仍有员工在使用，无法删除");
        roleMapper.deleteById(id);
        rolePermissionMapper.delete(new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getTenantId, tenantId).eq(SysRolePermission::getRoleId, id));
    }

    public List<PermissionVO> listPermissions() {
        return permissionMapper.selectList(new LambdaQueryWrapper<SysPermission>().orderByAsc(SysPermission::getSort)).stream()
                .map(p -> new PermissionVO(p.getId(), p.getCode(), p.getName(), p.getModule(), p.getType(), p.getSort())).toList();
    }

    public PageResult<LoginLogVO> loginLogs(String username, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        Page<SysLoginLog> p = loginLogMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()),
                new LambdaQueryWrapper<SysLoginLog>().eq(SysLoginLog::getTenantId, tenantId)
                        .like(username != null && !username.isBlank(), SysLoginLog::getUsername, username)
                        .orderByDesc(SysLoginLog::getCreatedAt));
        return PageResult.of(p.getRecords().stream().map(l -> new LoginLogVO(l.getId(), l.getUsername(), l.getSuccess(), l.getMessage(), l.getIp(), l.getUserAgent(), l.getCreatedAt())).toList(),
                p.getTotal(), p.getCurrent(), p.getSize());
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
