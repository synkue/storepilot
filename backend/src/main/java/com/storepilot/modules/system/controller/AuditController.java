package com.storepilot.modules.system.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.RequirePermission;
import com.storepilot.modules.system.entity.AudOperationLog;
import com.storepilot.modules.system.mapper.AudOperationLogMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@Tag(name = "操作审计日志")
@RestController
@RequestMapping("/api/v1/audit-logs")
@RequiredArgsConstructor
public class AuditController {

    private final AudOperationLogMapper auditLogMapper;

    @Operation(summary = "租户操作审计日志（分页）")
    @GetMapping
    @RequirePermission("audit:view")
    public ApiResponse<PageResult<AudOperationLog>> list(@RequestParam(required = false) String module,
                                                         @RequestParam(required = false) String keyword,
                                                         @RequestParam(required = false) Boolean success,
                                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                                                         PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<AudOperationLog> w = new LambdaQueryWrapper<>();
        w.eq(AudOperationLog::getTenantId, tenantId);
        if (module != null && !module.isBlank()) w.eq(AudOperationLog::getModule, module.trim());
        if (success != null) w.eq(AudOperationLog::getSuccess, success);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            w.and(q -> q.like(AudOperationLog::getAction, kw).or().like(AudOperationLog::getSummary, kw)
                    .or().like(AudOperationLog::getUsername, kw));
        }
        if (startDate != null) w.ge(AudOperationLog::getCreatedAt, startDate.atStartOfDay());
        if (endDate != null) w.lt(AudOperationLog::getCreatedAt, endDate.plusDays(1).atStartOfDay());
        w.orderByDesc(AudOperationLog::getId);
        Page<AudOperationLog> page = auditLogMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), w);
        return ApiResponse.ok(PageResult.of(page));
    }
}
