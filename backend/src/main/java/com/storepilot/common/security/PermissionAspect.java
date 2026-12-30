package com.storepilot.common.security;

import com.storepilot.common.exception.BizException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

@Aspect
@Component
@Order(1)
public class PermissionAspect {

    @Around("@annotation(com.storepilot.common.security.RequirePermission) || @within(com.storepilot.common.security.RequirePermission) "
            + "|| @annotation(com.storepilot.common.security.RequirePlatformAdmin) || @within(com.storepilot.common.security.RequirePlatformAdmin)")
    public Object check(ProceedingJoinPoint jp) throws Throwable {
        LoginUser user = AuthContext.require();
        MethodSignature sig = (MethodSignature) jp.getSignature();
        Method method = sig.getMethod();
        Class<?> targetClass = jp.getTarget().getClass();

        RequirePlatformAdmin platform = AnnotatedElementUtils.findMergedAnnotation(method, RequirePlatformAdmin.class);
        if (platform == null) platform = AnnotatedElementUtils.findMergedAnnotation(targetClass, RequirePlatformAdmin.class);
        RequirePermission perm = AnnotatedElementUtils.findMergedAnnotation(method, RequirePermission.class);
        if (perm == null) perm = AnnotatedElementUtils.findMergedAnnotation(targetClass, RequirePermission.class);

        // 方法级注解优先于类级注解
        if (perm != null && platform == null) {
            if (user.isPlatformAdmin()) {
                throw BizException.forbidden("平台管理员不能直接访问租户业务接口");
            }
            if (!user.hasPermission(perm.value())) {
                throw BizException.forbidden("无权限执行该操作（需要权限：" + perm.value() + "）");
            }
        } else if (platform != null) {
            if (!user.isPlatformAdmin()) {
                throw BizException.forbidden("仅平台运营管理员可执行该操作");
            }
        }
        return jp.proceed();
    }
}
