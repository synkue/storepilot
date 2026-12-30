package com.storepilot.modules.purchase.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.security.Audit;
import com.storepilot.common.security.RequirePermission;
import com.storepilot.modules.purchase.dto.PurchaseDtos.*;
import com.storepilot.modules.purchase.service.PurchaseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

@Tag(name = "供应商与采购")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PurchaseController {

    private final PurchaseService purchaseService;

    // ---------- 供应商 ----------

    @Operation(summary = "供应商列表（分页）")
    @GetMapping("/suppliers")
    @RequirePermission("purchase:view")
    public ApiResponse<PageResult<SupplierVO>> suppliers(@RequestParam(required = false) String keyword,
                                                         @RequestParam(required = false) String status, PageQuery pq) {
        return ApiResponse.ok(purchaseService.listSuppliers(keyword, status, pq));
    }

    @Operation(summary = "启用供应商下拉选项")
    @GetMapping("/suppliers/options")
    @RequirePermission("purchase:view")
    public ApiResponse<List<SupplierVO>> supplierOptions() {
        return ApiResponse.ok(purchaseService.supplierOptions());
    }

    @Operation(summary = "新建供应商")
    @PostMapping("/suppliers")
    @RequirePermission("purchase:manage")
    @Audit(module = "purchase", action = "新建供应商")
    public ApiResponse<SupplierVO> createSupplier(@Valid @RequestBody SupplierReq req) {
        return ApiResponse.ok(purchaseService.saveSupplier(null, req));
    }

    @Operation(summary = "编辑供应商")
    @PutMapping("/suppliers/{id}")
    @RequirePermission("purchase:manage")
    @Audit(module = "purchase", action = "编辑供应商")
    public ApiResponse<SupplierVO> updateSupplier(@PathVariable Long id, @Valid @RequestBody SupplierReq req) {
        return ApiResponse.ok(purchaseService.saveSupplier(id, req));
    }

    @Operation(summary = "删除供应商（存在采购单据时禁止删除）")
    @DeleteMapping("/suppliers/{id}")
    @RequirePermission("purchase:manage")
    @Audit(module = "purchase", action = "删除供应商")
    public ApiResponse<Void> deleteSupplier(@PathVariable Long id) {
        purchaseService.deleteSupplier(id);
        return ApiResponse.ok();
    }

    // ---------- 采购订单 ----------

    @Operation(summary = "采购订单列表")
    @GetMapping("/purchase/orders")
    @RequirePermission("purchase:view")
    public ApiResponse<PageResult<OrderVO>> orders(@RequestParam(required = false) Long storeId,
                                                   @RequestParam(required = false) Long supplierId,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String keyword,
                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                                                   PageQuery pq) {
        return ApiResponse.ok(purchaseService.listOrders(storeId, supplierId, status, keyword, startDate, endDate, pq));
    }

    @Operation(summary = "采购订单详情（含明细与收货记录）")
    @GetMapping("/purchase/orders/{id}")
    @RequirePermission("purchase:view")
    public ApiResponse<OrderDetailVO> order(@PathVariable Long id) {
        return ApiResponse.ok(purchaseService.orderDetail(id));
    }

    @Operation(summary = "创建采购订单（草稿）")
    @PostMapping("/purchase/orders")
    @RequirePermission("purchase:manage")
    @Audit(module = "purchase", action = "创建采购订单")
    public ApiResponse<OrderDetailVO> createOrder(@Valid @RequestBody OrderReq req) {
        return ApiResponse.ok(purchaseService.createOrder(req));
    }

    @Operation(summary = "编辑草稿采购订单")
    @PutMapping("/purchase/orders/{id}")
    @RequirePermission("purchase:manage")
    @Audit(module = "purchase", action = "编辑采购订单")
    public ApiResponse<OrderDetailVO> updateOrder(@PathVariable Long id, @Valid @RequestBody OrderReq req) {
        return ApiResponse.ok(purchaseService.updateOrder(id, req));
    }

    @Operation(summary = "删除草稿采购订单")
    @DeleteMapping("/purchase/orders/{id}")
    @RequirePermission("purchase:manage")
    @Audit(module = "purchase", action = "删除采购订单")
    public ApiResponse<Void> deleteOrder(@PathVariable Long id) {
        purchaseService.deleteOrder(id);
        return ApiResponse.ok();
    }

    @Operation(summary = "提交采购订单审批")
    @PostMapping("/purchase/orders/{id}/submit")
    @RequirePermission("purchase:manage")
    @Audit(module = "purchase", action = "提交采购订单")
    public ApiResponse<OrderDetailVO> submitOrder(@PathVariable Long id) {
        return ApiResponse.ok(purchaseService.submitOrder(id));
    }

    @Operation(summary = "审批通过采购订单")
    @PostMapping("/purchase/orders/{id}/approve")
    @RequirePermission("purchase:approve")
    @Audit(module = "purchase", action = "审批采购订单")
    public ApiResponse<OrderDetailVO> approveOrder(@PathVariable Long id) {
        return ApiResponse.ok(purchaseService.approveOrder(id));
    }

    @Operation(summary = "驳回采购订单")
    @PostMapping("/purchase/orders/{id}/reject")
    @RequirePermission("purchase:approve")
    @Audit(module = "purchase", action = "驳回采购订单")
    public ApiResponse<OrderDetailVO> rejectOrder(@PathVariable Long id, @RequestBody(required = false) ReasonReq req) {
        return ApiResponse.ok(purchaseService.rejectOrder(id, req == null ? null : req.reason()));
    }

    @Operation(summary = "取消采购订单")
    @PostMapping("/purchase/orders/{id}/cancel")
    @RequirePermission("purchase:manage")
    @Audit(module = "purchase", action = "取消采购订单")
    public ApiResponse<Void> cancelOrder(@PathVariable Long id) {
        purchaseService.cancelOrder(id);
        return ApiResponse.ok();
    }

    @Operation(summary = "采购收货入库（支持部分收货；幂等键防重复入库）")
    @PostMapping("/purchase/orders/{id}/receive")
    @RequirePermission("purchase:manage")
    @Audit(module = "purchase", action = "采购收货入库")
    public ApiResponse<ReceiptDetailVO> receiveOrder(@PathVariable Long id, @Valid @RequestBody ReceiveReq req) {
        return ApiResponse.ok(purchaseService.receiveOrder(id, req));
    }

    @Operation(summary = "收货单列表")
    @GetMapping("/purchase/receipts")
    @RequirePermission("purchase:view")
    public ApiResponse<PageResult<ReceiptVO>> receipts(@RequestParam(required = false) Long storeId,
                                                       @RequestParam(required = false) Long orderId,
                                                       @RequestParam(required = false) String keyword, PageQuery pq) {
        return ApiResponse.ok(purchaseService.listReceipts(storeId, orderId, keyword, pq));
    }

    @Operation(summary = "收货单详情")
    @GetMapping("/purchase/receipts/{id}")
    @RequirePermission("purchase:view")
    public ApiResponse<ReceiptDetailVO> receipt(@PathVariable Long id) {
        return ApiResponse.ok(purchaseService.receiptDetail(id));
    }

    // ---------- 采购退货 ----------

    @Operation(summary = "采购退货单列表")
    @GetMapping("/purchase/returns")
    @RequirePermission("purchase:view")
    public ApiResponse<PageResult<ReturnVO>> returns(@RequestParam(required = false) Long storeId,
                                                     @RequestParam(required = false) Long supplierId,
                                                     @RequestParam(required = false) String status,
                                                     @RequestParam(required = false) String keyword, PageQuery pq) {
        return ApiResponse.ok(purchaseService.listReturns(storeId, supplierId, status, keyword, pq));
    }

    @Operation(summary = "采购退货单详情")
    @GetMapping("/purchase/returns/{id}")
    @RequirePermission("purchase:view")
    public ApiResponse<ReturnDetailVO> returnDetail(@PathVariable Long id) {
        return ApiResponse.ok(purchaseService.returnDetail(id));
    }

    @Operation(summary = "创建采购退货单（待审批）")
    @PostMapping("/purchase/returns")
    @RequirePermission("purchase:manage")
    @Audit(module = "purchase", action = "创建采购退货单")
    public ApiResponse<ReturnDetailVO> createReturn(@Valid @RequestBody ReturnReq req) {
        return ApiResponse.ok(purchaseService.createReturn(req));
    }

    @Operation(summary = "审批通过采购退货单（扣减库存并生成流水）")
    @PostMapping("/purchase/returns/{id}/approve")
    @RequirePermission("purchase:approve")
    @Audit(module = "purchase", action = "审批采购退货单")
    public ApiResponse<ReturnDetailVO> approveReturn(@PathVariable Long id) {
        return ApiResponse.ok(purchaseService.approveReturn(id));
    }

    @Operation(summary = "驳回采购退货单")
    @PostMapping("/purchase/returns/{id}/reject")
    @RequirePermission("purchase:approve")
    @Audit(module = "purchase", action = "驳回采购退货单")
    public ApiResponse<ReturnDetailVO> rejectReturn(@PathVariable Long id, @RequestBody(required = false) ReasonReq req) {
        return ApiResponse.ok(purchaseService.rejectReturn(id, req == null ? null : req.reason()));
    }

    @Operation(summary = "取消采购退货单")
    @PostMapping("/purchase/returns/{id}/cancel")
    @RequirePermission("purchase:manage")
    @Audit(module = "purchase", action = "取消采购退货单")
    public ApiResponse<Void> cancelReturn(@PathVariable Long id) {
        purchaseService.cancelReturn(id);
        return ApiResponse.ok();
    }

    @Operation(summary = "导出采购订单 CSV")
    @GetMapping("/purchase/export")
    @RequirePermission("purchase:view")
    public void export(@RequestParam(required = false) Long storeId, @RequestParam(required = false) Long supplierId,
                       @RequestParam(required = false) String status, @RequestParam(required = false) String keyword,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                       HttpServletResponse response) throws IOException {
        String csv = purchaseService.exportOrdersCsv(storeId, supplierId, status, keyword, startDate, endDate);
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + URLEncoder.encode("purchase-orders.csv", StandardCharsets.UTF_8));
        response.getWriter().write(csv);
    }
}
