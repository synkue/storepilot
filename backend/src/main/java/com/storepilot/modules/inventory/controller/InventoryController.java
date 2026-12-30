package com.storepilot.modules.inventory.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.security.Audit;
import com.storepilot.common.security.RequirePermission;
import com.storepilot.modules.inventory.dto.InventoryDtos.*;
import com.storepilot.modules.inventory.service.InventoryDocService;
import com.storepilot.modules.inventory.service.StockService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Tag(name = "库存中心")
@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final StockService stockService;
    private final InventoryDocService docService;

    @Operation(summary = "库存台账（按门店/仓库/SKU 分页，含预警标记与移动平均成本）")
    @GetMapping("/stock")
    @RequirePermission("inventory:view")
    public ApiResponse<PageResult<StockRowVO>> stock(@RequestParam(required = false) Long storeId,
                                                     @RequestParam(required = false) Long warehouseId,
                                                     @RequestParam(required = false) String keyword,
                                                     @RequestParam(required = false) Boolean onlyStock, PageQuery pq) {
        return ApiResponse.ok(stockService.listStock(new StockQuery(storeId, warehouseId, keyword, null, null, null, null, onlyStock), pq));
    }

    @Operation(summary = "库存汇总（SKU 数、总数量、成本金额、预警数）")
    @GetMapping("/stock/summary")
    @RequirePermission("inventory:view")
    public ApiResponse<StockSummaryVO> summary(@RequestParam(required = false) Long storeId,
                                               @RequestParam(required = false) Long warehouseId) {
        return ApiResponse.ok(stockService.stockSummary(storeId, warehouseId));
    }

    @Operation(summary = "库存流水（只增不改，记录业务单号/变动前后数量/成本/操作人）")
    @GetMapping("/logs")
    @RequirePermission("inventory:view")
    public ApiResponse<PageResult<StockLogVO>> logs(@RequestParam(required = false) Long storeId,
                                                    @RequestParam(required = false) Long warehouseId,
                                                    @RequestParam(required = false) Long skuId,
                                                    @RequestParam(required = false) String keyword,
                                                    @RequestParam(required = false) String bizType,
                                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                                                    PageQuery pq) {
        return ApiResponse.ok(stockService.listLogs(storeId, warehouseId, skuId, keyword, bizType, startDate, endDate, pq));
    }

    @Operation(summary = "库存预警列表（低库存 / 高库存）")
    @GetMapping("/warnings")
    @RequirePermission("inventory:view")
    public ApiResponse<List<WarningVO>> warnings(@RequestParam(required = false) Long storeId,
                                                 @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(stockService.listWarnings(storeId, keyword));
    }

    @Operation(summary = "库存预警规则列表")
    @GetMapping("/rules")
    @RequirePermission("inventory:view")
    public ApiResponse<List<RuleVO>> rules(@RequestParam(required = false) Long storeId,
                                           @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(stockService.listRules(storeId, keyword));
    }

    @Operation(summary = "新建库存预警规则")
    @PostMapping("/rules")
    @RequirePermission("inventory:manage")
    @Audit(module = "inventory", action = "新建库存预警规则")
    public ApiResponse<RuleVO> createRule(@Valid @RequestBody RuleReq req) {
        return ApiResponse.ok(stockService.saveRule(null, req));
    }

    @Operation(summary = "编辑库存预警规则")
    @PutMapping("/rules/{id}")
    @RequirePermission("inventory:manage")
    @Audit(module = "inventory", action = "编辑库存预警规则")
    public ApiResponse<RuleVO> updateRule(@PathVariable Long id, @Valid @RequestBody RuleReq req) {
        return ApiResponse.ok(stockService.saveRule(id, req));
    }

    @Operation(summary = "删除库存预警规则")
    @DeleteMapping("/rules/{id}")
    @RequirePermission("inventory:manage")
    @Audit(module = "inventory", action = "删除库存预警规则")
    public ApiResponse<Void> deleteRule(@PathVariable Long id) {
        stockService.deleteRule(id);
        return ApiResponse.ok();
    }

    // ---------- 盘点 ----------

    @Operation(summary = "盘点任务列表")
    @GetMapping("/stocktakes")
    @RequirePermission("inventory:view")
    public ApiResponse<PageResult<StocktakeVO>> stocktakes(@RequestParam(required = false) Long storeId,
                                                           @RequestParam(required = false) String status,
                                                           @RequestParam(required = false) String keyword, PageQuery pq) {
        return ApiResponse.ok(docService.listStocktakes(storeId, status, keyword, pq));
    }

    @Operation(summary = "盘点任务详情（含明细）")
    @GetMapping("/stocktakes/{id}")
    @RequirePermission("inventory:view")
    public ApiResponse<StocktakeDetailVO> stocktake(@PathVariable Long id) {
        return ApiResponse.ok(docService.stocktakeDetail(id));
    }

    @Operation(summary = "创建盘点任务（自动快照系统库存）")
    @PostMapping("/stocktakes")
    @RequirePermission("inventory:manage")
    @Audit(module = "inventory", action = "创建盘点任务")
    public ApiResponse<StocktakeDetailVO> createStocktake(@Valid @RequestBody StocktakeCreateReq req) {
        return ApiResponse.ok(docService.createStocktake(req));
    }

    @Operation(summary = "录入盘点实盘数量")
    @PutMapping("/stocktakes/{id}/count")
    @RequirePermission("inventory:manage")
    public ApiResponse<StocktakeDetailVO> countStocktake(@PathVariable Long id, @Valid @RequestBody StocktakeCountReq req) {
        return ApiResponse.ok(docService.countStocktake(id, req));
    }

    @Operation(summary = "向盘点任务添加商品（扫码盘点时使用）")
    @PostMapping("/stocktakes/{id}/items")
    @RequirePermission("inventory:manage")
    public ApiResponse<StocktakeItemVO> addStocktakeItem(@PathVariable Long id, @Valid @RequestBody AddStocktakeItemReq req) {
        return ApiResponse.ok(docService.addStocktakeItem(id, req.skuId()));
    }

    @Operation(summary = "提交盘点复核")
    @PostMapping("/stocktakes/{id}/submit-review")
    @RequirePermission("inventory:manage")
    @Audit(module = "inventory", action = "提交盘点复核")
    public ApiResponse<StocktakeDetailVO> submitStocktake(@PathVariable Long id) {
        return ApiResponse.ok(docService.submitStocktake(id));
    }

    @Operation(summary = "审批通过盘点单（按实盘数量调整库存并生成盘盈盘亏流水）")
    @PostMapping("/stocktakes/{id}/approve")
    @RequirePermission("inventory:approve")
    @Audit(module = "inventory", action = "审批盘点单")
    public ApiResponse<StocktakeDetailVO> approveStocktake(@PathVariable Long id, @RequestBody(required = false) ReasonReq req) {
        return ApiResponse.ok(docService.approveStocktake(id, req == null ? null : req.reason()));
    }

    @Operation(summary = "驳回盘点单")
    @PostMapping("/stocktakes/{id}/reject")
    @RequirePermission("inventory:approve")
    @Audit(module = "inventory", action = "驳回盘点单")
    public ApiResponse<StocktakeDetailVO> rejectStocktake(@PathVariable Long id, @RequestBody(required = false) ReasonReq req) {
        return ApiResponse.ok(docService.rejectStocktake(id, req == null ? null : req.reason()));
    }

    @Operation(summary = "取消盘点任务")
    @PostMapping("/stocktakes/{id}/cancel")
    @RequirePermission("inventory:manage")
    @Audit(module = "inventory", action = "取消盘点任务")
    public ApiResponse<Void> cancelStocktake(@PathVariable Long id) {
        docService.cancelStocktake(id);
        return ApiResponse.ok();
    }

    // ---------- 调拨 ----------

    @Operation(summary = "调拨单列表")
    @GetMapping("/transfers")
    @RequirePermission("inventory:view")
    public ApiResponse<PageResult<TransferVO>> transfers(@RequestParam(required = false) Long storeId,
                                                         @RequestParam(required = false) String status,
                                                         @RequestParam(required = false) String keyword, PageQuery pq) {
        return ApiResponse.ok(docService.listTransfers(storeId, status, keyword, pq));
    }

    @Operation(summary = "调拨单详情")
    @GetMapping("/transfers/{id}")
    @RequirePermission("inventory:view")
    public ApiResponse<TransferDetailVO> transfer(@PathVariable Long id) {
        return ApiResponse.ok(docService.transferDetail(id));
    }

    @Operation(summary = "创建调拨单（待审批）")
    @PostMapping("/transfers")
    @RequirePermission("inventory:manage")
    @Audit(module = "inventory", action = "创建调拨单")
    public ApiResponse<TransferDetailVO> createTransfer(@Valid @RequestBody TransferCreateReq req) {
        return ApiResponse.ok(docService.createTransfer(req));
    }

    @Operation(summary = "审批调拨单")
    @PostMapping("/transfers/{id}/approve")
    @RequirePermission("inventory:approve")
    @Audit(module = "inventory", action = "审批调拨单")
    public ApiResponse<TransferDetailVO> approveTransfer(@PathVariable Long id) {
        return ApiResponse.ok(docService.approveTransfer(id));
    }

    @Operation(summary = "驳回调拨单")
    @PostMapping("/transfers/{id}/reject")
    @RequirePermission("inventory:approve")
    @Audit(module = "inventory", action = "驳回调拨单")
    public ApiResponse<TransferDetailVO> rejectTransfer(@PathVariable Long id, @RequestBody(required = false) ReasonReq req) {
        return ApiResponse.ok(docService.rejectTransfer(id, req == null ? null : req.reason()));
    }

    @Operation(summary = "调拨出库（在途，扣减调出仓库存）")
    @PostMapping("/transfers/{id}/ship")
    @RequirePermission("inventory:manage")
    @Audit(module = "inventory", action = "调拨出库")
    public ApiResponse<TransferDetailVO> shipTransfer(@PathVariable Long id) {
        return ApiResponse.ok(docService.shipTransfer(id));
    }

    @Operation(summary = "调拨入库（完成，增加调入仓库存）")
    @PostMapping("/transfers/{id}/receive")
    @RequirePermission("inventory:manage")
    @Audit(module = "inventory", action = "调拨入库")
    public ApiResponse<TransferDetailVO> receiveTransfer(@PathVariable Long id) {
        return ApiResponse.ok(docService.receiveTransfer(id));
    }

    @Operation(summary = "取消调拨单")
    @PostMapping("/transfers/{id}/cancel")
    @RequirePermission("inventory:manage")
    @Audit(module = "inventory", action = "取消调拨单")
    public ApiResponse<Void> cancelTransfer(@PathVariable Long id) {
        docService.cancelTransfer(id);
        return ApiResponse.ok();
    }

    // ---------- 报损 / 报溢 ----------

    @Operation(summary = "报损/报溢单列表")
    @GetMapping("/adjustments")
    @RequirePermission("inventory:view")
    public ApiResponse<PageResult<AdjustmentVO>> adjustments(@RequestParam(required = false) Long storeId,
                                                             @RequestParam(required = false) String status,
                                                             @RequestParam(required = false) String type,
                                                             @RequestParam(required = false) String keyword, PageQuery pq) {
        return ApiResponse.ok(docService.listAdjustments(storeId, status, type, keyword, pq));
    }

    @Operation(summary = "报损/报溢单详情")
    @GetMapping("/adjustments/{id}")
    @RequirePermission("inventory:view")
    public ApiResponse<AdjustmentDetailVO> adjustment(@PathVariable Long id) {
        return ApiResponse.ok(docService.adjustmentDetail(id));
    }

    @Operation(summary = "创建报损/报溢单（待审批）")
    @PostMapping("/adjustments")
    @RequirePermission("inventory:manage")
    @Audit(module = "inventory", action = "创建报损报溢单")
    public ApiResponse<AdjustmentDetailVO> createAdjustment(@Valid @RequestBody AdjustmentCreateReq req) {
        return ApiResponse.ok(docService.createAdjustment(req));
    }

    @Operation(summary = "审批报损/报溢单（审批通过后调整库存）")
    @PostMapping("/adjustments/{id}/approve")
    @RequirePermission("inventory:approve")
    @Audit(module = "inventory", action = "审批报损报溢单")
    public ApiResponse<AdjustmentDetailVO> approveAdjustment(@PathVariable Long id) {
        return ApiResponse.ok(docService.approveAdjustment(id));
    }

    @Operation(summary = "驳回报损/报溢单")
    @PostMapping("/adjustments/{id}/reject")
    @RequirePermission("inventory:approve")
    @Audit(module = "inventory", action = "驳回报损报溢单")
    public ApiResponse<AdjustmentDetailVO> rejectAdjustment(@PathVariable Long id, @RequestBody(required = false) ReasonReq req) {
        return ApiResponse.ok(docService.rejectAdjustment(id, req == null ? null : req.reason()));
    }

    @Operation(summary = "取消报损/报溢单")
    @PostMapping("/adjustments/{id}/cancel")
    @RequirePermission("inventory:manage")
    @Audit(module = "inventory", action = "取消报损报溢单")
    public ApiResponse<Void> cancelAdjustment(@PathVariable Long id) {
        docService.cancelAdjustment(id);
        return ApiResponse.ok();
    }
}
