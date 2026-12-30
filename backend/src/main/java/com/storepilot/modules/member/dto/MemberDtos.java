package com.storepilot.modules.member.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class MemberDtos {

    public record LevelReq(
            @NotBlank(message = "等级名称不能为空") @Size(max = 40, message = "名称过长") String name,
            @NotNull(message = "升级积分不能为空") @Min(value = 0, message = "升级积分不能为负") Integer minPoints,
            @NotNull(message = "折扣不能为空") @DecimalMin(value = "0.10", message = "折扣需在 0.10~1.00 之间")
            @DecimalMax(value = "1.00", message = "折扣需在 0.10~1.00 之间") BigDecimal discount,
            @NotNull(message = "积分倍率不能为空") @DecimalMin(value = "0", message = "积分倍率不能为负")
            @DecimalMax(value = "100", message = "积分倍率过大") BigDecimal pointsRate,
            Integer sort) {}

    public record LevelVO(Long id, String name, Integer minPoints, BigDecimal discount, BigDecimal pointsRate,
                          Boolean isDefault, Integer sort, long memberCount) {}

    public record MemberReq(
            @NotBlank(message = "会员姓名不能为空") @Size(max = 60, message = "姓名过长") String name,
            @NotBlank(message = "手机号不能为空") @Pattern(regexp = "^1[3-9]\\d{9}$", message = "请输入 11 位有效手机号") String phone,
            @Pattern(regexp = "^(male|female|unknown)$", message = "性别不合法") String gender,
            LocalDate birthday,
            Long levelId,
            List<String> tags,
            @Size(max = 255, message = "备注过长") String remark) {}

    public record StatusReq(@NotBlank(message = "状态不能为空") @Pattern(regexp = "^(active|disabled)$", message = "状态不合法") String status) {}

    public record MemberVO(Long id, String memberNo, String name, String phone, String gender, LocalDate birthday, Long levelId,
                           String levelName, BigDecimal levelDiscount, Integer points, BigDecimal balance, BigDecimal totalConsumed,
                           Integer orderCount, LocalDateTime lastVisitAt, List<String> tags, String remark, String status,
                           Long registeredStoreId, LocalDateTime createdAt) {}

    public record PointsAdjustReq(
            @NotNull(message = "调整积分不能为空") @Min(value = -10000000, message = "积分超出范围")
            @Max(value = 10000000, message = "积分超出范围") Integer points,
            @NotBlank(message = "请填写调整原因") @Size(max = 200, message = "原因过长") String remark) {}

    public record BalanceAdjustReq(
            @NotNull(message = "调整金额不能为空") @DecimalMin(value = "-1000000", message = "金额超出范围")
            @DecimalMax(value = "1000000", message = "金额超出范围") BigDecimal amount,
            @NotBlank(message = "请填写调整原因") @Size(max = 200, message = "原因过长") String remark) {}

    public record RechargeReq(
            @NotNull(message = "充值金额不能为空") @DecimalMin(value = "0.01", message = "充值金额必须大于 0")
            @DecimalMax(value = "1000000", message = "单笔充值金额过大") BigDecimal amount,
            @Pattern(regexp = "^(cash|wechat|alipay|bank_card)$", message = "不支持的支付方式") String method,
            @Size(max = 200, message = "备注过长") String remark) {}

    public record PointsLogVO(Long id, String type, Integer points, Integer beforePoints, Integer afterPoints, Long orderId,
                              Long refundId, String remark, String operatorName, LocalDateTime createdAt) {}

    public record BalanceLogVO(Long id, String type, BigDecimal amount, BigDecimal beforeBalance, BigDecimal afterBalance,
                               Long orderId, String remark, String operatorName, LocalDateTime createdAt) {}
}
