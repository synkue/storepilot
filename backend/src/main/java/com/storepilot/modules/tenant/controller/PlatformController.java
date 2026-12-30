package com.storepilot.modules.tenant.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.security.Audit;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.RequirePlatformAdmin;
import com.storepilot.modules.tenant.dto.PlatformDtos.*;
import com.storepilot.modules.tenant.dto.TenantDtos.*;
import com.storepilot.modules.tenant.service.PlatformService;
import com.storepilot.modules.tenant.service.TenantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "平台运营管理")
@RestController
@RequestMapping("/api/v1/platform")
@RequirePlatformAdmin
@RequiredArgsConstructor
public class PlatformController {

    private final PlatformService platformService;
    private final TenantService tenantService;

    @Operation(summary = "平台运营看板")
    @GetMapping("/dashboard")
    public ApiResponse<PlatformDashboard> dashboard() {
        return ApiResponse.ok(platformService.dashboard());
    }

    @Operation(summary = "套餐列表")
    @GetMapping("/plans")
    public ApiResponse<List<PlanVO>> plans() {
        return ApiResponse.ok(platformService.listPlans());
    }

    @Operation(summary = "新建套餐")
    @PostMapping("/plans")
    @Audit(module = "platform", action = "新建套餐")
    public ApiResponse<PlanVO> createPlan(@Valid @RequestBody PlanReq req) {
        return ApiResponse.ok(platformService.savePlan(null, req));
    }

    @Operation(summary = "编辑套餐")
    @PutMapping("/plans/{id}")
    @Audit(module = "platform", action = "编辑套餐")
    public ApiResponse<PlanVO> updatePlan(@PathVariable Long id, @Valid @RequestBody PlanReq req) {
        return ApiResponse.ok(platformService.savePlan(id, req));
    }

    @Operation(summary = "启用/停用套餐")
    @PatchMapping("/plans/{id}/status")
    @Audit(module = "platform", action = "启停套餐")
    public ApiResponse<PlanVO> togglePlan(@PathVariable Long id, @RequestParam Boolean active) {
        return ApiResponse.ok(platformService.togglePlan(id, active));
    }

    @Operation(summary = "租户列表")
    @GetMapping("/tenants")
    public ApiResponse<PageResult<TenantInfoVO>> tenants(@RequestParam(required = false) String keyword,
                                                         @RequestParam(required = false) String status, PageQuery pq) {
        return ApiResponse.ok(platformService.listTenants(keyword, status, pq));
    }

    @Operation(summary = "新建租户（自动初始化门店、仓库、角色、管理员和会员等级）")
    @PostMapping("/tenants")
    @Audit(module = "platform", action = "新建租户")
    public ApiResponse<CreateTenantResult> createTenant(@Valid @RequestBody TenantCreateReq req) {
        return ApiResponse.ok(tenantService.createTenant(req, AuthContext.userId()));
    }

    @Operation(summary = "租户详情")
    @GetMapping("/tenants/{id}")
    public ApiResponse<TenantInfoVO> tenant(@PathVariable Long id) {
        return ApiResponse.ok(tenantService.info(id));
    }

    @Operation(summary = "编辑租户基本信息")
    @PutMapping("/tenants/{id}")
    @Audit(module = "platform", action = "编辑租户")
    public ApiResponse<TenantInfoVO> updateTenant(@PathVariable Long id, @Valid @RequestBody TenantUpdateReq req) {
        return ApiResponse.ok(tenantService.updateInfo(id, req));
    }

    @Operation(summary = "变更租户状态（active/trial/suspended/expired）")
    @PostMapping("/tenants/{id}/status")
    @Audit(module = "platform", action = "变更租户状态")
    public ApiResponse<TenantInfoVO> changeStatus(@PathVariable Long id, @Valid @RequestBody TenantStatusReq req) {
        return ApiResponse.ok(tenantService.changeStatus(id, req, AuthContext.username()));
    }

    @Operation(summary = "租户续费/变更套餐（线下记账，不伪造在线支付）")
    @PostMapping("/tenants/{id}/renew")
    @Audit(module = "platform", action = "租户续费")
    public ApiResponse<TenantInfoVO> renew(@PathVariable Long id, @Valid @RequestBody RenewReq req) {
        return ApiResponse.ok(tenantService.renew(id, req, AuthContext.userId()));
    }

    @Operation(summary = "租户订阅记录")
    @GetMapping("/tenants/{id}/subscriptions")
    public ApiResponse<List<SubscriptionVO>> subscriptions(@PathVariable Long id) {
        return ApiResponse.ok(tenantService.subscriptions(id));
    }

    @Operation(summary = "删除租户（软删除并禁用其全部账号）")
    @DeleteMapping("/tenants/{id}")
    @Audit(module = "platform", action = "删除租户")
    public ApiResponse<Void> deleteTenant(@PathVariable Long id) {
        tenantService.deleteTenant(id);
        return ApiResponse.ok();
    }

    @Operation(summary = "平台级审计日志（平台管理员访问租户相关数据均有记录）")
    @GetMapping("/audit-logs")
    public ApiResponse<PageResult<AuditLogVO>> auditLogs(@RequestParam(required = false) String keyword,
                                                         @RequestParam(required = false) String module, PageQuery pq) {
        return ApiResponse.ok(platformService.auditLogs(keyword, module, pq));
    }
}
