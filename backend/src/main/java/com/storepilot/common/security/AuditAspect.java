package com.storepilot.common.security;

import com.storepilot.common.util.JsonUtil;
import com.storepilot.modules.system.entity.AudOperationLog;
import com.storepilot.modules.system.mapper.AudOperationLogMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Aspect
@Component
@Order(5)
@RequiredArgsConstructor
public class AuditAspect {

    private final AudOperationLogMapper auditMapper;

    @Around("@annotation(com.storepilot.common.security.Audit)")
    public Object around(ProceedingJoinPoint jp) throws Throwable {
        Method method = ((MethodSignature) jp.getSignature()).getMethod();
        Audit audit = method.getAnnotation(Audit.class);
        boolean success = true;
        String error = null;
        Object result = null;
        try {
            result = jp.proceed();
            return result;
        } catch (Throwable t) {
            success = false;
            error = t.getMessage();
            throw t;
        } finally {
            try {
                saveLog(audit, jp.getArgs(), success, error, result);
            } catch (Exception e) {
                log.warn("写入审计日志失败: {}", e.getMessage());
            }
        }
    }

    private void saveLog(Audit audit, Object[] args, boolean success, String error, Object result) {
        AudOperationLog entry = new AudOperationLog();
        LoginUser user = AuthContext.current();
        if (user != null) {
            entry.setUserId(user.getUserId());
            entry.setUsername(user.getUsername());
            entry.setTenantId(user.isPlatformAdmin() ? null : user.getTenantId());
        }
        HttpServletRequest request = currentRequest();
        if (request != null) {
            entry.setMethod(request.getMethod());
            entry.setPath(request.getRequestURI());
            entry.setIp(clientIp(request));
            String storeHeader = request.getHeader("X-Store-Id");
            if (storeHeader != null && storeHeader.matches("\\d+")) {
                entry.setStoreId(Long.valueOf(storeHeader));
            }
        }
        entry.setModule(audit.module());
        entry.setAction(audit.action());
        entry.setSuccess(success);
        entry.setSummary(success ? audit.action() : (audit.action() + " 失败：" + (error == null ? "" : truncate(error, 300))));
        entry.setDetail(success ? sanitizeArgs(args) : ("error=" + truncate(error, 500)));
        if (result != null) {
            try {
                Object data = result;
                if (data instanceof Map<?, ?> m && m.containsKey("data")) data = m.get("data");
                if (data != null && !(data instanceof byte[]) && !(data instanceof String)) {
                    String json = JsonUtil.toJson(data);
                    Map<String, Object> map = JsonUtil.toMap(json);
                    if (map.get("id") != null) entry.setTargetId(String.valueOf(map.get("id")));
                }
            } catch (Exception ignored) {
            }
        }
        auditMapper.insert(entry);
    }

    private String sanitizeArgs(Object[] args) {
        if (args == null || args.length == 0) return null;
        try {
            List<Object> list = new ArrayList<>();
            for (Object a : args) {
                if (a == null || a instanceof HttpServletRequest || a instanceof HttpServletResponse || a instanceof MultipartFile
                        || a instanceof byte[]) {
                    continue;
                }
                if (a instanceof String s) {
                    list.add(truncate(s, 300));
                } else {
                    Object tree = JsonUtil.mapper().valueToTree(a);
                    mask(tree);
                    list.add(tree);
                }
            }
            return truncate(JsonUtil.toJson(list), 2000);
        } catch (Exception e) {
            return null;
        }
    }

    private void mask(Object node) {
        if (node instanceof com.fasterxml.jackson.databind.node.ObjectNode obj) {
            List<String> names = new ArrayList<>();
            obj.fieldNames().forEachRemaining(names::add);
            for (String n : names) {
                String lower = n.toLowerCase();
                if (lower.contains("password") || lower.contains("secret") || lower.contains("token")) {
                    obj.put(n, "***");
                } else {
                    mask(obj.get(n));
                }
            }
        } else if (node instanceof com.fasterxml.jackson.databind.node.ArrayNode arr) {
            arr.forEach(this::mask);
        }
    }

    private HttpServletRequest currentRequest() {
        try {
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
                return attrs.getRequest();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static String clientIp(HttpServletRequest request) {
        if (request == null) return null;
        String ip = request.getHeader("X-Forwarded-For");
        if (ip != null && !ip.isBlank()) return truncate(ip.split(",")[0].trim(), 60);
        return request.getRemoteAddr();
    }

    private static String truncate(String s, int len) {
        if (s == null) return null;
        return s.length() <= len ? s : s.substring(0, len);
    }
}
