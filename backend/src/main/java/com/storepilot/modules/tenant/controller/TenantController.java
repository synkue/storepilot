package com.storepilot.modules.tenant.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.Audit;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.RequirePermission;
import com.storepilot.modules.tenant.dto.TenantDtos.*;
import com.storepilot.modules.tenant.service.TenantConfigService;
import com.storepilot.modules.tenant.service.TenantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Tag(name = "租户设置")
@RestController
@RequestMapping("/api/v1/tenant")
@RequiredArgsConstructor
public class TenantController {

    private final TenantService tenantService;
    private final TenantConfigService configService;

    @Operation(summary = "当前租户信息、套餐、用量与到期时间")
    @GetMapping("/info")
    public ApiResponse<TenantInfoVO> info() {
        return ApiResponse.ok(tenantService.info(AuthContext.requireTenantId()));
    }

    @Operation(summary = "更新租户基本信息")
    @PutMapping("/info")
    @RequirePermission("setting:manage")
    @Audit(module = "tenant", action = "更新租户信息")
    public ApiResponse<TenantInfoVO> updateInfo(@Valid @RequestBody TenantUpdateReq req) {
        return ApiResponse.ok(tenantService.updateInfo(AuthContext.requireTenantId(), req));
    }

    @Operation(summary = "订阅记录")
    @GetMapping("/subscriptions")
    @RequirePermission("setting:manage")
    public ApiResponse<List<SubscriptionVO>> subscriptions() {
        return ApiResponse.ok(tenantService.subscriptions(AuthContext.requireTenantId()));
    }

    @Operation(summary = "租户业务参数")
    @GetMapping("/settings")
    @RequirePermission("setting:manage")
    public ApiResponse<Map<String, String>> settings() {
        return ApiResponse.ok(configService.all(AuthContext.requireTenantId()));
    }

    @Operation(summary = "更新租户业务参数（负库存开关、AI 补货参数、积分抵扣比例）")
    @PutMapping("/settings")
    @RequirePermission("setting:manage")
    @Audit(module = "tenant", action = "更新业务参数")
    public ApiResponse<Map<String, String>> updateSettings(@RequestBody Map<String, String> values) {
        Long tenantId = AuthContext.requireTenantId();
        if (values.containsKey(TenantConfigService.ALLOW_NEGATIVE_STOCK)) {
            String v = values.get(TenantConfigService.ALLOW_NEGATIVE_STOCK);
            if (!"true".equals(v) && !"false".equals(v)) throw BizException.badRequest("负库存开关只能为 true 或 false");
        }
        validateInt(values, TenantConfigService.AI_LEAD_DAYS, 0, 60);
        validateInt(values, TenantConfigService.AI_REVIEW_DAYS, 0, 30);
        validateInt(values, TenantConfigService.AI_SAFETY_DAYS, 0, 60);
        validateInt(values, TenantConfigService.POINTS_REDEEM_RATE, 1, 10000);
        validateInt(values, TenantConfigService.LOW_STOCK_DEFAULT_MIN, 0, 100000);
        if (values.containsKey(TenantConfigService.AI_SEASON_FACTOR)) {
            try {
                BigDecimal f = new BigDecimal(values.get(TenantConfigService.AI_SEASON_FACTOR));
                if (f.compareTo(new BigDecimal("0.1")) < 0 || f.compareTo(new BigDecimal("5")) > 0) {
                    throw BizException.badRequest("季节系数需在 0.1 ~ 5.0 之间");
                }
            } catch (NumberFormatException e) {
                throw BizException.badRequest("季节系数格式不正确");
            }
        }
        configService.setBatch(tenantId, values);
        return ApiResponse.ok(configService.all(tenantId));
    }

    private void validateInt(Map<String, String> values, String key, int min, int max) {
        if (!values.containsKey(key)) return;
        try {
            int v = Integer.parseInt(values.get(key));
            if (v < min || v > max) throw BizException.badRequest(key + " 需在 " + min + " ~ " + max + " 之间");
        } catch (NumberFormatException e) {
            throw BizException.badRequest(key + " 必须为整数");
        }
    }
}
