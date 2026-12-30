package com.storepilot.modules.system.dto;

import jakarta.validation.constraints.*;

import java.time.LocalDateTime;
import java.util.List;

public class StaffDtos {

    public record UserCreateReq(
            @NotBlank(message = "用户名不能为空") @Pattern(regexp = "^[a-zA-Z0-9_]{3,30}$", message = "用户名需为 3-30 位字母、数字或下划线") String username,
            @NotBlank(message = "姓名不能为空") @Size(max = 60, message = "姓名过长") String name,
            @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确") String phone,
            @Email(message = "邮箱格式不正确") String email,
            @Size(min = 8, max = 32, message = "密码长度需为 8-32 位") String password,
            @NotEmpty(message = "请至少选择一个角色") List<Long> roleIds,
            @NotEmpty(message = "请至少授权一个门店") List<Long> storeIds,
            Long defaultStoreId,
            String remark) {}

    public record UserUpdateReq(
            @NotBlank(message = "姓名不能为空") @Size(max = 60, message = "姓名过长") String name,
            @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确") String phone,
            @Email(message = "邮箱格式不正确") String email,
            @NotEmpty(message = "请至少选择一个角色") List<Long> roleIds,
            @NotEmpty(message = "请至少授权一个门店") List<Long> storeIds,
            Long defaultStoreId,
            String remark) {}

    public record ResetPasswordReq(@Size(min = 8, max = 32, message = "密码长度需为 8-32 位") String newPassword) {}

    public record StatusReq(@NotBlank(message = "状态不能为空") @Pattern(regexp = "^(active|disabled)$", message = "状态不合法") String status) {}

    public record RoleReq(
            @NotBlank(message = "角色编码不能为空") @Pattern(regexp = "^[a-z0-9_]{2,30}$", message = "角色编码需为 2-30 位小写字母、数字或下划线") String code,
            @NotBlank(message = "角色名称不能为空") @Size(max = 60, message = "角色名称过长") String name,
            @Size(max = 200, message = "描述过长") String description,
            @NotBlank(message = "数据范围不能为空") @Pattern(regexp = "^(all|assigned|self)$", message = "数据范围不合法") String dataScope,
            List<Long> permissionIds) {}

    public record PermissionVO(Long id, String code, String name, String module, String type, Integer sort) {}

    public record RoleVO(Long id, String code, String name, String description, String dataScope, Boolean isSystem,
                         List<Long> permissionIds, List<String> permissionCodes, long userCount, LocalDateTime createdAt) {}

    public record SimpleRoleVO(Long id, String code, String name, String dataScope, Boolean isSystem) {}

    public record UserVO(Long id, String username, String name, String phone, String email, String status,
                         Boolean mustChangePassword, String remark, LocalDateTime lastLoginAt, String lastLoginIp,
                         LocalDateTime createdAt, List<SimpleRoleVO> roles, List<Long> storeIds, Long defaultStoreId,
                         List<String> storeNames) {}

    public record LoginLogVO(Long id, String username, Boolean success, String message, String ip, String userAgent, LocalDateTime createdAt) {}

    public record ResetPasswordResult(String initialPassword) {}
}
