package com.storepilot.modules.system.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.security.Audit;
import com.storepilot.common.security.RequirePermission;
import com.storepilot.modules.system.dto.StaffDtos.*;
import com.storepilot.modules.system.service.StaffService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "员工、角色与权限")
@RestController
@RequestMapping("/api/v1/staff")
@RequiredArgsConstructor
public class StaffController {

    private final StaffService staffService;

    @Operation(summary = "员工列表（支持关键词、状态、角色、门店筛选）")
    @GetMapping("/users")
    @RequirePermission("staff:view")
    public ApiResponse<PageResult<UserVO>> users(@RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(required = false) Long roleId,
                                                 @RequestParam(required = false) Long storeId, PageQuery pq) {
        return ApiResponse.ok(staffService.listUsers(keyword, status, roleId, storeId, pq));
    }

    @Operation(summary = "员工详情")
    @GetMapping("/users/{id}")
    @RequirePermission("staff:view")
    public ApiResponse<UserVO> user(@PathVariable Long id) {
        return ApiResponse.ok(staffService.getUser(id));
    }

    @Operation(summary = "新建员工（未填密码则生成随机初始密码并仅返回一次）")
    @PostMapping("/users")
    @RequirePermission("staff:manage")
    @Audit(module = "staff", action = "新建员工")
    public ApiResponse<ResetPasswordResult> createUser(@Valid @RequestBody UserCreateReq req) {
        return ApiResponse.ok(staffService.createUser(req));
    }

    @Operation(summary = "编辑员工角色与门店授权")
    @PutMapping("/users/{id}")
    @RequirePermission("staff:manage")
    @Audit(module = "staff", action = "编辑员工")
    public ApiResponse<UserVO> updateUser(@PathVariable Long id, @Valid @RequestBody UserUpdateReq req) {
        return ApiResponse.ok(staffService.updateUser(id, req));
    }

    @Operation(summary = "重置密码（旧会话全部失效）")
    @PostMapping("/users/{id}/reset-password")
    @RequirePermission("staff:manage")
    @Audit(module = "staff", action = "重置员工密码")
    public ApiResponse<ResetPasswordResult> resetPassword(@PathVariable Long id, @Valid @RequestBody ResetPasswordReq req) {
        String generated = staffService.resetPassword(id, req.newPassword());
        return ApiResponse.ok(new ResetPasswordResult(generated));
    }

    @Operation(summary = "启用/禁用员工（禁用后会话立即失效）")
    @PatchMapping("/users/{id}/status")
    @RequirePermission("staff:manage")
    @Audit(module = "staff", action = "启停员工")
    public ApiResponse<Void> changeStatus(@PathVariable Long id, @Valid @RequestBody StatusReq req) {
        staffService.changeStatus(id, req.status());
        return ApiResponse.ok();
    }

    @Operation(summary = "删除员工")
    @DeleteMapping("/users/{id}")
    @RequirePermission("staff:manage")
    @Audit(module = "staff", action = "删除员工")
    public ApiResponse<Void> deleteUser(@PathVariable Long id) {
        staffService.deleteUser(id);
        return ApiResponse.ok();
    }

    @Operation(summary = "角色列表（含权限点）")
    @GetMapping("/roles")
    @RequirePermission("staff:view")
    public ApiResponse<List<RoleVO>> roles() {
        return ApiResponse.ok(staffService.listRoles());
    }

    @Operation(summary = "新建角色")
    @PostMapping("/roles")
    @RequirePermission("staff:manage")
    @Audit(module = "staff", action = "新建角色")
    public ApiResponse<RoleVO> createRole(@Valid @RequestBody RoleReq req) {
        return ApiResponse.ok(staffService.saveRole(null, req));
    }

    @Operation(summary = "编辑角色权限与数据范围")
    @PutMapping("/roles/{id}")
    @RequirePermission("staff:manage")
    @Audit(module = "staff", action = "编辑角色")
    public ApiResponse<RoleVO> updateRole(@PathVariable Long id, @Valid @RequestBody RoleReq req) {
        return ApiResponse.ok(staffService.saveRole(id, req));
    }

    @Operation(summary = "删除角色（系统角色或使用中的角色不可删除）")
    @DeleteMapping("/roles/{id}")
    @RequirePermission("staff:manage")
    @Audit(module = "staff", action = "删除角色")
    public ApiResponse<Void> deleteRole(@PathVariable Long id) {
        staffService.deleteRole(id);
        return ApiResponse.ok();
    }

    @Operation(summary = "全部权限点")
    @GetMapping("/permissions")
    @RequirePermission("staff:view")
    public ApiResponse<List<PermissionVO>> permissions() {
        return ApiResponse.ok(staffService.listPermissions());
    }

    @Operation(summary = "本租户登录日志")
    @GetMapping("/login-logs")
    @RequirePermission("staff:view")
    public ApiResponse<PageResult<LoginLogVO>> loginLogs(@RequestParam(required = false) String username, PageQuery pq) {
        return ApiResponse.ok(staffService.loginLogs(username, pq));
    }
}
