package com.storepilot.modules.inventory.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class InventoryDtos {

    public record StockRowVO(Long id, Long storeId, String storeName, Long warehouseId, String warehouseName, Long skuId,
                             String skuCode, String skuName, String spuName, String barcode, String unit, String specText,
                             BigDecimal qty, BigDecimal storeQty, BigDecimal lockedQty, BigDecimal avgCost, BigDecimal totalCost,
                             BigDecimal storeAmount, BigDecimal minQty, BigDecimal maxQty, String warning) {}

    public record StockSummaryVO(long skuCount, BigDecimal totalQty, BigDecimal totalCost, long warningCount) {}

    public record StockLogVO(Long id, Long storeId, String storeName, Long warehouseId, String warehouseName, Long skuId,
                             String skuCode, String skuName, String bizType, String bizTypeLabel, String orderNo,
                             BigDecimal qtyBefore, BigDecimal changeQty, BigDecimal qtyAfter, BigDecimal unitCost, BigDecimal amount,
                             String operatorName, String remark, LocalDateTime createdAt) {}

    public record RuleReq(
            @NotNull(message = "请选择门店") Long storeId,
            @NotNull(message = "请选择 SKU") Long skuId,
            @NotNull(message = "最低库存不能为空") @DecimalMin(value = "0", message = "最低库存不能为负") BigDecimal minQty,
            @DecimalMin(value = "0", message = "最高库存不能为负") BigDecimal maxQty,
            Boolean isActive) {}

    public record RuleVO(Long id, Long storeId, String storeName, Long skuId, String skuCode, String skuName, String unit,
                         BigDecimal minQty, BigDecimal maxQty, Boolean isActive, BigDecimal currentQty) {}

    public record WarningVO(Long ruleId, Long storeId, String storeName, Long skuId, String skuCode, String skuName, String unit,
                            BigDecimal qty, BigDecimal minQty, BigDecimal maxQty, BigDecimal avgCost, BigDecimal stockAmount, String type) {}

    public record StocktakeCreateReq(
            @NotNull(message = "请选择盘点仓库") Long warehouseId,
            @NotBlank(message = "请输入盘点任务名称") @Size(max = 100, message = "名称过长") String name,
            List<Long> skuIds,
            String remark) {}

    public record StocktakeCountItem(@NotNull(message = "缺少盘点明细 ID") Long itemId,
                                     @DecimalMin(value = "0", message = "实盘数量不能为负") BigDecimal actualQty,
                                     String remark) {}

    public record StocktakeCountReq(@NotEmpty(message = "盘点明细不能为空") List<StocktakeCountItem> items) {}

    public record StocktakeItemVO(Long id, Long skuId, String skuCode, String skuName, String unit, BigDecimal systemQty,
                                  BigDecimal actualQty, BigDecimal diffQty, BigDecimal avgCost, BigDecimal diffAmount, String remark) {}

    public record StocktakeVO(Long id, Long storeId, String storeName, Long warehouseId, String warehouseName, String stocktakeNo,
                              String name, String status, String remark, String createdByName, String reviewedByName,
                              LocalDateTime reviewedAt, String reviewRemark, LocalDateTime createdAt, LocalDateTime completedAt,
                              Integer itemCount, Integer countedCount, BigDecimal diffAmount) {}

    public record StocktakeDetailVO(StocktakeVO header, List<StocktakeItemVO> items, List<Long> storeIds) {}

    public record AddStocktakeItemReq(@NotNull(message = "请选择 SKU") Long skuId) {}

    public record TransferCreateReq(
            @NotNull(message = "请选择调出仓库") Long fromWarehouseId,
            @NotNull(message = "请选择调入仓库") Long toWarehouseId,
            @NotEmpty(message = "请添加调拨商品") List<TransferItemReq> items,
            String remark) {}

    public record TransferItemReq(@NotNull(message = "请选择 SKU") Long skuId,
                                  @NotNull(message = "调拨数量不能为空") @DecimalMin(value = "0.001", message = "调拨数量必须大于 0") BigDecimal qty) {}

    public record TransferItemVO(Long id, Long skuId, String skuCode, String skuName, String unit, BigDecimal qty, BigDecimal avgCost, BigDecimal amount) {}

    public record TransferVO(Long id, String transferNo, Long fromStoreId, String fromStoreName, Long fromWarehouseId, String fromWarehouseName,
                             Long toStoreId, String toStoreName, Long toWarehouseId, String toWarehouseName, String status,
                             BigDecimal totalQty, BigDecimal totalAmount, String remark, String createdByName, String approvedByName,
                             LocalDateTime approvedAt, String rejectReason, LocalDateTime shippedAt, LocalDateTime completedAt,
                             LocalDateTime createdAt, Integer itemCount) {}

    public record TransferDetailVO(TransferVO header, List<TransferItemVO> items) {}

    public record AdjustmentCreateReq(
            @NotNull(message = "请选择仓库") Long warehouseId,
            @NotBlank(message = "请选择报损或报溢") @Pattern(regexp = "^(loss|profit)$", message = "类型不合法") String type,
            @NotBlank(message = "请填写原因") @Size(max = 300, message = "原因过长") String reason,
            @NotEmpty(message = "请添加商品") List<AdjustmentItemReq> items) {}

    public record AdjustmentItemReq(@NotNull(message = "请选择 SKU") Long skuId,
                                    @NotNull(message = "数量不能为空") @DecimalMin(value = "0.001", message = "数量必须大于 0") BigDecimal qty) {}

    public record AdjustmentItemVO(Long id, Long skuId, String skuCode, String skuName, BigDecimal qty, BigDecimal avgCost, BigDecimal amount) {}

    public record AdjustmentVO(Long id, String adjNo, Long storeId, String storeName, Long warehouseId, String warehouseName,
                               String type, String status, BigDecimal totalQty, BigDecimal totalAmount, String reason,
                               String createdByName, String approvedByName, LocalDateTime approvedAt, String rejectReason,
                               LocalDateTime createdAt, Integer itemCount) {}

    public record AdjustmentDetailVO(AdjustmentVO header, List<AdjustmentItemVO> items) {}

    public record ReasonReq(String reason) {}

    public record SkuStockVO(Long skuId, BigDecimal qty) {}

    public record StockQuery(Long storeId, Long warehouseId, String keyword, String bizType, Long skuId, LocalDate startDate,
                             LocalDate endDate, Boolean onlyStock) {}
}
