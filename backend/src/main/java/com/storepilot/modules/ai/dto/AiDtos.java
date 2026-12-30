package com.storepilot.modules.ai.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public class AiDtos {

    public record GenerateReq(@NotNull(message = "请选择门店") Long storeId) {}

    public record RecoVO(Long id, Long storeId, String storeName, Long skuId, String skuCode, String skuName, String type,
                         String title, BigDecimal suggestQty, BigDecimal currentQty, BigDecimal avgDailySales,
                         BigDecimal daysOfSupply, BigDecimal stockAmount, String reason, BigDecimal confidence, BigDecimal score,
                         String status, Map<String, Object> meta, String batchNo, LocalDateTime createdAt) {}

    public record GenerateResult(int replenishCount, int slowMovingCount, String batchNo, LocalDateTime generatedAt) {}

    public record AcceptReq(
            @NotNull(message = "缺少建议 ID") Long recoId,
            Long supplierId,
            Long warehouseId,
            @DecimalMin(value = "0.001", message = "采购数量必须大于 0") BigDecimal qty,
            @DecimalMin(value = "0", message = "采购单价不能为负") BigDecimal unitCost,
            @Size(max = 255, message = "备注过长") String remark) {}

    public record AcceptResultVO(Long recoId, Long orderId, String orderNo, String status) {}

    public record DismissReq(@Size(max = 200, message = "原因过长") String reason) {}

    public record ForecastReq(
            @NotNull(message = "请选择门店") Long storeId,
            @NotNull(message = "请选择商品 SKU") Long skuId,
            @NotNull(message = "请选择预测天数")
            @Min(value = 1, message = "预测天数不合法") @Max(value = 90, message = "预测天数不合法") Integer horizonDays) {}

    public record ForecastPoint(LocalDate date, BigDecimal forecast, BigDecimal lower, BigDecimal upper) {}

    public record ForecastHistoryPoint(LocalDate date, BigDecimal qty) {}

    public record ForecastResultVO(String summary, Integer holdoutDays, List<ForecastPoint> points,
                                   List<ForecastHistoryPoint> history, Map<String, Object> params) {}

    public record ForecastTaskVO(Long id, Long storeId, String storeName, Long skuId, String skuCode, String skuName,
                                 Integer horizonDays, String status, String algorithm, Integer dataDays, BigDecimal mae,
                                 BigDecimal mape, ForecastResultVO result, String error, Integer retryCount,
                                 Long createdBy, String createdByName, LocalDateTime startedAt, LocalDateTime finishedAt,
                                 LocalDateTime createdAt) {}

    public record QueryReq(
            @NotBlank(message = "请输入问题") @Size(max = 500, message = "问题过长") String question,
            Long storeId) {}

    public record QueryVO(String question, String intent, String answer, Object data, String mode, String model,
                          int latencyMs, LocalDateTime createdAt) {}

    public record SuggestionVO(String q, String label) {}
}
