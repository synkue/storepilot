package com.storepilot.modules.sales.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.security.Audit;
import com.storepilot.common.security.RequirePermission;
import com.storepilot.modules.sales.dto.SalesDtos.*;
import com.storepilot.modules.sales.service.RefundService;
import com.storepilot.modules.sales.service.SaleService;
import com.storepilot.modules.sales.service.ShiftService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@Tag(name = "POS 收银与销售")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SalesController {

    private final SaleService saleService;
    private final RefundService refundService;
    private final ShiftService shiftService;

    // ---------- POS ----------

    @Operation(summary = "收银试算（服务端计价预览）")
    @PostMapping("/pos/price-preview")
    @RequirePermission("pos:use")
    public ApiResponse<PricePreviewVO> preview(@Valid @RequestBody PricePreviewReq req) {
        return ApiResponse.ok(saleService.preview(req));
    }

    @Operation(summary = "收银结算")
    @PostMapping("/pos/checkout")
    @RequirePermission("pos:use")
    @Audit(module = "pos", action = "收银结算")
    public ApiResponse<OrderVO> checkout(@Valid @RequestBody CheckoutReq req) {
        return ApiResponse.ok(saleService.checkout(req));
    }

    @Operation(summary = "挂单列表")
    @GetMapping("/pos/holds")
    @RequirePermission("pos:use")
    public ApiResponse<PageResult<HoldVO>> holds(@RequestParam(required = false) Long storeId,
                                                @RequestParam(required = false) String status, PageQuery pq) {
        return ApiResponse.ok(saleService.listHolds(storeId, status, pq));
    }

    @Operation(summary = "挂单")
    @PostMapping("/pos/holds")
    @RequirePermission("pos:use")
    @Audit(module = "pos", action = "挂单")
    public ApiResponse<HoldVO> createHold(@Valid @RequestBody HoldReq req) {
        return ApiResponse.ok(saleService.createHold(req));
    }

    @Operation(summary = "取回挂单")
    @PostMapping("/pos/holds/{id}/resume")
    @RequirePermission("pos:use")
    @Audit(module = "pos", action = "取回挂单")
    public ApiResponse<HoldVO> resumeHold(@PathVariable Long id) {
        return ApiResponse.ok(saleService.resumeHold(id));
    }

    @Operation(summary = "取消挂单")
    @DeleteMapping("/pos/holds/{id}")
    @RequirePermission("pos:use")
    @Audit(module = "pos", action = "取消挂单")
    public ApiResponse<Void> cancelHold(@PathVariable Long id) {
        saleService.cancelHold(id);
        return ApiResponse.ok(null);
    }

    // ---------- 订单 ----------

    @Operation(summary = "销售订单列表")
    @GetMapping("/sales/orders")
    @RequirePermission("sale:view")
    public ApiResponse<PageResult<OrderVO>> orders(@RequestParam(required = false) Long storeId,
                                                   @RequestParam(required = false) String keyword,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                                                   @RequestParam(required = false) Long memberId, PageQuery pq) {
        return ApiResponse.ok(saleService.listOrders(storeId, keyword, status, startDate, endDate, memberId, pq));
    }

    @Operation(summary = "销售订单详情")
    @GetMapping("/sales/orders/{id}")
    @RequirePermission("sale:view")
    public ApiResponse<OrderVO> order(@PathVariable Long id) {
        return ApiResponse.ok(saleService.getOrder(id));
    }

    // ---------- 退款 ----------

    @Operation(summary = "退款单列表")
    @GetMapping("/sales/refunds")
    @RequirePermission("sale:view")
    public ApiResponse<PageResult<RefundVO>> refunds(@RequestParam(required = false) Long storeId,
                                                     @RequestParam(required = false) String keyword,
                                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                                                     @RequestParam(required = false) Long orderId, PageQuery pq) {
        return ApiResponse.ok(refundService.listRefunds(storeId, keyword, startDate, endDate, orderId, pq));
    }

    @Operation(summary = "退款单详情")
    @GetMapping("/sales/refunds/{id}")
    @RequirePermission("sale:view")
    public ApiResponse<RefundVO> refund(@PathVariable Long id) {
        return ApiResponse.ok(refundService.getRefund(id));
    }

    @Operation(summary = "订单退款（整单/部分，原路退回）")
    @PostMapping("/sales/refunds")
    @RequirePermission("sale:refund")
    @Audit(module = "sale", action = "订单退款")
    public ApiResponse<RefundVO> createRefund(@Valid @RequestBody RefundReq req) {
        return ApiResponse.ok(refundService.refund(req));
    }

    // ---------- 交班 ----------

    @Operation(summary = "当前班次（实时汇总）")
    @GetMapping("/sales/shifts/current")
    @RequirePermission("sale:shift")
    public ApiResponse<ShiftVO> currentShift(@RequestParam(required = false) Long storeId) {
        return ApiResponse.ok(shiftService.current(storeId));
    }

    @Operation(summary = "开班")
    @PostMapping("/sales/shifts/open")
    @RequirePermission("sale:shift")
    @Audit(module = "sale", action = "开班")
    public ApiResponse<ShiftVO> openShift(@Valid @RequestBody ShiftOpenReq req) {
        return ApiResponse.ok(shiftService.open(req));
    }

    @Operation(summary = "交班")
    @PostMapping("/sales/shifts/{id}/close")
    @RequirePermission("sale:shift")
    @Audit(module = "sale", action = "交班")
    public ApiResponse<ShiftVO> closeShift(@PathVariable Long id, @Valid @RequestBody ShiftCloseReq req) {
        return ApiResponse.ok(shiftService.close(id, req));
    }

    @Operation(summary = "班次记录")
    @GetMapping("/sales/shifts")
    @RequirePermission("sale:shift")
    public ApiResponse<PageResult<ShiftVO>> shifts(@RequestParam(required = false) Long storeId,
                                                   @RequestParam(required = false) String status, PageQuery pq) {
        return ApiResponse.ok(shiftService.list(storeId, status, pq));
    }
}
