package com.storepilot.modules.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.redis.RedisService;
import com.storepilot.common.security.*;
import com.storepilot.modules.auth.dto.AuthDtos.*;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.system.entity.SysLoginLog;
import com.storepilot.modules.system.entity.SysUser;
import com.storepilot.modules.system.mapper.SysLoginLogMapper;
import com.storepilot.modules.system.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper userMapper;
    private final SysLoginLogMapper loginLogMapper;
    private final OrgStoreMapper storeMapper;
    private final AuthUserService authUserService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RedisService redis;
    private final AuditRecorder auditRecorder;

    @Value("${storepilot.login.max-fail:5}")
    private int maxFail;
    @Value("${storepilot.login.lock-minutes:15}")
    private int lockMinutes;

    // 注意：登录失败需要持久化 failed_login_count 与登录日志，因此本方法不能包在会因异常回滚的事务里
    public LoginResponse login(LoginRequest req, HttpServletRequest request) {
        String ip = AuditAspect.clientIp(request);
        String ua = request.getHeader("User-Agent");
        // IP 维度限流：5 分钟内最多 30 次登录尝试
        long ipCount = redis.increment("sp:login:rate:" + ip, 300);
        if (ipCount > 30) {
            writeLoginLog(null, null, req.username(), false, "登录尝试过于频繁", ip, ua);
            throw new BizException(42900, 429, "登录尝试过于频繁，请 5 分钟后再试");
        }
        String username = req.username() == null ? "" : req.username().trim();
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username).last("limit 1"));
        if (user == null) {
            // 防止用户名枚举与时间侧信道
            passwordEncoder.matches(req.password(), "$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG");
            writeLoginLog(null, null, username, false, "用户名或密码错误", ip, ua);
            throw BizException.business("用户名或密码错误");
        }
        LocalDateTime now = LocalDateTime.now();
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            long mins = Math.max(1, Duration.between(now, user.getLockedUntil()).toMinutes() + 1);
            writeLoginLog(user.getTenantId(), user.getId(), username, false, "账号已锁定", ip, ua);
            throw BizException.business("登录失败次数过多，账号已锁定，请 " + mins + " 分钟后重试");
        }
        if (!"active".equals(user.getStatus())) {
            writeLoginLog(user.getTenantId(), user.getId(), username, false, "账号已禁用", ip, ua);
            throw BizException.forbidden("账号已被禁用，请联系管理员");
        }
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            int fails = (user.getFailedLoginCount() == null ? 0 : user.getFailedLoginCount()) + 1;
            SysUser upd = new SysUser();
            upd.setId(user.getId());
            upd.setFailedLoginCount(fails);
            if (fails >= maxFail) {
                upd.setLockedUntil(now.plusMinutes(lockMinutes));
                upd.setFailedLoginCount(0);
            }
            userMapper.updateById(upd);
            writeLoginLog(user.getTenantId(), user.getId(), username, false, "密码错误(" + fails + ")", ip, ua);
            throw BizException.business(fails >= maxFail
                    ? "密码错误次数过多，账号已锁定 " + lockMinutes + " 分钟"
                    : "用户名或密码错误（还可尝试 " + (maxFail - fails) + " 次）");
        }
        LoginUser lu = authUserService.buildUser(user);
        if (lu == null) {
            writeLoginLog(user.getTenantId(), user.getId(), username, false, "账号所属租户异常", ip, ua);
            throw BizException.forbidden("账号所属租户不存在或已停用");
        }
        userMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, user.getId())
                .set(SysUser::getFailedLoginCount, 0)
                .set(SysUser::getLockedUntil, null)
                .set(SysUser::getLastLoginAt, now)
                .set(SysUser::getLastLoginIp, ip));
        // 清除可能存在的旧缓存
        authUserService.evictUser(user.getTenantId(), user.getId());
        String token = jwtService.generate(lu);
        writeLoginLog(user.getTenantId(), user.getId(), username, true, "登录成功", ip, ua);
        return new LoginResponse(token, jwtService.getExpiresSeconds(), toUserInfo(lu));
    }

    public UserInfo me() {
        LoginUser lu = AuthContext.require();
        return toUserInfo(lu);
    }

    @Transactional(rollbackFor = Exception.class)
    public ChangePasswordResponse changePassword(ChangePasswordRequest req) {
        LoginUser lu = AuthContext.require();
        SysUser user = userMapper.selectById(lu.getUserId());
        if (user == null) throw BizException.unauthorized("用户不存在");
        if (!passwordEncoder.matches(req.oldPassword(), user.getPasswordHash())) {
            throw BizException.business("原密码不正确");
        }
        if (req.oldPassword().equals(req.newPassword())) {
            throw BizException.business("新密码不能与原密码相同");
        }
        if (req.newPassword().length() < 8 || !req.newPassword().matches(".*[A-Za-z].*") || !req.newPassword().matches(".*\\d.*")) {
            throw BizException.business("新密码至少 8 位，且需同时包含字母与数字");
        }
        SysUser upd = new SysUser();
        upd.setId(user.getId());
        upd.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        upd.setMustChangePassword(false);
        upd.setTokenVersion((user.getTokenVersion() == null ? 0 : user.getTokenVersion()) + 1);
        userMapper.updateById(upd);
        authUserService.evictUser(user.getTenantId(), user.getId());
        SysUser fresh = userMapper.selectById(user.getId());
        LoginUser newUser = authUserService.buildUser(fresh);
        String token = jwtService.generate(newUser);
        auditRecorder.record("auth", "修改密码", "用户 " + user.getUsername() + " 修改了登录密码，旧会话全部失效", null, null);
        return new ChangePasswordResponse(token, jwtService.getExpiresSeconds());
    }

    public UserInfo toUserInfo(LoginUser lu) {
        List<OrgStore> stores = lu.getStoreIds() == null || lu.getStoreIds().isEmpty()
                ? List.of() : storeMapper.selectBatchIds(lu.getStoreIds());
        Map<Long, OrgStore> map = stores.stream().collect(Collectors.toMap(OrgStore::getId, Function.identity()));
        List<StoreInfo> storeInfos = lu.getStoreIds().stream().filter(map::containsKey)
                .map(id -> {
                    OrgStore s = map.get(id);
                    return new StoreInfo(s.getId(), s.getCode(), s.getName(), id.equals(lu.getDefaultStoreId()), s.getStatus());
                }).toList();
        List<String> perms = lu.getPermissions() == null ? List.of() : lu.getPermissions().stream().sorted().toList();
        return new UserInfo(lu.getUserId(), lu.getUsername(), lu.getName(), lu.getPhone(), lu.isPlatformAdmin(),
                lu.getTenantId(), lu.getTenantName(), lu.getTenantStatus(), lu.getPlanExpiresAt(),
                lu.isMustChangePassword(), perms, lu.getDataScope(), storeInfos, lu.getDefaultStoreId(), lu.getRoleNames());
    }

    private void writeLoginLog(Long tenantId, Long userId, String username, boolean success, String message, String ip, String ua) {
        try {
            SysLoginLog logRow = new SysLoginLog();
            logRow.setTenantId(tenantId);
            logRow.setUserId(userId);
            logRow.setUsername(username == null ? "" : username.substring(0, Math.min(username.length(), 60)));
            logRow.setSuccess(success);
            logRow.setMessage(message);
            logRow.setIp(ip);
            logRow.setUserAgent(ua == null ? null : ua.substring(0, Math.min(ua.length(), 280)));
            loginLogMapper.insert(logRow);
        } catch (Exception e) {
            log.warn("写入登录日志失败: {}", e.getMessage());
        }
    }
}
