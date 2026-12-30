package com.storepilot.common.security;

import com.storepilot.common.exception.BizException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * 认证上下文工具：所有租户/用户信息只从服务端已认证主体读取，不信任客户端传入的 tenant_id。
 */
public final class AuthContext {

    private AuthContext() {}

    public static LoginUser current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser lu) {
            return lu;
        }
        return null;
    }

    public static LoginUser require() {
        LoginUser u = current();
        if (u == null) {
            throw BizException.unauthorized("请先登录");
        }
        return u;
    }

    public static Long userId() {
        LoginUser u = current();
        return u == null ? null : u.getUserId();
    }

    public static String username() {
        LoginUser u = current();
        return u == null ? null : u.getUsername();
    }

    public static String name() {
        LoginUser u = current();
        return u == null ? null : u.getName();
    }

    public static Long tenantId() {
        LoginUser u = current();
        if (u == null || u.isPlatformAdmin()) return null;
        return u.getTenantId();
    }

    public static Long requireTenantId() {
        Long tid = tenantId();
        if (tid == null) {
            throw BizException.forbidden("当前账号不属于任何租户");
        }
        return tid;
    }

    public static boolean isPlatformAdmin() {
        LoginUser u = current();
        return u != null && u.isPlatformAdmin();
    }

    /** 在指定认证主体下执行（用于异步任务/定时任务显式设置租户上下文） */
    public static <T> T callAs(LoginUser user, Supplier<T> supplier) {
        SecurityContext previous = SecurityContextHolder.getContext();
        SecurityContext ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(new UsernamePasswordAuthenticationToken(user, null, Collections.emptyList()));
        SecurityContextHolder.setContext(ctx);
        try {
            return supplier.get();
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    public static void runAs(LoginUser user, Runnable runnable) {
        callAs(user, () -> {
            runnable.run();
            return null;
        });
    }

    /** 构造租户级系统任务主体（不是真实用户，仅用于后台任务） */
    public static LoginUser systemUser(Long tenantId, List<Long> storeIds) {
        return LoginUser.builder()
                .userId(0L)
                .tenantId(tenantId)
                .username("system-job")
                .name("系统任务")
                .platformAdmin(false)
                .permissions(new java.util.LinkedHashSet<>(List.of("*")))
                .dataScope("all")
                .storeIds(storeIds == null ? new java.util.ArrayList<>() : storeIds)
                .build();
    }
}
