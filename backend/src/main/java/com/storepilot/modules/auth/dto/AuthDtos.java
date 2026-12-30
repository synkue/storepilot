package com.storepilot.modules.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

public class AuthDtos {

    public record LoginRequest(
            @NotBlank(message = "请输入用户名") String username,
            @NotBlank(message = "请输入密码") String password) {}

    public record ChangePasswordRequest(
            @NotBlank(message = "请输入原密码") String oldPassword,
            @NotBlank(message = "请输入新密码") @Size(min = 8, max = 32, message = "新密码长度需为 8-32 位") String newPassword) {}

    public record StoreInfo(Long id, String code, String name, boolean isDefault, String status) {}

    public record UserInfo(
            Long id, String username, String name, String phone, boolean platformAdmin,
            Long tenantId, String tenantName, String tenantStatus, LocalDateTime planExpiresAt,
            boolean mustChangePassword, List<String> permissions, String dataScope,
            List<StoreInfo> stores, Long defaultStoreId, String roleNames) {}

    public record LoginResponse(String token, long expiresIn, UserInfo user) {}

    public record ChangePasswordResponse(String token, long expiresIn) {}
}
