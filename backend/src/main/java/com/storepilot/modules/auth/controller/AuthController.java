package com.storepilot.modules.auth.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.security.Audit;
import com.storepilot.modules.auth.dto.AuthDtos.*;
import com.storepilot.modules.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "认证与会话")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "账号密码登录（平台管理员与租户用户共用）")
    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest req, HttpServletRequest request) {
        return ApiResponse.ok(authService.login(req, request));
    }

    @Operation(summary = "当前登录用户信息、权限与授权门店")
    @GetMapping("/me")
    public ApiResponse<UserInfo> me() {
        return ApiResponse.ok(authService.me());
    }

    @Operation(summary = "修改密码（使旧会话全部失效）")
    @PostMapping("/change-password")
    @Audit(module = "auth", action = "修改密码")
    public ApiResponse<ChangePasswordResponse> changePassword(@Valid @RequestBody ChangePasswordRequest req) {
        return ApiResponse.ok(authService.changePassword(req));
    }

    @Operation(summary = "退出登录（前端清除令牌；会话基于无状态 JWT）")
    @PostMapping("/logout")
    public ApiResponse<Void> logout() {
        return ApiResponse.ok();
    }
}
