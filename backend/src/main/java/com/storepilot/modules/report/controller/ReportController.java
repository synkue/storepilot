package com.storepilot.modules.report.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.Audit;
import com.storepilot.common.security.RequirePermission;
import com.storepilot.common.security.StoreScopeService;
import com.storepilot.modules.report.dto.ReportDtos.*;
import com.storepilot.modules.report.service.DailySummaryService;
import com.storepilot.modules.report.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

@Tag(name = "经营看板与报表")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;
    private final DailySummaryService dailySummaryService;
    private final StoreScopeService storeScope;

    @Operation(summary = "经营看板")
    @GetMapping("/dashboard")
    @RequirePermission("dashboard:view")
    public ApiResponse<DashboardVO> dashboard(@RequestParam(required = false) Long storeId) {
        return ApiResponse.ok(reportService.dashboard(storeId));
    }

    @Operation(summary = "销售日报/趋势/毛利")
    @GetMapping("/reports/sales")
    @RequirePermission("report:view")
    public ApiResponse<SalesReportVO> sales(@RequestParam(required = false) Long storeId,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ApiResponse.ok(reportService.salesReport(storeId, startDate, endDate));
    }

    @Operation(summary = "商品销售排行")
    @GetMapping("/reports/products")
    @RequirePermission("report:view")
    public ApiResponse<List<TopProduct>> products(@RequestParam(required = false) Long storeId,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                                                  @RequestParam(required = false) Integer limit) {
        return ApiResponse.ok(reportService.productRank(storeId, startDate, endDate, limit));
    }

    @Operation(summary = "分类销售排行")
    @GetMapping("/reports/categories")
    @RequirePermission("report:view")
    public ApiResponse<List<CategoryRank>> categories(@RequestParam(required = false) Long storeId,
                                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ApiResponse.ok(reportService.categoryRank(storeId, startDate, endDate));
    }

    @Operation(summary = "时段销售分布")
    @GetMapping("/reports/hourly")
    @RequirePermission("report:view")
    public ApiResponse<List<HourlyRow>> hourly(@RequestParam(required = false) Long storeId,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ApiResponse.ok(reportService.hourly(storeId, startDate, endDate));
    }

    @Operation(summary = "门店对比")
    @GetMapping("/reports/stores")
    @RequirePermission("report:view")
    public ApiResponse<List<StoreCompareRow>> stores(@RequestParam(required = false) Long storeId,
                                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ApiResponse.ok(reportService.storeCompare(storeId, startDate, endDate));
    }

    @Operation(summary = "采购分析")
    @GetMapping("/reports/purchase")
    @RequirePermission("report:view")
    public ApiResponse<PurchaseReportVO> purchase(@RequestParam(required = false) Long storeId,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ApiResponse.ok(reportService.purchaseReport(storeId, startDate, endDate));
    }

    @Operation(summary = "会员分析")
    @GetMapping("/reports/members")
    @RequirePermission("report:view")
    public ApiResponse<MemberReportVO> members(@RequestParam(required = false) Long storeId,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ApiResponse.ok(reportService.memberReport(storeId, startDate, endDate));
    }

    @Operation(summary = "库存分析（周转/滞销）")
    @GetMapping("/reports/inventory")
    @RequirePermission("report:view")
    public ApiResponse<InventoryReportVO> inventory(@RequestParam(required = false) Long storeId,
                                                    @RequestParam(required = false) String keyword,
                                                    @RequestParam(required = false) Integer slowDays,
                                                    @RequestParam(required = false) Integer limit) {
        return ApiResponse.ok(reportService.inventoryReport(storeId, keyword, slowDays, limit));
    }

    @Operation(summary = "报表导出 CSV（type=sales|products|inventory）")
    @GetMapping("/reports/export")
    @RequirePermission("report:view")
    public void export(@RequestParam String type, @RequestParam(required = false) Long storeId,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                       @RequestParam(required = false) String keyword,
                       @RequestParam(required = false) Integer slowDays,
                       HttpServletResponse response) throws IOException {
        String csv;
        String filename;
        switch (type) {
            case "sales" -> {
                csv = reportService.exportSalesCsv(storeId, startDate, endDate);
                filename = "sales-report.csv";
            }
            case "products" -> {
                csv = reportService.exportProductRankCsv(storeId, startDate, endDate);
                filename = "product-rank.csv";
            }
            case "inventory" -> {
                csv = reportService.exportInventoryCsv(storeId, keyword, slowDays);
                filename = "inventory-analysis.csv";
            }
            default -> throw BizException.badRequest("不支持的导出类型");
        }
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + URLEncoder.encode(filename, StandardCharsets.UTF_8));
        response.getWriter().write(csv);
    }

    @Operation(summary = "重建日结汇总（按日期范围与门店）")
    @PostMapping("/reports/rebuild")
    @RequirePermission("report:view")
    @Audit(module = "report", action = "重建日结汇总")
    public ApiResponse<Integer> rebuild(@RequestParam(required = false) Long storeId,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        Long tenantId = com.storepilot.common.security.AuthContext.requireTenantId();
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startDate == null ? end.minusDays(6) : startDate;
        if (end.isBefore(start)) throw BizException.badRequest("结束日期不能早于开始日期");
        if (start.plusDays(92).isBefore(end)) throw BizException.badRequest("重建区间不能超过 90 天");
        List<Long> stores = storeId == null ? storeScope.accessibleStoreIds() : List.of(storeScope.requireStore(storeId));
        int count = 0;
        for (Long sid : stores) {
            for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
                dailySummaryService.rebuild(tenantId, sid, d);
                count++;
            }
        }
        return ApiResponse.ok(count);
    }
}
