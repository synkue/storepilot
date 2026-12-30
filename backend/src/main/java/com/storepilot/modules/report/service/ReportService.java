package com.storepilot.modules.report.service;

import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.StoreScopeService;
import com.storepilot.common.util.CsvUtil;
import com.storepilot.modules.report.dto.ReportDtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ReportService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final NamedParameterJdbcTemplate jdbc;
    private final StoreScopeService storeScope;

    // ==================== 公共辅助 ====================

    private List<Long> scopeStores(Long storeId) {
        if (storeId != null) return List.of(storeScope.requireStore(storeId));
        return storeScope.accessibleStoreIds();
    }

    private MapSqlParameterSource base(Long tid, List<Long> stores) {
        return new MapSqlParameterSource().addValue("tid", tid).addValue("stores", stores);
    }

    private BigDecimal nz(BigDecimal v) {
        return v == null ? ZERO : v;
    }

    private BigDecimal money(BigDecimal v) {
        return nz(v).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal qty(BigDecimal v) {
        return nz(v).setScale(3, RoundingMode.HALF_UP);
    }

    private BigDecimal pct(BigDecimal numerator, BigDecimal denominator) {
        if (denominator == null || denominator.signum() == 0) return ZERO.setScale(2);
        return numerator.multiply(HUNDRED).divide(denominator, 2, RoundingMode.HALF_UP);
    }

    private int clampLimit(Integer limit, int def, int max) {
        if (limit == null || limit <= 0) return def;
        return Math.min(limit, max);
    }

    private void checkRange(LocalDate start, LocalDate end) {
        if (end.isBefore(start)) throw BizException.badRequest("结束日期不能早于开始日期");
        if (start.plusDays(367).isBefore(end)) throw BizException.badRequest("查询区间不能超过 366 天");
    }

    private LocalDate startOr(LocalDate start, LocalDate end) {
        return start == null ? end.minusDays(29) : start;
    }

    private long count(String sql, MapSqlParameterSource p) {
        Long v = jdbc.queryForObject(sql, p, Long.class);
        return v == null ? 0L : v;
    }

    private BigDecimal sum(String sql, MapSqlParameterSource p) {
        BigDecimal v = jdbc.queryForObject(sql, p, BigDecimal.class);
        return money(v);
    }

    // ==================== 日销售明细（订单 + 退款合并） ====================

    private static final class Agg {
        int orders;
        int refundCount;
        BigDecimal total = ZERO;
        BigDecimal discount = ZERO;
        BigDecimal coupon = ZERO;
        BigDecimal payable = ZERO;
        BigDecimal orderCost = ZERO;
        BigDecimal refund = ZERO;
        BigDecimal refundCost = ZERO;
    }

    private List<DailySalesRow> buildDaily(MapSqlParameterSource base, LocalDate start, LocalDate end) {
        Map<LocalDate, Agg> map = new LinkedHashMap<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) map.put(d, new Agg());
        LocalDateTime startTs = start.atStartOfDay();
        LocalDateTime endTs = end.plusDays(1).atStartOfDay();
        MapSqlParameterSource p = new MapSqlParameterSource(base.getValues())
                .addValue("start", start).addValue("end", end)
                .addValue("startTs", startTs).addValue("endTs", endTs);

        jdbc.query("SELECT o.biz_date d, COUNT(*) cnt, COALESCE(SUM(o.total_amount),0) total_amount, "
                + "COALESCE(SUM(o.discount_amount),0) discount_amount, COALESCE(SUM(o.coupon_amount),0) coupon_amount, "
                + "COALESCE(SUM(o.payable_amount),0) payable_amount FROM sale_order o "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.biz_date BETWEEN :start AND :end "
                + "GROUP BY o.biz_date", p, rs -> {
            Agg a = map.get(rs.getObject("d", LocalDate.class));
            if (a == null) return;
            a.orders = rs.getInt("cnt");
            a.total = nz(rs.getBigDecimal("total_amount"));
            a.discount = nz(rs.getBigDecimal("discount_amount"));
            a.coupon = nz(rs.getBigDecimal("coupon_amount"));
            a.payable = nz(rs.getBigDecimal("payable_amount"));
        });
        jdbc.query("SELECT o.biz_date d, COALESCE(SUM(i.cost_amount),0) cost FROM sale_order_item i "
                + "JOIN sale_order o ON o.id = i.order_id AND o.tenant_id = i.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.biz_date BETWEEN :start AND :end "
                + "GROUP BY o.biz_date", p, rs -> {
            Agg a = map.get(rs.getObject("d", LocalDate.class));
            if (a != null) a.orderCost = nz(rs.getBigDecimal("cost"));
        });
        jdbc.query("SELECT CAST(created_at AS DATE) d, COUNT(*) cnt, COALESCE(SUM(amount),0) amt, "
                + "COALESCE(SUM(cost_amount),0) cost FROM sale_refund "
                + "WHERE tenant_id = :tid AND store_id IN (:stores) AND created_at >= :startTs AND created_at < :endTs "
                + "GROUP BY CAST(created_at AS DATE)", p, rs -> {
            Agg a = map.get(rs.getObject("d", LocalDate.class));
            if (a == null) return;
            a.refundCount = rs.getInt("cnt");
            a.refund = nz(rs.getBigDecimal("amt"));
            a.refundCost = nz(rs.getBigDecimal("cost"));
        });

        List<DailySalesRow> rows = new ArrayList<>();
        for (Map.Entry<LocalDate, Agg> e : map.entrySet()) {
            Agg a = e.getValue();
            BigDecimal payable = money(a.payable);
            BigDecimal refund = money(a.refund);
            BigDecimal cost = money(a.orderCost.subtract(a.refundCost));
            BigDecimal grossProfit = money(payable.subtract(refund).subtract(cost));
            BigDecimal netSales = payable.subtract(refund);
            rows.add(new DailySalesRow(e.getKey(), a.orders, a.refundCount, money(a.total), money(a.discount), money(a.coupon),
                    payable, refund, cost, grossProfit, pct(grossProfit, netSales)));
        }
        return rows;
    }

    private SalesReportVO summarize(List<DailySalesRow> rows, LocalDate start, LocalDate end) {
        long orders = 0, refunds = 0;
        BigDecimal total = ZERO, discount = ZERO, coupon = ZERO, payable = ZERO, refund = ZERO, cost = ZERO, profit = ZERO;
        for (DailySalesRow r : rows) {
            orders += r.orderCount();
            refunds += r.refundCount();
            total = total.add(r.totalAmount());
            discount = discount.add(r.discountAmount());
            coupon = coupon.add(r.couponAmount());
            payable = payable.add(r.payableAmount());
            refund = refund.add(r.refundAmount());
            cost = cost.add(r.costAmount());
            profit = profit.add(r.grossProfit());
        }
        BigDecimal payableM = money(payable);
        BigDecimal refundM = money(refund);
        BigDecimal profitM = money(profit);
        BigDecimal avg = orders == 0 ? ZERO.setScale(2) : payableM.divide(BigDecimal.valueOf(orders), 2, RoundingMode.HALF_UP);
        return new SalesReportVO(start, end, orders, refunds, money(total), money(discount), money(coupon), payableM, refundM,
                money(cost), profitM, pct(profitM, payableM.subtract(refundM)), avg, rows);
    }

    // ==================== 经营看板 ====================

    public DashboardVO dashboard(Long storeId) {
        Long tid = AuthContext.requireTenantId();
        List<Long> stores = scopeStores(storeId);
        LocalDate today = LocalDate.now();
        if (stores.isEmpty()) {
            return new DashboardVO(today, ZERO, ZERO, 0, ZERO, ZERO, 0, ZERO, 0, ZERO, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                    List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        }
        MapSqlParameterSource p = base(tid, stores);
        LocalDate monthStart = today.withDayOfMonth(1);

        List<DailySalesRow> todayRow = buildDaily(p, today, today);
        List<DailySalesRow> yRow = buildDaily(p, today.minusDays(1), today.minusDays(1));
        SalesReportVO month = summarize(buildDaily(p, monthStart, today), monthStart, today);
        DailySalesRow t = todayRow.get(0);
        DailySalesRow y = yRow.get(0);

        MapSqlParameterSource dayP = new MapSqlParameterSource(p.getValues())
                .addValue("t1", today.atStartOfDay()).addValue("t2", today.plusDays(1).atStartOfDay());
        long memberCount = count("SELECT COUNT(*) FROM mbr_member WHERE tenant_id = :tid AND deleted_at IS NULL", p);
        long newMembersToday = count("SELECT COUNT(*) FROM mbr_member WHERE tenant_id = :tid AND deleted_at IS NULL "
                + "AND created_at >= :t1 AND created_at < :t2", dayP);
        long productCount = count("SELECT COUNT(*) FROM prod_spu WHERE tenant_id = :tid AND deleted_at IS NULL", p);
        long lowStockCount = count("SELECT COUNT(*) FROM inv_stock s JOIN inv_stock_rule r ON r.tenant_id = s.tenant_id "
                + "AND r.store_id = s.store_id AND r.sku_id = s.sku_id AND r.is_active = TRUE "
                + "WHERE s.tenant_id = :tid AND s.store_id IN (:stores) AND s.qty <= r.min_qty", p);
        long pendingPurchase = count("SELECT COUNT(*) FROM pur_order WHERE tenant_id = :tid AND store_id IN (:stores) AND status = 'pending'", p);
        long pendingReturn = count("SELECT COUNT(*) FROM pur_return WHERE tenant_id = :tid AND store_id IN (:stores) AND status = 'pending'", p);
        long pendingStocktake = count("SELECT COUNT(*) FROM inv_stocktake WHERE tenant_id = :tid AND store_id IN (:stores) AND status = 'pending_review'", p);
        long pendingTransfer = count("SELECT COUNT(*) FROM inv_transfer WHERE tenant_id = :tid AND status = 'pending' "
                + "AND (from_store_id IN (:stores) OR to_store_id IN (:stores))", p);
        long pendingAdjustment = count("SELECT COUNT(*) FROM inv_adjustment WHERE tenant_id = :tid AND store_id IN (:stores) AND status = 'pending'", p);

        List<DailySalesRow> trendRows = buildDaily(p, today.minusDays(13), today);
        List<DailyPoint> trend = trendRows.stream().map(r -> new DailyPoint(r.date(),
                r.payableAmount().subtract(r.refundAmount()), r.refundAmount(), r.grossProfit(), r.orderCount())).toList();

        LocalDate d30 = today.minusDays(29);
        MapSqlParameterSource p30 = new MapSqlParameterSource(p.getValues()).addValue("start", d30).addValue("end", today);
        List<NameValue> paymentDist = jdbc.query("SELECT p.method_name name, COALESCE(SUM(p.amount),0) value FROM sale_payment p "
                + "JOIN sale_order o ON o.id = p.order_id AND o.tenant_id = p.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.biz_date BETWEEN :start AND :end "
                + "GROUP BY p.method_name ORDER BY value DESC", p30,
                (rs, i) -> new NameValue(rs.getString("name"), money(rs.getBigDecimal("value"))));
        List<NameValue> categoryDist = jdbc.query("SELECT COALESCE(c.name,'未分类') name, "
                + "COALESCE(SUM(i.payable_amount - i.refunded_amount),0) value FROM sale_order_item i "
                + "JOIN sale_order o ON o.id = i.order_id AND o.tenant_id = i.tenant_id "
                + "LEFT JOIN prod_sku k ON k.id = i.sku_id AND k.tenant_id = i.tenant_id "
                + "LEFT JOIN prod_spu sp ON sp.id = k.spu_id AND sp.tenant_id = k.tenant_id "
                + "LEFT JOIN prod_category c ON c.id = sp.category_id AND c.tenant_id = sp.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.biz_date BETWEEN :start AND :end "
                + "GROUP BY c.name ORDER BY value DESC", p30,
                (rs, i) -> new NameValue(rs.getString("name"), money(rs.getBigDecimal("value"))));

        LocalDate d7 = today.minusDays(6);
        MapSqlParameterSource p7 = new MapSqlParameterSource(p.getValues()).addValue("start", d7).addValue("end", today);
        List<TopProduct> topProducts = jdbc.query("SELECT i.sku_id, i.sku_code, i.sku_name, COALESCE(c.name,'未分类') category_name, "
                + "COALESCE(SUM(i.qty - i.refunded_qty),0) qty, COALESCE(SUM(i.payable_amount - i.refunded_amount),0) amount, "
                + "COALESCE(SUM(CASE WHEN i.qty > 0 THEN i.cost_amount * (i.qty - i.refunded_qty) / i.qty ELSE 0 END),0) cost "
                + "FROM sale_order_item i JOIN sale_order o ON o.id = i.order_id AND o.tenant_id = i.tenant_id "
                + "LEFT JOIN prod_sku k ON k.id = i.sku_id AND k.tenant_id = i.tenant_id "
                + "LEFT JOIN prod_spu sp ON sp.id = k.spu_id AND sp.tenant_id = k.tenant_id "
                + "LEFT JOIN prod_category c ON c.id = sp.category_id AND c.tenant_id = sp.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.biz_date BETWEEN :start AND :end "
                + "GROUP BY i.sku_id, i.sku_code, i.sku_name, c.name ORDER BY amount DESC LIMIT 5", p7, (rs, i) -> {
            BigDecimal amount = money(rs.getBigDecimal("amount"));
            BigDecimal cost = money(rs.getBigDecimal("cost"));
            return new TopProduct(rs.getLong("sku_id"), rs.getString("sku_code"), rs.getString("sku_name"),
                    rs.getString("category_name"), qty(rs.getBigDecimal("qty")), amount, cost, money(amount.subtract(cost)));
        });

        // 门店排行（近 30 天）
        List<StoreCompareRow> compare = storeCompareInternal(p30, d30, today);
        compare.sort(Comparator.comparing(StoreCompareRow::salesAmount).reversed());
        List<StoreRank> storeRank = compare.stream().map(r -> new StoreRank(r.storeId(), r.storeName(), r.salesAmount(),
                r.orderCount(), r.grossProfit())).toList();

        List<OrderBrief> recent = jdbc.query("SELECT o.id, o.order_no, s.name store_name, o.payable_amount, o.status, o.created_at "
                + "FROM sale_order o LEFT JOIN org_store s ON s.id = o.store_id AND s.tenant_id = o.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) ORDER BY o.id DESC LIMIT 5", p,
                (rs, i) -> new OrderBrief(rs.getLong("id"), rs.getString("order_no"), rs.getString("store_name"),
                        money(rs.getBigDecimal("payable_amount")), rs.getString("status"),
                        rs.getTimestamp("created_at").toLocalDateTime()));

        return new DashboardVO(today, money(t.payableAmount().subtract(t.refundAmount())), t.grossProfit(), t.orderCount(),
                t.refundAmount(), money(y.payableAmount().subtract(y.refundAmount())), y.orderCount(),
                money(month.payableAmount().subtract(month.refundAmount())), month.orderCount(), month.avgOrderValue(),
                memberCount, newMembersToday, productCount, lowStockCount, pendingPurchase, pendingReturn, pendingStocktake,
                pendingTransfer, pendingAdjustment, trend, paymentDist, categoryDist, topProducts, storeRank, recent);
    }

    // ==================== 销售报表 ====================

    public SalesReportVO salesReport(Long storeId, LocalDate startDate, LocalDate endDate) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startOr(startDate, end);
        checkRange(start, end);
        Long tid = AuthContext.requireTenantId();
        List<Long> stores = scopeStores(storeId);
        if (stores.isEmpty()) return summarize(List.of(), start, end);
        MapSqlParameterSource p = base(tid, stores);
        return summarize(buildDaily(p, start, end), start, end);
    }

    public List<TopProduct> productRank(Long storeId, LocalDate startDate, LocalDate endDate, Integer limit) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startOr(startDate, end);
        checkRange(start, end);
        int lim = clampLimit(limit, 20, 200);
        Long tid = AuthContext.requireTenantId();
        List<Long> stores = scopeStores(storeId);
        if (stores.isEmpty()) return List.of();
        MapSqlParameterSource p = new MapSqlParameterSource(base(tid, stores).getValues())
                .addValue("start", start).addValue("end", end).addValue("lim", lim);
        return jdbc.query("SELECT i.sku_id, i.sku_code, i.sku_name, COALESCE(c.name,'未分类') category_name, "
                + "COALESCE(SUM(i.qty - i.refunded_qty),0) qty, COALESCE(SUM(i.payable_amount - i.refunded_amount),0) amount, "
                + "COALESCE(SUM(CASE WHEN i.qty > 0 THEN i.cost_amount * (i.qty - i.refunded_qty) / i.qty ELSE 0 END),0) cost "
                + "FROM sale_order_item i JOIN sale_order o ON o.id = i.order_id AND o.tenant_id = i.tenant_id "
                + "LEFT JOIN prod_sku k ON k.id = i.sku_id AND k.tenant_id = i.tenant_id "
                + "LEFT JOIN prod_spu sp ON sp.id = k.spu_id AND sp.tenant_id = k.tenant_id "
                + "LEFT JOIN prod_category c ON c.id = sp.category_id AND c.tenant_id = sp.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.biz_date BETWEEN :start AND :end "
                + "GROUP BY i.sku_id, i.sku_code, i.sku_name, c.name ORDER BY amount DESC LIMIT :lim", p, (rs, i) -> {
            BigDecimal amount = money(rs.getBigDecimal("amount"));
            BigDecimal cost = money(rs.getBigDecimal("cost"));
            return new TopProduct(rs.getLong("sku_id"), rs.getString("sku_code"), rs.getString("sku_name"),
                    rs.getString("category_name"), qty(rs.getBigDecimal("qty")), amount, cost, money(amount.subtract(cost)));
        });
    }

    public List<CategoryRank> categoryRank(Long storeId, LocalDate startDate, LocalDate endDate) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startOr(startDate, end);
        checkRange(start, end);
        Long tid = AuthContext.requireTenantId();
        List<Long> stores = scopeStores(storeId);
        if (stores.isEmpty()) return List.of();
        MapSqlParameterSource p = new MapSqlParameterSource(base(tid, stores).getValues())
                .addValue("start", start).addValue("end", end);
        return jdbc.query("SELECT sp.category_id, COALESCE(c.name,'未分类') category_name, "
                + "COALESCE(SUM(i.qty - i.refunded_qty),0) qty, COALESCE(SUM(i.payable_amount - i.refunded_amount),0) amount, "
                + "COALESCE(SUM(CASE WHEN i.qty > 0 THEN i.cost_amount * (i.qty - i.refunded_qty) / i.qty ELSE 0 END),0) cost "
                + "FROM sale_order_item i JOIN sale_order o ON o.id = i.order_id AND o.tenant_id = i.tenant_id "
                + "LEFT JOIN prod_sku k ON k.id = i.sku_id AND k.tenant_id = i.tenant_id "
                + "LEFT JOIN prod_spu sp ON sp.id = k.spu_id AND sp.tenant_id = k.tenant_id "
                + "LEFT JOIN prod_category c ON c.id = sp.category_id AND c.tenant_id = sp.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.biz_date BETWEEN :start AND :end "
                + "GROUP BY sp.category_id, c.name ORDER BY amount DESC", p, (rs, i) -> {
            BigDecimal amount = money(rs.getBigDecimal("amount"));
            BigDecimal cost = money(rs.getBigDecimal("cost"));
            long catId = rs.getLong("category_id");
            return new CategoryRank(rs.wasNull() ? null : catId, rs.getString("category_name"), qty(rs.getBigDecimal("qty")),
                    amount, money(amount.subtract(cost)));
        });
    }

    public List<HourlyRow> hourly(Long storeId, LocalDate startDate, LocalDate endDate) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startOr(startDate, end);
        checkRange(start, end);
        Long tid = AuthContext.requireTenantId();
        List<Long> stores = scopeStores(storeId);
        Map<Integer, HourlyRow> map = new LinkedHashMap<>();
        for (int h = 0; h < 24; h++) map.put(h, new HourlyRow(h, 0, ZERO.setScale(2)));
        if (stores.isEmpty()) return new ArrayList<>(map.values());
        MapSqlParameterSource p = new MapSqlParameterSource(base(tid, stores).getValues())
                .addValue("start", start).addValue("end", end);
        jdbc.query("SELECT CAST(EXTRACT(HOUR FROM o.created_at) AS INT) h, COUNT(*) cnt, COALESCE(SUM(o.payable_amount),0) amt "
                + "FROM sale_order o WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.biz_date BETWEEN :start AND :end "
                + "GROUP BY CAST(EXTRACT(HOUR FROM o.created_at) AS INT)", p, rs -> {
            HourlyRow r = map.get(rs.getInt("h"));
            if (r != null) map.put(rs.getInt("h"), new HourlyRow(r.hour(), rs.getLong("cnt"), money(rs.getBigDecimal("amt"))));
        });
        return new ArrayList<>(map.values());
    }

    public List<StoreCompareRow> storeCompare(Long storeId, LocalDate startDate, LocalDate endDate) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startOr(startDate, end);
        checkRange(start, end);
        Long tid = AuthContext.requireTenantId();
        List<Long> stores = scopeStores(storeId);
        if (stores.isEmpty()) return List.of();
        return storeCompareInternal(base(tid, stores), start, end);
    }

    private List<StoreCompareRow> storeCompareInternal(MapSqlParameterSource base, LocalDate start, LocalDate end) {
        MapSqlParameterSource p = new MapSqlParameterSource(base.getValues())
                .addValue("start", start).addValue("end", end)
                .addValue("startTs", start.atStartOfDay()).addValue("endTs", end.plusDays(1).atStartOfDay());
        return jdbc.query("SELECT s.id store_id, s.name store_name, "
                + "(SELECT COUNT(*) FROM sale_order o WHERE o.tenant_id = :tid AND o.store_id = s.id AND o.biz_date BETWEEN :start AND :end) order_count, "
                + "(SELECT COALESCE(SUM(o.payable_amount),0) FROM sale_order o WHERE o.tenant_id = :tid AND o.store_id = s.id AND o.biz_date BETWEEN :start AND :end) sales, "
                + "(SELECT COALESCE(SUM(i.cost_amount),0) FROM sale_order_item i JOIN sale_order o ON o.id = i.order_id AND o.tenant_id = i.tenant_id "
                + " WHERE o.tenant_id = :tid AND o.store_id = s.id AND o.biz_date BETWEEN :start AND :end) order_cost, "
                + "(SELECT COALESCE(SUM(r.amount),0) FROM sale_refund r WHERE r.tenant_id = :tid AND r.store_id = s.id "
                + " AND r.created_at >= :startTs AND r.created_at < :endTs) refund_amt, "
                + "(SELECT COALESCE(SUM(r.cost_amount),0) FROM sale_refund r WHERE r.tenant_id = :tid AND r.store_id = s.id "
                + " AND r.created_at >= :startTs AND r.created_at < :endTs) refund_cost "
                + "FROM org_store s WHERE s.tenant_id = :tid AND s.id IN (:stores) AND s.deleted_at IS NULL ORDER BY sales DESC", p,
                (rs, i) -> {
                    long cnt = rs.getLong("order_count");
                    BigDecimal sales = money(rs.getBigDecimal("sales"));
                    BigDecimal refund = money(rs.getBigDecimal("refund_amt"));
                    BigDecimal cost = money(nz(rs.getBigDecimal("order_cost")).subtract(nz(rs.getBigDecimal("refund_cost"))));
                    BigDecimal profit = money(sales.subtract(refund).subtract(cost));
                    BigDecimal avg = cnt == 0 ? ZERO.setScale(2) : sales.divide(BigDecimal.valueOf(cnt), 2, RoundingMode.HALF_UP);
                    return new StoreCompareRow(rs.getLong("store_id"), rs.getString("store_name"), cnt, sales, refund, cost,
                            profit, pct(profit, sales.subtract(refund)), avg);
                });
    }

    // ==================== 采购报表 ====================

    public PurchaseReportVO purchaseReport(Long storeId, LocalDate startDate, LocalDate endDate) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startOr(startDate, end);
        checkRange(start, end);
        Long tid = AuthContext.requireTenantId();
        List<Long> stores = scopeStores(storeId);
        if (stores.isEmpty()) {
            return new PurchaseReportVO(start, end, 0, ZERO.setScale(2), ZERO.setScale(2), 0, ZERO.setScale(2),
                    List.of(), List.of(), List.of());
        }
        MapSqlParameterSource p = new MapSqlParameterSource(base(tid, stores).getValues())
                .addValue("startTs", start.atStartOfDay()).addValue("endTs", end.plusDays(1).atStartOfDay());

        Map<String, Object> totals = jdbc.queryForMap("SELECT COUNT(*) cnt, COALESCE(SUM(o.total_amount),0) amt FROM pur_order o "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.deleted_at IS NULL "
                + "AND o.status NOT IN ('draft','cancelled','rejected') "
                + "AND o.created_at >= :startTs AND o.created_at < :endTs", p);
        long orderCount = ((Number) totals.get("cnt")).longValue();
        BigDecimal totalAmount = money((BigDecimal) totals.get("amt"));
        BigDecimal receivedAmount = sum("SELECT COALESCE(SUM(r.total_amount),0) FROM pur_receipt r "
                + "JOIN pur_order o ON o.id = r.order_id AND o.tenant_id = r.tenant_id "
                + "WHERE r.tenant_id = :tid AND o.store_id IN (:stores) AND r.created_at >= :startTs AND r.created_at < :endTs", p);
        long pendingCount = count("SELECT COUNT(*) FROM pur_order WHERE tenant_id = :tid AND store_id IN (:stores) AND status = 'pending'", p);
        BigDecimal returnAmount = sum("SELECT COALESCE(SUM(total_amount),0) FROM pur_return WHERE tenant_id = :tid "
                + "AND store_id IN (:stores) AND status NOT IN ('rejected','cancelled') "
                + "AND created_at >= :startTs AND created_at < :endTs", p);
        List<PurchaseDailyRow> daily = jdbc.query("SELECT CAST(o.created_at AS DATE) d, COUNT(*) cnt, COALESCE(SUM(o.total_amount),0) amt "
                + "FROM pur_order o WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.deleted_at IS NULL "
                + "AND o.status NOT IN ('draft','cancelled','rejected') "
                + "AND o.created_at >= :startTs AND o.created_at < :endTs GROUP BY CAST(o.created_at AS DATE) ORDER BY d", p,
                (rs, i) -> new PurchaseDailyRow(rs.getObject("d", LocalDate.class), rs.getLong("cnt"), money(rs.getBigDecimal("amt"))));
        List<SupplierStat> bySupplier = jdbc.query("SELECT o.supplier_id, COALESCE(s.name,'未知供应商') supplier_name, COUNT(*) cnt, "
                + "COALESCE(SUM(o.total_amount),0) amt FROM pur_order o LEFT JOIN pur_supplier s ON s.id = o.supplier_id AND s.tenant_id = o.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.deleted_at IS NULL "
                + "AND o.status NOT IN ('draft','cancelled','rejected') "
                + "AND o.created_at >= :startTs AND o.created_at < :endTs GROUP BY o.supplier_id, s.name ORDER BY amt DESC", p,
                (rs, i) -> new SupplierStat(rs.getLong("supplier_id"), rs.getString("supplier_name"), rs.getLong("cnt"),
                        money(rs.getBigDecimal("amt"))));
        List<NameValue> statusDist = jdbc.query("SELECT o.status name, COUNT(*) value FROM pur_order o "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.deleted_at IS NULL "
                + "AND o.created_at >= :startTs AND o.created_at < :endTs GROUP BY o.status ORDER BY value DESC", p,
                (rs, i) -> new NameValue(rs.getString("name"), BigDecimal.valueOf(rs.getLong("value"))));
        return new PurchaseReportVO(start, end, orderCount, totalAmount, receivedAmount, pendingCount, returnAmount,
                daily, bySupplier, statusDist);
    }

    // ==================== 会员报表 ====================

    public MemberReportVO memberReport(Long storeId, LocalDate startDate, LocalDate endDate) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startOr(startDate, end);
        checkRange(start, end);
        Long tid = AuthContext.requireTenantId();
        List<Long> stores = scopeStores(storeId);
        MapSqlParameterSource p = new MapSqlParameterSource(base(tid, stores).getValues())
                .addValue("start", start).addValue("end", end)
                .addValue("startTs", start.atStartOfDay()).addValue("endTs", end.plusDays(1).atStartOfDay());

        long totalMembers = count("SELECT COUNT(*) FROM mbr_member WHERE tenant_id = :tid AND deleted_at IS NULL", p);
        long newMembers = count("SELECT COUNT(*) FROM mbr_member WHERE tenant_id = :tid AND deleted_at IS NULL "
                + "AND created_at >= :startTs AND created_at < :endTs", p);
        long pointsBalance = count("SELECT COALESCE(SUM(points),0) FROM mbr_member WHERE tenant_id = :tid AND deleted_at IS NULL", p);
        BigDecimal totalBalance = sum("SELECT COALESCE(SUM(balance),0) FROM mbr_member WHERE tenant_id = :tid AND deleted_at IS NULL", p);
        long pointsIssued = count("SELECT COALESCE(SUM(points),0) FROM mbr_points_log WHERE tenant_id = :tid "
                + "AND type IN ('earn','adjust') AND points > 0 AND created_at >= :startTs AND created_at < :endTs", p);
        long pointsRedeemed = count("SELECT COALESCE(SUM(-points),0) FROM mbr_points_log WHERE tenant_id = :tid "
                + "AND type = 'redeem' AND created_at >= :startTs AND created_at < :endTs", p);
        if (stores.isEmpty()) {
            return new MemberReportVO(start, end, totalMembers, newMembers, 0, ZERO.setScale(2), ZERO.setScale(2),
                    ZERO.setScale(2), pointsIssued, pointsRedeemed, pointsBalance, totalBalance, List.of());
        }
        Map<String, Object> salesRow = jdbc.queryForMap("SELECT COALESCE(SUM(o.payable_amount),0) total, "
                + "COALESCE(SUM(CASE WHEN o.member_id IS NOT NULL THEN o.payable_amount ELSE 0 END),0) member_sales, "
                + "COUNT(CASE WHEN o.member_id IS NOT NULL THEN 1 END) member_orders "
                + "FROM sale_order o WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.biz_date BETWEEN :start AND :end", p);
        BigDecimal totalSales = money((BigDecimal) salesRow.get("total"));
        BigDecimal memberSales = money((BigDecimal) salesRow.get("member_sales"));
        long memberOrders = ((Number) salesRow.get("member_orders")).longValue();
        List<MemberStatRow> topMembers = jdbc.query("SELECT o.member_id, m.member_no, m.name, m.phone, l.name level_name, "
                + "COUNT(*) cnt, COALESCE(SUM(o.payable_amount),0) amt, m.points, m.balance "
                + "FROM sale_order o JOIN mbr_member m ON m.id = o.member_id AND m.tenant_id = o.tenant_id "
                + "LEFT JOIN mbr_level l ON l.id = m.level_id AND l.tenant_id = m.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.biz_date BETWEEN :start AND :end "
                + "AND o.member_id IS NOT NULL GROUP BY o.member_id, m.member_no, m.name, m.phone, l.name, m.points, m.balance "
                + "ORDER BY amt DESC LIMIT 10", p,
                (rs, i) -> new MemberStatRow(rs.getLong("member_id"), rs.getString("member_no"), rs.getString("name"),
                        rs.getString("phone"), rs.getString("level_name"), rs.getLong("cnt"), money(rs.getBigDecimal("amt")),
                        rs.getInt("points"), money(rs.getBigDecimal("balance"))));
        return new MemberReportVO(start, end, totalMembers, newMembers, memberOrders, memberSales, totalSales,
                pct(memberSales, totalSales), pointsIssued, pointsRedeemed, pointsBalance, totalBalance, topMembers);
    }

    // ==================== 库存分析 ====================

    public InventoryReportVO inventoryReport(Long storeId, String keyword, Integer slowDays, Integer limit) {
        Long tid = AuthContext.requireTenantId();
        List<Long> stores = scopeStores(storeId);
        int days = slowDays == null || slowDays <= 0 ? 30 : Math.min(slowDays, 365);
        int lim = clampLimit(limit, 500, 2000);
        if (stores.isEmpty()) {
            return new InventoryReportVO(ZERO.setScale(3), ZERO.setScale(2), 0, 0, ZERO.setScale(2), days, List.of());
        }
        LocalDate today = LocalDate.now();
        LocalDate start30 = today.minusDays(29);
        MapSqlParameterSource p = new MapSqlParameterSource(base(tid, stores).getValues())
                .addValue("start30", start30).addValue("today", today)
                .addValue("kw", keyword == null || keyword.isBlank() ? null : "%" + keyword.trim() + "%")
                .addValue("lim", lim);
        Map<String, BigDecimal[]> sales30 = new HashMap<>();
        jdbc.query("SELECT o.store_id, i.sku_id, COALESCE(SUM(i.qty - i.refunded_qty),0) qty, "
                + "COALESCE(SUM(i.payable_amount - i.refunded_amount),0) amt FROM sale_order_item i "
                + "JOIN sale_order o ON o.id = i.order_id AND o.tenant_id = i.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) AND o.biz_date BETWEEN :start30 AND :today "
                + "GROUP BY o.store_id, i.sku_id", p, rs -> {
            sales30.put(rs.getLong("store_id") + ":" + rs.getLong("sku_id"),
                    new BigDecimal[]{nz(rs.getBigDecimal("qty")), nz(rs.getBigDecimal("amt"))});
        });
        Map<String, LocalDate> lastSale = new HashMap<>();
        jdbc.query("SELECT o.store_id, i.sku_id, MAX(o.biz_date) d FROM sale_order_item i "
                + "JOIN sale_order o ON o.id = i.order_id AND o.tenant_id = i.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id IN (:stores) GROUP BY o.store_id, i.sku_id", p, rs -> {
            lastSale.put(rs.getLong("store_id") + ":" + rs.getLong("sku_id"), rs.getObject("d", LocalDate.class));
        });
        List<InventoryRow> rows = jdbc.query("SELECT s.store_id, st.name store_name, s.sku_id, k.code sku_code, k.name sku_name, "
                + "COALESCE(c.name,'未分类') category_name, s.qty, s.avg_cost FROM inv_stock s "
                + "JOIN org_store st ON st.id = s.store_id AND st.tenant_id = s.tenant_id "
                + "JOIN prod_sku k ON k.id = s.sku_id AND k.tenant_id = s.tenant_id "
                + "LEFT JOIN prod_spu sp ON sp.id = k.spu_id AND sp.tenant_id = k.tenant_id "
                + "LEFT JOIN prod_category c ON c.id = sp.category_id AND c.tenant_id = sp.tenant_id "
                + "WHERE s.tenant_id = :tid AND s.store_id IN (:stores) AND s.qty > 0 "
                + "AND (CAST(:kw AS TEXT) IS NULL OR k.name ILIKE CAST(:kw AS TEXT) OR k.code ILIKE CAST(:kw AS TEXT)) "
                + "ORDER BY s.qty * s.avg_cost DESC LIMIT :lim", p, (rs, i) -> {
            long sid = rs.getLong("store_id");
            long skuId = rs.getLong("sku_id");
            BigDecimal q = qty(rs.getBigDecimal("qty"));
            BigDecimal avg = nz(rs.getBigDecimal("avg_cost"));
            BigDecimal amt = money(q.multiply(avg));
            String key = sid + ":" + skuId;
            BigDecimal[] s30 = sales30.get(key);
            BigDecimal salesQty = s30 == null ? ZERO : qty(s30[0]);
            BigDecimal salesAmt = s30 == null ? ZERO.setScale(2) : money(s30[1]);
            LocalDate last = lastSale.get(key);
            Integer since = last == null ? null : (int) java.time.temporal.ChronoUnit.DAYS.between(last, today);
            boolean slow = since == null || since >= days;
            return new InventoryRow(sid, rs.getString("store_name"), skuId, rs.getString("sku_code"), rs.getString("sku_name"),
                    rs.getString("category_name"), q, avg.setScale(4, RoundingMode.HALF_UP), amt, salesQty, salesAmt, last, since, slow);
        });
        BigDecimal totalQty = ZERO, totalAmt = ZERO, slowAmt = ZERO;
        long slowCnt = 0;
        for (InventoryRow r : rows) {
            totalQty = totalQty.add(r.qty());
            totalAmt = totalAmt.add(r.amount());
            if (r.slowMoving()) {
                slowCnt++;
                slowAmt = slowAmt.add(r.amount());
            }
        }
        return new InventoryReportVO(qty(totalQty), money(totalAmt), rows.size(), slowCnt, money(slowAmt), days, rows);
    }

    // ==================== CSV 导出 ====================

    public String exportSalesCsv(Long storeId, LocalDate startDate, LocalDate endDate) {
        SalesReportVO r = salesReport(storeId, startDate, endDate);
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(CsvUtil.line("日期", "订单数", "退款笔数", "商品原价", "优惠金额", "优惠券", "应收金额", "退款金额", "销售成本", "毛利", "毛利率%")).append("\n");
        for (DailySalesRow row : r.rows()) {
            sb.append(CsvUtil.line(row.date(), row.orderCount(), row.refundCount(), row.totalAmount(), row.discountAmount(),
                    row.couponAmount(), row.payableAmount(), row.refundAmount(), row.costAmount(), row.grossProfit(),
                    row.grossMargin())).append("\n");
        }
        sb.append(CsvUtil.line("合计", r.orderCount(), r.refundCount(), r.totalAmount(), r.discountAmount(), r.couponAmount(),
                r.payableAmount(), r.refundAmount(), r.costAmount(), r.grossProfit(), r.grossMargin())).append("\n");
        return sb.toString();
    }

    public String exportProductRankCsv(Long storeId, LocalDate startDate, LocalDate endDate) {
        List<TopProduct> rows = productRank(storeId, startDate, endDate, 200);
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(CsvUtil.line("SKU编码", "商品名称", "分类", "净销量", "净销售额", "成本", "毛利")).append("\n");
        for (TopProduct p : rows) {
            sb.append(CsvUtil.line(p.skuCode(), p.skuName(), p.categoryName(), p.qty(), p.amount(), p.costAmount(),
                    p.grossProfit())).append("\n");
        }
        return sb.toString();
    }

    public String exportInventoryCsv(Long storeId, String keyword, Integer slowDays) {
        InventoryReportVO r = inventoryReport(storeId, keyword, slowDays, 2000);
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(CsvUtil.line("门店", "SKU编码", "商品名称", "分类", "库存数量", "平均成本", "库存金额", "近30天销量", "近30天销售额",
                "最近销售日期", "距今未销天数", "是否滞销")).append("\n");
        for (InventoryRow row : r.rows()) {
            sb.append(CsvUtil.line(row.storeName(), row.skuCode(), row.skuName(), row.categoryName(), row.qty(), row.avgCost(),
                    row.amount(), row.sales30(), row.salesAmount30(), row.lastSaleDate(), row.daysSinceLastSale(),
                    row.slowMoving() ? "是" : "否")).append("\n");
        }
        return sb.toString();
    }
}
