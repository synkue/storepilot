package com.storepilot.modules.report.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class ReportDtos {

    public record NameValue(String name, BigDecimal value) {}

    public record DailyPoint(LocalDate date, BigDecimal salesAmount, BigDecimal refundAmount, BigDecimal grossProfit, long orderCount) {}

    public record TopProduct(Long skuId, String skuCode, String skuName, String categoryName, BigDecimal qty, BigDecimal amount,
                              BigDecimal costAmount, BigDecimal grossProfit) {}

    public record StoreRank(Long storeId, String storeName, BigDecimal salesAmount, long orderCount, BigDecimal grossProfit) {}

    public record OrderBrief(Long id, String orderNo, String storeName, BigDecimal payableAmount, String status, LocalDateTime createdAt) {}

    public record DashboardVO(LocalDate date, BigDecimal todaySales, BigDecimal todayGrossProfit, long todayOrders,
                              BigDecimal todayRefund, BigDecimal yesterdaySales, long yesterdayOrders, BigDecimal monthSales,
                              long monthOrders, BigDecimal avgOrderValue, long memberCount, long newMembersToday, long productCount,
                              long lowStockCount, long pendingPurchase, long pendingReturn, long pendingStocktake,
                              long pendingTransfer, long pendingAdjustment, List<DailyPoint> trend,
                              List<NameValue> paymentDistribution, List<NameValue> categoryDistribution,
                              List<TopProduct> topProducts, List<StoreRank> storeRank, List<OrderBrief> recentOrders) {}

    public record DailySalesRow(LocalDate date, int orderCount, int refundCount, BigDecimal totalAmount, BigDecimal discountAmount,
                                BigDecimal couponAmount, BigDecimal payableAmount, BigDecimal refundAmount, BigDecimal costAmount,
                                BigDecimal grossProfit, BigDecimal grossMargin) {}

    public record SalesReportVO(LocalDate startDate, LocalDate endDate, long orderCount, long refundCount, BigDecimal totalAmount,
                                BigDecimal discountAmount, BigDecimal couponAmount, BigDecimal payableAmount, BigDecimal refundAmount,
                                BigDecimal costAmount, BigDecimal grossProfit, BigDecimal grossMargin, BigDecimal avgOrderValue,
                                List<DailySalesRow> rows) {}

    public record CategoryRank(Long categoryId, String categoryName, BigDecimal qty, BigDecimal amount, BigDecimal grossProfit) {}

    public record HourlyRow(int hour, long orderCount, BigDecimal amount) {}

    public record StoreCompareRow(Long storeId, String storeName, long orderCount, BigDecimal salesAmount, BigDecimal refundAmount,
                                  BigDecimal costAmount, BigDecimal grossProfit, BigDecimal grossMargin, BigDecimal avgOrderValue) {}

    public record PurchaseDailyRow(LocalDate date, long orderCount, BigDecimal amount) {}

    public record SupplierStat(Long supplierId, String supplierName, long orderCount, BigDecimal amount) {}

    public record PurchaseReportVO(LocalDate startDate, LocalDate endDate, long orderCount, BigDecimal totalAmount,
                                   BigDecimal receivedAmount, long pendingCount, BigDecimal returnAmount,
                                   List<PurchaseDailyRow> daily, List<SupplierStat> bySupplier, List<NameValue> statusDistribution) {}

    public record MemberStatRow(Long memberId, String memberNo, String name, String phone, String levelName, long orderCount,
                                BigDecimal amount, Integer points, BigDecimal balance) {}

    public record MemberReportVO(LocalDate startDate, LocalDate endDate, long totalMembers, long newMembers, long memberOrderCount,
                                 BigDecimal memberSales, BigDecimal totalSales, BigDecimal memberShare, long pointsIssued,
                                 long pointsRedeemed, long pointsBalance, BigDecimal totalBalance, List<MemberStatRow> topMembers) {}

    public record InventoryRow(Long storeId, String storeName, Long skuId, String skuCode, String skuName, String categoryName,
                               BigDecimal qty, BigDecimal avgCost, BigDecimal amount, BigDecimal sales30, BigDecimal salesAmount30,
                               LocalDate lastSaleDate, Integer daysSinceLastSale, boolean slowMoving) {}

    public record InventoryReportVO(BigDecimal totalQty, BigDecimal totalAmount, long skuCount, long slowMovingCount,
                                    BigDecimal slowMovingAmount, int slowDays, List<InventoryRow> rows) {}
}
