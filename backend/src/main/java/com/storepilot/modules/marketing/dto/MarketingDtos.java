package com.storepilot.modules.marketing.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class MarketingDtos {

    public record CouponReq(
            @NotBlank(message = "优惠券名称不能为空") @Size(max = 80, message = "名称过长") String name,
            @NotBlank(message = "请选择券类型") @Pattern(regexp = "^(cash|discount)$", message = "券类型不合法") String type,
            @NotNull(message = "面值/折扣不能为空") @DecimalMin(value = "0.01", message = "面值必须大于 0") BigDecimal faceValue,
            @DecimalMin(value = "0", message = "门槛金额不能为负") BigDecimal minAmount,
            @NotNull(message = "发放总量不能为空") @Min(value = 1, message = "发放总量必须大于 0")
            @Max(value = 1000000, message = "发放总量过大") Integer totalQty,
            @Min(value = 1, message = "每人限领至少 1 张") @Max(value = 100, message = "每人限领数量过大") Integer perMemberLimit,
            @NotNull(message = "请选择生效时间") LocalDateTime validFrom,
            @NotNull(message = "请选择失效时间") LocalDateTime validTo,
            @Pattern(regexp = "^(all|category|product)$", message = "适用范围不合法") String scopeType,
            List<Long> scopeIds,
            @Pattern(regexp = "^(active|inactive)$", message = "状态不合法") String status,
            @Size(max = 255, message = "说明过长") String description) {}

    public record CouponVO(Long id, String name, String type, BigDecimal faceValue, BigDecimal minAmount, Integer totalQty,
                           Integer issuedQty, Integer usedQty, Integer remainingQty, Integer perMemberLimit,
                           LocalDateTime validFrom, LocalDateTime validTo, String scopeType, List<Long> scopeIds,
                           String status, String description, LocalDateTime createdAt) {}

    public record GrantReq(
            @NotNull(message = "请选择会员") Long memberId,
            @Min(value = 1, message = "发放数量至少为 1") @Max(value = 50, message = "单次发放数量过大") Integer count) {}

    public record GrantVO(Long id, Long couponId, String couponName, String couponType, BigDecimal couponFaceValue,
                          BigDecimal couponMinAmount, Long memberId, String memberName, String memberPhone, String code,
                          String status, LocalDateTime receivedAt, LocalDateTime expireAt, LocalDateTime usedAt, Long orderId) {}

    public record PromotionReq(
            @NotBlank(message = "活动名称不能为空") @Size(max = 80, message = "名称过长") String name,
            @NotBlank(message = "请选择活动类型")
            @Pattern(regexp = "^(full_reduce|order_discount|category_discount|product_discount)$", message = "活动类型不合法") String type,
            @DecimalMin(value = "0", message = "门槛金额不能为负") BigDecimal thresholdAmount,
            @DecimalMin(value = "0", message = "优惠金额不能为负") BigDecimal discountAmount,
            @DecimalMin(value = "0.01", message = "折扣率不合法") @DecimalMax(value = "0.99", message = "折扣率需在 0.01~0.99 之间") BigDecimal discountRate,
            @Pattern(regexp = "^(all|category|product)$", message = "适用范围不合法") String scopeType,
            List<Long> scopeIds,
            @NotNull(message = "请选择开始时间") LocalDateTime startAt,
            @NotNull(message = "请选择结束时间") LocalDateTime endAt,
            @Pattern(regexp = "^(active|inactive)$", message = "状态不合法") String status,
            Integer priority,
            Boolean memberOnly,
            @Size(max = 255, message = "备注过长") String remark) {}

    public record PromotionVO(Long id, String name, String type, BigDecimal thresholdAmount, BigDecimal discountAmount,
                              BigDecimal discountRate, String scopeType, List<Long> scopeIds, LocalDateTime startAt,
                              LocalDateTime endAt, String status, Integer priority, Boolean memberOnly, String remark,
                              String state, LocalDateTime createdAt) {}
}
