package com.storepilot.modules.purchase.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class PurchaseDtos {

    public record SupplierReq(
            @NotBlank(message = "供应商编码不能为空") @Pattern(regexp = "^[A-Za-z0-9_-]{2,30}$", message = "供应商编码需为 2-30 位字母、数字、下划线或短横线") String code,
            @NotBlank(message = "供应商名称不能为空") @Size(max = 100, message = "名称过长") String name,
            String contactName,
            @Pattern(regexp = "^$|^[0-9+\\- ]{6,20}$", message = "联系电话格式不正确") String phone,
            @Email(message = "邮箱格式不正确") String email,
            String address, String bankName, String bankAccount, String taxNo,
            @Pattern(regexp = "^(cash|weekly|monthly)$", message = "结算方式不合法") String settlementType,
            @Pattern(regexp = "^(active|disabled)$", message = "状态不合法") String status,
            String remark) {}

    public record SupplierVO(Long id, String code, String name, String contactName, String phone, String email, String address,
                             String bankName, String bankAccount, String taxNo, String settlementType, String status, String remark,
                             long orderCount, LocalDateTime createdAt) {}

    public record OrderItemReq(
            @NotNull(message = "请选择 SKU") Long skuId,
            @NotNull(message = "采购数量不能为空") @DecimalMin(value = "0.001", message = "采购数量必须大于 0") BigDecimal qty,
            @NotNull(message = "采购单价不能为空") @DecimalMin(value = "0", message = "采购单价不能为负") BigDecimal unitCost,
            String remark) {}

    public record OrderReq(
            @NotNull(message = "请选择收货仓库") Long warehouseId,
            @NotNull(message = "请选择供应商") Long supplierId,
            @Size(max = 500, message = "备注过长") String remark,
            @NotEmpty(message = "请添加采购商品") @Valid List<OrderItemReq> items) {}

    public record ReceiveItemReq(
            @NotNull(message = "缺少采购明细") Long orderItemId,
            @NotNull(message = "收货数量不能为空") @DecimalMin(value = "0.001", message = "收货数量必须大于 0") BigDecimal qty) {}

    public record ReceiveReq(
            @NotEmpty(message = "请填写收货明细") @Valid List<ReceiveItemReq> items,
            String remark,
            @NotBlank(message = "缺少幂等键") @Size(max = 80, message = "幂等键过长") String idempotencyKey) {}

    public record ReturnItemReq(
            @NotNull(message = "请选择 SKU") Long skuId,
            @NotNull(message = "退货数量不能为空") @DecimalMin(value = "0.001", message = "退货数量必须大于 0") BigDecimal qty,
            @NotNull(message = "退货单价不能为空") @DecimalMin(value = "0", message = "退货单价不能为负") BigDecimal unitCost) {}

    public record ReturnReq(
            @NotNull(message = "请选择退货仓库") Long warehouseId,
            @NotNull(message = "请选择供应商") Long supplierId,
            Long orderId,
            @Size(max = 300, message = "原因过长") String reason,
            @NotEmpty(message = "请添加退货商品") @Valid List<ReturnItemReq> items) {}

    public record ReasonReq(@Size(max = 300, message = "原因过长") String reason) {}

    public record OrderItemVO(Long id, Long skuId, String skuCode, String skuName, String unit, BigDecimal qty, BigDecimal receivedQty,
                              BigDecimal unitCost, BigDecimal amount, String remark) {}

    public record OrderVO(Long id, String orderNo, Long storeId, String storeName, Long warehouseId, String warehouseName,
                          Long supplierId, String supplierName, String status, BigDecimal totalQty, BigDecimal totalAmount,
                          String remark, String source, String createdByName, LocalDateTime submittedAt, String approvedByName,
                          LocalDateTime approvedAt, String rejectReason, LocalDateTime completedAt, LocalDateTime createdAt,
                          Integer itemCount, BigDecimal receivedQty) {}

    public record ReceiptItemVO(Long id, Long orderItemId, Long skuId, String skuCode, String skuName, BigDecimal qty,
                                BigDecimal unitCost, BigDecimal amount) {}

    public record ReceiptVO(Long id, String receiptNo, Long orderId, Long storeId, String storeName, Long warehouseId,
                            String warehouseName, String receivedByName, LocalDateTime receivedAt, BigDecimal totalQty,
                            BigDecimal totalAmount, String remark, Integer itemCount) {}

    public record ReceiptDetailVO(ReceiptVO header, List<ReceiptItemVO> items) {}

    public record OrderDetailVO(OrderVO header, List<OrderItemVO> items, List<ReceiptVO> receipts) {}

    public record ReturnItemVO(Long id, Long skuId, String skuCode, String skuName, BigDecimal qty, BigDecimal unitCost, BigDecimal amount) {}

    public record ReturnVO(Long id, String returnNo, Long storeId, String storeName, Long warehouseId, String warehouseName,
                           Long supplierId, String supplierName, Long orderId, String orderNo, String status, BigDecimal totalQty,
                           BigDecimal totalAmount, String reason, String createdByName, String approvedByName, LocalDateTime approvedAt,
                           String rejectReason, LocalDateTime completedAt, LocalDateTime createdAt, Integer itemCount) {}

    public record ReturnDetailVO(ReturnVO header, List<ReturnItemVO> items) {}
}
