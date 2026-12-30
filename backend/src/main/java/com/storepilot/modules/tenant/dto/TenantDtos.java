package com.storepilot.modules.tenant.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public class TenantDtos {

    public record PlanReq(
            @NotBlank(message = "套餐编码不能为空") @Pattern(regexp = "^[a-z0-9_]{2,30}$", message = "套餐编码只能包含小写字母、数字、下划线") String code,
            @NotBlank(message = "套餐名称不能为空") String name,
            String description,
            @NotNull(message = "月付价格不能为空") @DecimalMin(value = "0", message = "价格不能为负") BigDecimal priceMonthly,
            @NotNull(message = "年付价格不能为空") @DecimalMin(value = "0", message = "价格不能为负") BigDecimal priceYearly,
            @NotNull @Min(value = 0, message = "试用天数不能为负") Integer trialDays,
            @NotNull @Min(value = 1, message = "门店上限至少为 1") Integer maxStores,
            @NotNull @Min(value = 1, message = "员工上限至少为 1") Integer maxUsers,
            List<String> features,
            Boolean isActive,
            Integer sort) {}

    public record TenantCreateReq(
            @NotBlank(message = "租户编码不能为空") @Pattern(regexp = "^[a-z0-9_]{2,30}$", message = "租户编码只能包含小写字母、数字、下划线") String code,
            @NotBlank(message = "企业名称不能为空") String name,
            String industry,
            String contactName,
            @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "联系电话格式不正确") String contactPhone,
            @Email(message = "邮箱格式不正确") String contactEmail,
            @NotNull(message = "请选择套餐") Long planId,
            @NotBlank(message = "管理员用户名不能为空") @Pattern(regexp = "^[a-zA-Z0-9_]{3,30}$", message = "用户名需为 3-30 位字母、数字或下划线") String adminUsername,
            @NotBlank(message = "管理员姓名不能为空") String adminName,
            String adminPassword,
            String storeName,
            Integer durationMonths,
            Boolean paid,
            String paymentChannel,
            String remark) {}

    public record TenantUpdateReq(
            @NotBlank(message = "企业名称不能为空") String name,
            String industry,
            String contactName,
            @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "联系电话格式不正确") String contactPhone,
            @Email(message = "邮箱格式不正确") String contactEmail,
            String remark) {}

    public record TenantStatusReq(
            @NotBlank(message = "状态不能为空") @Pattern(regexp = "^(active|suspended|trial|expired)$", message = "状态不合法") String status,
            String remark) {}

    public record RenewReq(
            @NotNull(message = "请选择套餐") Long planId,
            @NotNull(message = "续费月数不能为空") @Min(value = 1, message = "续费月数至少为 1") @Max(value = 120, message = "续费月数不能超过 120") Integer months,
            @DecimalMin(value = "0", message = "金额不能为负") BigDecimal amount,
            @Pattern(regexp = "^(offline_paid|pending|waived)$", message = "支付状态不合法") String paymentStatus,
            String paymentChannel,
            String remark) {}

    public record UsageVO(long stores, int maxStores, long users, int maxUsers) {}

    public record SubscriptionVO(Long id, Long planId, String planName, String status, LocalDateTime startAt, LocalDateTime endAt,
                                 BigDecimal amount, String paymentStatus, String paymentChannel, String remark, LocalDateTime createdAt) {}

    public record TenantInfoVO(Long id, String code, String name, String industry, String contactName, String contactPhone,
                               String contactEmail, String status, String effectiveStatus, Long planId, String planName,
                               LocalDateTime planExpiresAt, LocalDateTime trialEndsAt, Long daysLeft, String remark,
                               UsageVO usage, List<String> features, Map<String, Object> plan, LocalDateTime createdAt) {}

    public record CreateTenantResult(TenantInfoVO tenant, String adminUsername, String initialPassword, Long storeId) {}
}
