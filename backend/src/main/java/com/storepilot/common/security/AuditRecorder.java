package com.storepilot.common.security;

import com.storepilot.modules.system.entity.AudOperationLog;
import com.storepilot.modules.system.mapper.AudOperationLogMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Slf4j
@Component
@RequiredArgsConstructor
public class AuditRecorder {

    private final AudOperationLogMapper auditMapper;

    public void record(String module, String action, String summary, String targetType, String targetId) {
        try {
            AudOperationLog e = new AudOperationLog();
            LoginUser u = AuthContext.current();
            if (u != null) {
                e.setUserId(u.getUserId());
                e.setUsername(u.getUsername());
                e.setTenantId(u.isPlatformAdmin() ? null : u.getTenantId());
            }
            e.setModule(module);
            e.setAction(action);
            e.setSummary(summary == null ? action : (summary.length() > 490 ? summary.substring(0, 490) : summary));
            e.setTargetType(targetType);
            e.setTargetId(targetId);
            e.setSuccess(true);
            try {
                if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
                    HttpServletRequest req = attrs.getRequest();
                    e.setMethod(req.getMethod());
                    e.setPath(req.getRequestURI());
                    e.setIp(AuditAspect.clientIp(req));
                    String sh = req.getHeader("X-Store-Id");
                    if (sh != null && sh.matches("\\d+")) e.setStoreId(Long.valueOf(sh));
                }
            } catch (Exception ignored) {
            }
            auditMapper.insert(e);
        } catch (Exception ex) {
            log.warn("记录审计日志失败: {}", ex.getMessage());
        }
    }
}
