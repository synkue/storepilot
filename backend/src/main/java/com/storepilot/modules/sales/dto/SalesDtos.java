package com.storepilot.modules.sales.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class SalesDtos {

    // ---------- POS 收银 ----------

    public record CartItemReq(
            @NotNull(message = "请选择商品") Long skuId,
            @NotNull(message = "数量不能为空") @DecimalMin(value = "0.001", message = "数量必须大于 0") BigDecimal qty) {}

    public record PaymentReq(
            @NotBlank(message = "请选择支付方式")
            @Pattern(regexp = "^(cash|wechat|alipay|bank_card|balance)$", message = "不支持的支付方式") String method,
            @NotNull(message = "支付金额不能为空") @DecimalMin(value = "0", message = "支付金额不能为负") BigDecimal amount,
            @DecimalMin(value = "0", message = "实收金额不能为负") BigDecimal tenderedAmount) {}

    public record PricePreviewReq(
            @NotNull(message = "请选择门店") Long storeId,
            Long memberId,
            @NotEmpty(message = "请添加商品") @Valid List<CartItemReq> items,
            @Size(max = 30, message = "优惠券码过长") String couponCode,
            @Min(value = 0, message = "积分不能为负") Integer pointsToUse,
            @DecimalMin(value = "0", message = "整单优惠不能为负") BigDecimal manualDiscount) {}

    public record CheckoutReq(
            @NotNull(message = "请选择门店") Long storeId,
            Long memberId,
            @NotEmpty(message = "请添加商品") @Valid List<CartItemReq> items,
            @Size(max = 30, message = "优惠券码过长") String couponCode,
            @Min(value = 0, message = "积分不能为负") Integer pointsToUse,
            @DecimalMin(value = "0", message = "整单优惠不能为负") BigDecimal manualDiscount,
            @Valid List<PaymentReq> payments,
            @Size(max = 255, message = "备注过长") String remark,
            @Size(max = 80, message = "幂等键过长") String clientRequestId) {}

    public record PriceLineVO(Long skuId, String skuCode, String skuName, String barcode, String unit, BigDecimal qty,
                              BigDecimal listPrice, BigDecimal listAmount, BigDecimal discountAmount, BigDecimal couponAmount,
                              BigDecimal payableAmount, BigDecimal unitPayable, List<String> appliedPromotions) {}

    public record PricePreviewVO(List<PriceLineVO> lines, BigDecimal totalQty, BigDecimal totalAmount,
                                 BigDecimal promotionAmount, BigDecimal memberDiscountAmount, BigDecimal orderPromotionAmount,
                                 BigDecimal manualDiscountAmount, BigDecimal couponAmount, BigDecimal pointsAmount,
                                 BigDecimal discountAmount, BigDecimal payableAmount, Integer pointsUsed, BigDecimal pointsRate,
                                 String couponName, String couponNote, Long memberId, String memberName, String memberLevel,
                                 BigDecimal memberDiscount, Integer memberPoints, BigDecimal memberBalance) {}

    public record PaymentVO(Long id, String method, String methodName, BigDecimal amount, BigDecimal tenderedAmount,
                            BigDecimal changeAmount, String status, BigDecimal refundedAmount, String channelMode,
                            String transactionNo, LocalDateTime paidAt) {}

    public record OrderItemVO(Long id, Long skuId, String skuCode, String skuName, String unit, String barcode, BigDecimal qty,
                              BigDecimal listPrice, BigDecimal listAmount, BigDecimal salePrice, BigDecimal discountAmount,
                              BigDecimal couponAmount, BigDecimal payableAmount, BigDecimal unitCost, BigDecimal costAmount,
                              BigDecimal refundedQty, BigDecimal refundedAmount, String promotionSnapshot) {}

    public record OrderVO(Long id, String orderNo, Long storeId, String storeName, Long warehouseId, Long shiftId, String shiftNo,
                          Long cashierId, String cashierName, Long memberId, String memberName, String memberPhone, String status,
                          BigDecimal totalQty, BigDecimal totalAmount, BigDecimal discountAmount, BigDecimal couponAmount,
                          BigDecimal pointsAmount, BigDecimal payableAmount, BigDecimal receivedAmount, BigDecimal changeAmount,
                          BigDecimal refundedAmount, Integer pointsEarned, Integer pointsUsed, LocalDate bizDate, String remark,
                          LocalDateTime createdAt, List<OrderItemVO> items, List<PaymentVO> payments) {}

    // ---------- 挂单 ----------

    public record HoldReq(
            @NotNull(message = "请选择门店") Long storeId,
            Long memberId,
            @NotEmpty(message = "请添加商品") @Valid List<CartItemReq> items,
            @Size(max = 255, message = "备注过长") String remark) {}

    public record HoldItemVO(Long skuId, String skuCode, String skuName, String barcode, String unit, BigDecimal qty, BigDecimal listPrice) {}

    public record HoldVO(Long id, String holdNo, Long storeId, String storeName, Long cashierId, String cashierName, Long memberId,
                         String memberName, String memberPhone, List<HoldItemVO> items, String remark, String status,
                         LocalDateTime createdAt, LocalDateTime resumedAt) {}

    // ---------- 退款 ----------

    public record RefundItemReq(
            @NotNull(message = "缺少订单明细") Long orderItemId,
            @NotNull(message = "退货数量不能为空") @DecimalMin(value = "0.001", message = "退货数量必须大于 0") BigDecimal qty) {}

    public record RefundReq(
            @NotNull(message = "请选择原订单") Long orderId,
            @NotEmpty(message = "请选择退货商品") @Valid List<RefundItemReq> items,
            Boolean restock,
            @Size(max = 255, message = "退款原因过长") String reason,
            @Size(max = 80, message = "幂等键过长") String clientRequestId) {}

    public record RefundItemVO(Long id, Long orderItemId, Long skuId, String skuCode, String skuName, BigDecimal qty,
                               BigDecimal amount, BigDecimal costAmount, Boolean restock) {}

    public record RefundPaymentVO(Long id, Long paymentId, String method, String methodName, BigDecimal amount) {}

    public record RefundVO(Long id, Long orderId, String orderNo, Long storeId, String storeName, String refundNo, String type,
                           BigDecimal amount, BigDecimal costAmount, String reason, Boolean restock, String status, Long operatorId,
                           String operatorName, LocalDateTime createdAt, List<RefundItemVO> items, List<RefundPaymentVO> payments,
                           OrderVO order) {}

    // ---------- 交班 ----------

    public record ShiftOpenReq(
            @NotNull(message = "请选择门店") Long storeId,
            @DecimalMin(value = "0", message = "备用金不能为负") BigDecimal openingCash) {}

    public record ShiftCloseReq(
            @NotNull(message = "请填写实盘现金") @DecimalMin(value = "0", message = "实盘现金不能为负") BigDecimal actualCash,
            @Size(max = 255, message = "备注过长") String remark) {}

    public record ShiftVO(Long id, String shiftNo, Long storeId, String storeName, Long cashierId, String cashierName, String status,
                          BigDecimal openingCash, LocalDateTime startedAt, LocalDateTime endedAt, Integer orderCount,
                          BigDecimal salesAmount, BigDecimal refundAmount, Integer refundCount, BigDecimal cashSales,
                          BigDecimal cashRefund, BigDecimal expectedCash, BigDecimal actualCash, BigDecimal cashDiff, String remark,
                          boolean live) {}
}
