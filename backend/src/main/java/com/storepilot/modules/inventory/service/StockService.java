package com.storepilot.modules.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.common.security.StoreScopeService;
import com.storepilot.common.util.JsonUtil;
import com.storepilot.common.util.NumUtil;
import com.storepilot.modules.inventory.dto.InventoryDtos.*;
import com.storepilot.modules.inventory.entity.InvStock;
import com.storepilot.modules.inventory.entity.InvStockLog;
import com.storepilot.modules.inventory.entity.InvStockRule;
import com.storepilot.modules.inventory.mapper.InvStockLogMapper;
import com.storepilot.modules.inventory.mapper.InvStockMapper;
import com.storepilot.modules.inventory.mapper.InvStockRuleMapper;
import com.storepilot.modules.notification.service.NotificationService;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.entity.OrgWarehouse;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.org.mapper.OrgWarehouseMapper;
import com.storepilot.modules.product.entity.ProdSku;
import com.storepilot.modules.product.entity.ProdSpu;
import com.storepilot.modules.product.mapper.ProdSkuMapper;
import com.storepilot.modules.product.mapper.ProdSpuMapper;
import com.storepilot.modules.tenant.service.TenantConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 库存台账核心：移动加权平均成本法 + 行锁防超卖 + 全量流水。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockService {

    public static final Map<String, String> BIZ_TYPE_LABELS = Map.ofEntries(
            Map.entry("init", "期初建账"),
            Map.entry("purchase_in", "采购入库"),
            Map.entry("purchase_return", "采购退货"),
            Map.entry("sale_out", "销售出库"),
            Map.entry("sale_return", "销售退货入库"),
            Map.entry("adjustment_loss", "报损出库"),
            Map.entry("adjustment_profit", "报溢入库"),
            Map.entry("transfer_out", "调拨出库"),
            Map.entry("transfer_in", "调拨入库"),
            Map.entry("stocktake_profit", "盘点盘盈"),
            Map.entry("stocktake_loss", "盘点盘亏")
    );

    private final InvStockMapper stockMapper;
    private final InvStockLogMapper stockLogMapper;
    private final InvStockRuleMapper ruleMapper;
    private final OrgStoreMapper storeMapper;
    private final OrgWarehouseMapper warehouseMapper;
    private final ProdSkuMapper skuMapper;
    private final ProdSpuMapper spuMapper;
    private final TenantConfigService configService;
    private final StoreScopeService storeScope;
    private final NotificationService notificationService;

    public record StockChangeResult(BigDecimal unitCost, BigDecimal costAmount, BigDecimal qtyAfter, BigDecimal avgCost) {}

    /**
     * 库存变动唯一入口（必须在事务中调用）：
     * - 通过 SELECT ... FOR UPDATE 行锁串行化同一仓库同一 SKU 的并发扣减，防止超卖
     * - 入库按移动加权平均重算成本；出库按当前移动平均成本结转
     * - 写入不可变库存流水
     */
    @Transactional(rollbackFor = Exception.class)
    public StockChangeResult applyChange(Long tenantId, OrgWarehouse wh, ProdSku sku, BigDecimal changeQty, String bizType,
                                         String orderNo, BigDecimal inboundUnitCost, Long operatorId, String operatorName, String remark) {
        if (changeQty == null || changeQty.compareTo(BigDecimal.ZERO) == 0) {
            throw BizException.badRequest("库存变动数量不能为 0");
        }
        BigDecimal delta = changeQty.setScale(3, RoundingMode.HALF_UP);
        stockMapper.insertIfAbsent(tenantId, wh.getStoreId(), wh.getId(), sku.getId());
        InvStock stock = stockMapper.selectForUpdate(tenantId, wh.getId(), sku.getId());
        if (stock == null) throw BizException.business("库存记录初始化失败，请重试");
        return applyLocked(tenantId, wh, sku, stock, delta, bizType, orderNo, inboundUnitCost, operatorId, operatorName, remark);
    }

    /**
     * 盘点专用：在行锁内直接把库存调整为实盘数量，按差额生成盘盈/盘亏流水。
     */
    @Transactional(rollbackFor = Exception.class)
    public StockChangeResult reconcileTo(Long tenantId, OrgWarehouse wh, ProdSku sku, BigDecimal actualQty, String orderNo,
                                         Long operatorId, String operatorName, String remark) {
        stockMapper.insertIfAbsent(tenantId, wh.getStoreId(), wh.getId(), sku.getId());
        InvStock stock = stockMapper.selectForUpdate(tenantId, wh.getId(), sku.getId());
        if (stock == null) throw BizException.business("库存记录初始化失败，请重试");
        BigDecimal delta = actualQty.subtract(NumUtil.nz(stock.getQty())).setScale(3, RoundingMode.HALF_UP);
        if (delta.signum() == 0) {
            return new StockChangeResult(NumUtil.nz(stock.getAvgCost()), BigDecimal.ZERO, NumUtil.nz(stock.getQty()), NumUtil.nz(stock.getAvgCost()));
        }
        String biz = delta.signum() > 0 ? "stocktake_profit" : "stocktake_loss";
        return applyLocked(tenantId, wh, sku, stock, delta, biz, orderNo, null, operatorId, operatorName, remark);
    }

    private StockChangeResult applyLocked(Long tenantId, OrgWarehouse wh, ProdSku sku, InvStock stock, BigDecimal delta,
                                          String bizType, String orderNo, BigDecimal inboundUnitCost, Long operatorId,
                                          String operatorName, String remark) {
        BigDecimal before = NumUtil.nz(stock.getQty());
        BigDecimal totalCost = NumUtil.nz(stock.getTotalCost());
        BigDecimal avgCost = NumUtil.nz(stock.getAvgCost());
        BigDecimal newQty;
        BigDecimal unitCost;
        BigDecimal changeAmount;
        BigDecimal newTotalCost;
        BigDecimal newAvgCost;

        if (delta.signum() > 0) {
            unitCost = (inboundUnitCost == null ? avgCost : inboundUnitCost).setScale(4, RoundingMode.HALF_UP);
            newQty = before.add(delta);
            changeAmount = delta.multiply(unitCost).setScale(4, RoundingMode.HALF_UP);
            newTotalCost = totalCost.add(changeAmount).setScale(4, RoundingMode.HALF_UP);
            newAvgCost = newQty.signum() > 0 ? newTotalCost.divide(newQty, 4, RoundingMode.HALF_UP) : unitCost;
        } else {
            BigDecimal need = delta.negate();
            if (before.compareTo(need) < 0 && !configService.allowNegativeStock(tenantId)) {
                throw BizException.business("库存不足：" + sku.getName() + " 当前库存 " + before.stripTrailingZeros().toPlainString()
                        + "，需要 " + need.stripTrailingZeros().toPlainString());
            }
            unitCost = avgCost.setScale(4, RoundingMode.HALF_UP);
            changeAmount = need.multiply(unitCost).setScale(4, RoundingMode.HALF_UP).negate();
            newQty = before.subtract(need);
            newTotalCost = newQty.signum() > 0 ? totalCost.add(changeAmount).max(BigDecimal.ZERO).setScale(4, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(4);
            newAvgCost = newQty.signum() > 0 ? newTotalCost.divide(newQty, 4, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(4);
        }

        stock.setQty(newQty);
        stock.setAvgCost(newAvgCost);
        stock.setTotalCost(newTotalCost);
        stockMapper.updateById(stock);

        InvStockLog logRow = new InvStockLog();
        logRow.setTenantId(tenantId);
        logRow.setStoreId(wh.getStoreId());
        logRow.setWarehouseId(wh.getId());
        logRow.setSkuId(sku.getId());
        logRow.setBizType(bizType);
        logRow.setOrderNo(orderNo);
        logRow.setQtyBefore(before);
        logRow.setChangeQty(delta);
        logRow.setQtyAfter(newQty);
        logRow.setUnitCost(unitCost);
        logRow.setAmount(changeAmount);
        logRow.setOperatorId(operatorId);
        logRow.setOperatorName(operatorName);
        logRow.setRemark(remark);
        stockLogMapper.insert(logRow);

        if (delta.signum() < 0) {
            checkLowStockWarning(tenantId, wh.getStoreId(), sku, delta);
        }
        return new StockChangeResult(unitCost, changeAmount.abs(), newQty, newAvgCost);
    }

    private void checkLowStockWarning(Long tenantId, Long storeId, ProdSku sku, BigDecimal delta) {
        try {
            InvStockRule rule = ruleMapper.selectOne(new LambdaQueryWrapper<InvStockRule>()
                    .eq(InvStockRule::getTenantId, tenantId).eq(InvStockRule::getStoreId, storeId)
                    .eq(InvStockRule::getSkuId, sku.getId()).eq(InvStockRule::getIsActive, true).last("limit 1"));
            if (rule == null || rule.getMinQty() == null) return;
            BigDecimal storeQtyAfter = NumUtil.nz(stockMapper.sumQtyByStoreSku(tenantId, storeId, sku.getId()));
            BigDecimal storeQtyBefore = storeQtyAfter.subtract(delta);
            if (storeQtyBefore.compareTo(rule.getMinQty()) > 0 && storeQtyAfter.compareTo(rule.getMinQty()) <= 0) {
                OrgStore store = storeMapper.selectById(storeId);
                Map<String, String> vars = new HashMap<>();
                vars.put("skuName", sku.getName());
                vars.put("storeName", store == null ? "" : store.getName());
                vars.put("qty", storeQtyAfter.stripTrailingZeros().toPlainString());
                vars.put("minQty", rule.getMinQty().stripTrailingZeros().toPlainString());
                notificationService.notifyByPermission(tenantId, storeId, "inventory:view", "stock_warning", vars, "product", sku.getId());
            }
        } catch (Exception e) {
            log.warn("库存预警通知发送失败: {}", e.getMessage());
        }
    }

    // ==================== 查询 ====================

    public PageResult<StockRowVO> listStock(StockQuery q, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = allowedStores(q.storeId());
        if (allowed.isEmpty()) return PageResult.of(List.of(), 0, pq.safePage(), pq.safePageSize());
        Long warehouseId = q.warehouseId();
        if (warehouseId != null) {
            OrgWarehouse wh = warehouseMapper.selectById(warehouseId);
            if (wh == null || !allowed.contains(wh.getStoreId())) throw BizException.forbidden("无权访问该仓库");
        }
        LambdaQueryWrapper<InvStock> qw = new LambdaQueryWrapper<InvStock>()
                .eq(InvStock::getTenantId, tenantId)
                .in(InvStock::getStoreId, allowed)
                .eq(warehouseId != null, InvStock::getWarehouseId, warehouseId)
                .ne(!Boolean.FALSE.equals(q.onlyStock()), InvStock::getQty, BigDecimal.ZERO)
                .orderByDesc(InvStock::getQty).orderByAsc(InvStock::getId);
        if (q.keyword() != null && !q.keyword().isBlank()) {
            List<Long> skuIds = matchSkuIds(tenantId, q.keyword().trim());
            if (skuIds.isEmpty()) return PageResult.of(List.of(), 0, pq.safePage(), pq.safePageSize());
            qw.in(InvStock::getSkuId, skuIds);
        }
        Page<InvStock> p = stockMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        List<StockRowVO> items = enrichStocks(tenantId, p.getRecords());
        return PageResult.of(items, p.getTotal(), p.getCurrent(), p.getSize());
    }

    public List<StockRowVO> enrichStocks(Long tenantId, List<InvStock> rows) {
        if (rows.isEmpty()) return List.of();
        Set<Long> skuIds = rows.stream().map(InvStock::getSkuId).collect(Collectors.toSet());
        Set<Long> storeIds = rows.stream().map(InvStock::getStoreId).collect(Collectors.toSet());
        Set<Long> whIds = rows.stream().map(InvStock::getWarehouseId).collect(Collectors.toSet());
        Map<Long, ProdSku> skuMap = skuMapper.selectBatchIds(skuIds).stream().collect(Collectors.toMap(ProdSku::getId, k -> k));
        Set<Long> spuIds = skuMap.values().stream().map(ProdSku::getSpuId).collect(Collectors.toSet());
        Map<Long, ProdSpu> spuMap = spuIds.isEmpty() ? Map.of() : spuMapper.selectBatchIds(spuIds).stream().collect(Collectors.toMap(ProdSpu::getId, s -> s));
        Map<Long, OrgStore> storeMap = storeMapper.selectBatchIds(storeIds).stream().collect(Collectors.toMap(OrgStore::getId, s -> s));
        Map<Long, OrgWarehouse> whMap = warehouseMapper.selectBatchIds(whIds).stream().collect(Collectors.toMap(OrgWarehouse::getId, w -> w));
        List<InvStockRule> rules = ruleMapper.selectList(new LambdaQueryWrapper<InvStockRule>().eq(InvStockRule::getTenantId, tenantId)
                .in(InvStockRule::getStoreId, storeIds).in(InvStockRule::getSkuId, skuIds).eq(InvStockRule::getIsActive, true));
        Map<String, InvStockRule> ruleMap = rules.stream().collect(Collectors.toMap(r -> r.getStoreId() + ":" + r.getSkuId(), r -> r, (a, b) -> a));
        // 门店级库存（跨仓库合计），用于预警判断
        Map<String, BigDecimal> storeQty = new HashMap<>();
        List<InvStock> siblings = stockMapper.selectList(new LambdaQueryWrapper<InvStock>().eq(InvStock::getTenantId, tenantId)
                .in(InvStock::getStoreId, storeIds).in(InvStock::getSkuId, skuIds));
        for (InvStock s : siblings) {
            storeQty.merge(s.getStoreId() + ":" + s.getSkuId(), NumUtil.nz(s.getQty()), BigDecimal::add);
        }
        List<StockRowVO> out = new ArrayList<>();
        for (InvStock s : rows) {
            ProdSku sku = skuMap.get(s.getSkuId());
            ProdSpu spu = sku == null ? null : spuMap.get(sku.getSpuId());
            OrgStore store = storeMap.get(s.getStoreId());
            OrgWarehouse wh = whMap.get(s.getWarehouseId());
            InvStockRule rule = ruleMap.get(s.getStoreId() + ":" + s.getSkuId());
            BigDecimal sq = storeQty.getOrDefault(s.getStoreId() + ":" + s.getSkuId(), NumUtil.nz(s.getQty()));
            String warning = "normal";
            if (rule != null) {
                if (rule.getMinQty() != null && sq.compareTo(rule.getMinQty()) <= 0 && sq.compareTo(BigDecimal.ZERO) >= 0) warning = "low";
                else if (rule.getMaxQty() != null && sq.compareTo(rule.getMaxQty()) >= 0) warning = "over";
            }
            out.add(new StockRowVO(s.getId(), s.getStoreId(), store == null ? null : store.getName(), s.getWarehouseId(),
                    wh == null ? null : wh.getName(), s.getSkuId(), sku == null ? null : sku.getCode(), sku == null ? null : sku.getName(),
                    spu == null ? null : spu.getName(), sku == null ? null : sku.getPrimaryBarcode(), sku == null ? null : sku.getUnit(),
                    specsText(sku == null ? null : sku.getSpecs()), NumUtil.nz(s.getQty()), sq, NumUtil.nz(s.getLockedQty()),
                    NumUtil.nz(s.getAvgCost()), NumUtil.nz(s.getTotalCost()), NumUtil.money(sq.multiply(NumUtil.nz(s.getAvgCost()))),
                    rule == null ? null : rule.getMinQty(), rule == null ? null : rule.getMaxQty(), warning));
        }
        return out;
    }

    public StockSummaryVO stockSummary(Long storeId, Long warehouseId) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = allowedStores(storeId);
        if (allowed.isEmpty()) return new StockSummaryVO(0, BigDecimal.ZERO, BigDecimal.ZERO, 0);
        List<InvStock> rows = stockMapper.selectList(new LambdaQueryWrapper<InvStock>()
                .eq(InvStock::getTenantId, tenantId).in(InvStock::getStoreId, allowed)
                .eq(warehouseId != null, InvStock::getWarehouseId, warehouseId).ne(InvStock::getQty, BigDecimal.ZERO));
        Set<Long> skuIds = rows.stream().map(InvStock::getSkuId).collect(Collectors.toSet());
        long warningCount = 0;
        if (!skuIds.isEmpty()) {
            List<InvStockRule> rules = ruleMapper.selectList(new LambdaQueryWrapper<InvStockRule>().eq(InvStockRule::getTenantId, tenantId)
                    .in(InvStockRule::getStoreId, allowed).in(InvStockRule::getSkuId, skuIds).eq(InvStockRule::getIsActive, true));
            for (InvStockRule r : rules) {
                BigDecimal total = NumUtil.nz(stockMapper.sumQtyByStoreSku(tenantId, r.getStoreId(), r.getSkuId()));
                if ((r.getMinQty() != null && total.compareTo(r.getMinQty()) <= 0) || (r.getMaxQty() != null && total.compareTo(r.getMaxQty()) >= 0)) {
                    warningCount++;
                }
            }
        }
        BigDecimal totalQty = rows.stream().map(r -> NumUtil.nz(r.getQty())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCost = rows.stream().map(r -> NumUtil.nz(r.getTotalCost())).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new StockSummaryVO(skuIds.size(), NumUtil.qty(totalQty), totalCost.setScale(2, RoundingMode.HALF_UP), warningCount);
    }

    public PageResult<StockLogVO> listLogs(Long storeId, Long warehouseId, Long skuId, String keyword, String bizType,
                                           java.time.LocalDate startDate, java.time.LocalDate endDate, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = allowedStores(storeId);
        if (allowed.isEmpty()) return PageResult.of(List.of(), 0, pq.safePage(), pq.safePageSize());
        LambdaQueryWrapper<InvStockLog> qw = new LambdaQueryWrapper<InvStockLog>()
                .eq(InvStockLog::getTenantId, tenantId)
                .in(InvStockLog::getStoreId, allowed)
                .eq(warehouseId != null, InvStockLog::getWarehouseId, warehouseId)
                .eq(skuId != null, InvStockLog::getSkuId, skuId)
                .eq(bizType != null && !bizType.isBlank(), InvStockLog::getBizType, bizType)
                .ge(startDate != null, InvStockLog::getCreatedAt, startDate == null ? null : startDate.atStartOfDay())
                .lt(endDate != null, InvStockLog::getCreatedAt, endDate == null ? null : endDate.plusDays(1).atStartOfDay())
                .orderByDesc(InvStockLog::getId);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            List<Long> skuIds = matchSkuIds(tenantId, kw);
            qw.and(w -> {
                w.like(InvStockLog::getOrderNo, kw);
                if (!skuIds.isEmpty()) w.or().in(InvStockLog::getSkuId, skuIds);
            });
        }
        Page<InvStockLog> p = stockLogMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        List<InvStockLog> rows = p.getRecords();
        if (rows.isEmpty()) return PageResult.of(List.of(), p.getTotal(), p.getCurrent(), p.getSize());
        Set<Long> skuIds = rows.stream().map(InvStockLog::getSkuId).collect(Collectors.toSet());
        Map<Long, ProdSku> skuMap = skuMapper.selectBatchIds(skuIds).stream().collect(Collectors.toMap(ProdSku::getId, k -> k));
        Map<Long, OrgStore> storeMap = storeMapper.selectBatchIds(rows.stream().map(InvStockLog::getStoreId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(OrgStore::getId, s -> s));
        Map<Long, OrgWarehouse> whMap = warehouseMapper.selectBatchIds(rows.stream().map(InvStockLog::getWarehouseId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(OrgWarehouse::getId, w -> w));
        List<StockLogVO> items = rows.stream().map(l -> {
            ProdSku sku = skuMap.get(l.getSkuId());
            OrgStore st = storeMap.get(l.getStoreId());
            OrgWarehouse wh = whMap.get(l.getWarehouseId());
            return new StockLogVO(l.getId(), l.getStoreId(), st == null ? null : st.getName(), l.getWarehouseId(),
                    wh == null ? null : wh.getName(), l.getSkuId(), sku == null ? null : sku.getCode(), sku == null ? null : sku.getName(),
                    l.getBizType(), BIZ_TYPE_LABELS.getOrDefault(l.getBizType(), l.getBizType()), l.getOrderNo(), l.getQtyBefore(),
                    l.getChangeQty(), l.getQtyAfter(), l.getUnitCost(), l.getAmount(), l.getOperatorName(), l.getRemark(), l.getCreatedAt());
        }).toList();
        return PageResult.of(items, p.getTotal(), p.getCurrent(), p.getSize());
    }

    // ==================== 预警规则 ====================

    public List<RuleVO> listRules(Long storeId, String keyword) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = allowedStores(storeId);
        if (allowed.isEmpty()) return List.of();
        List<InvStockRule> rules = ruleMapper.selectList(new LambdaQueryWrapper<InvStockRule>()
                .eq(InvStockRule::getTenantId, tenantId).in(InvStockRule::getStoreId, allowed).eq(storeId != null, InvStockRule::getStoreId, storeId)
                .orderByDesc(InvStockRule::getId));
        return enrichRules(tenantId, rules, keyword);
    }

    private List<RuleVO> enrichRules(Long tenantId, List<InvStockRule> rules, String keyword) {
        if (rules.isEmpty()) return List.of();
        Map<Long, ProdSku> skuMap = skuMapper.selectBatchIds(rules.stream().map(InvStockRule::getSkuId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(ProdSku::getId, k -> k));
        Map<Long, OrgStore> storeMap = storeMapper.selectBatchIds(rules.stream().map(InvStockRule::getStoreId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(OrgStore::getId, s -> s));
        String kw = keyword == null ? null : keyword.trim().toLowerCase();
        List<RuleVO> out = new ArrayList<>();
        for (InvStockRule r : rules) {
            ProdSku sku = skuMap.get(r.getSkuId());
            OrgStore st = storeMap.get(r.getStoreId());
            if (kw != null && !kw.isEmpty()) {
                String hay = ((sku == null ? "" : sku.getName() + " " + sku.getCode()) + " " + (st == null ? "" : st.getName())).toLowerCase();
                if (!hay.contains(kw)) continue;
            }
            BigDecimal cur = NumUtil.nz(stockMapper.sumQtyByStoreSku(tenantId, r.getStoreId(), r.getSkuId()));
            out.add(new RuleVO(r.getId(), r.getStoreId(), st == null ? null : st.getName(), r.getSkuId(),
                    sku == null ? null : sku.getCode(), sku == null ? null : sku.getName(), sku == null ? null : sku.getUnit(),
                    r.getMinQty(), r.getMaxQty(), r.getIsActive(), cur));
        }
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public RuleVO saveRule(Long id, RuleReq req) {
        Long tenantId = AuthContext.requireTenantId();
        storeScope.requireStore(req.storeId());
        ProdSku sku = skuMapper.selectById(req.skuId());
        if (sku == null) throw BizException.badRequest("SKU 不存在");
        if (req.maxQty() != null && req.maxQty().compareTo(req.minQty()) < 0) throw BizException.badRequest("最高库存不能小于最低库存");
        Long dup = ruleMapper.selectCount(new LambdaQueryWrapper<InvStockRule>().eq(InvStockRule::getTenantId, tenantId)
                .eq(InvStockRule::getStoreId, req.storeId()).eq(InvStockRule::getSkuId, req.skuId()).ne(id != null, InvStockRule::getId, id));
        if (dup > 0) throw BizException.conflict("该门店的此 SKU 已存在预警规则");
        InvStockRule rule = id == null ? new InvStockRule() : ruleMapper.selectById(id);
        if (rule == null || (id != null && !tenantId.equals(rule.getTenantId()))) throw BizException.notFound("预警规则不存在");
        rule.setTenantId(tenantId);
        rule.setStoreId(req.storeId());
        rule.setSkuId(req.skuId());
        rule.setMinQty(req.minQty());
        rule.setMaxQty(req.maxQty());
        rule.setIsActive(req.isActive() == null ? Boolean.TRUE : req.isActive());
        if (id == null) ruleMapper.insert(rule); else ruleMapper.updateById(rule);
        return enrichRules(tenantId, List.of(rule), null).stream().findFirst().orElse(null);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRule(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        InvStockRule rule = ruleMapper.selectById(id);
        if (rule == null || !tenantId.equals(rule.getTenantId())) throw BizException.notFound("预警规则不存在");
        storeScope.requireStore(rule.getStoreId());
        ruleMapper.deleteById(id);
    }

    /** 库存预警列表：低库存/高库存（按门店 + SKU 维度的跨仓库合计对比阈值） */
    public List<WarningVO> listWarnings(Long storeId, String keyword) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = allowedStores(storeId);
        if (allowed.isEmpty()) return List.of();
        List<InvStockRule> rules = ruleMapper.selectList(new LambdaQueryWrapper<InvStockRule>()
                .eq(InvStockRule::getTenantId, tenantId).in(InvStockRule::getStoreId, allowed)
                .eq(InvStockRule::getIsActive, true).eq(storeId != null, InvStockRule::getStoreId, storeId));
        if (rules.isEmpty()) return List.of();
        Map<Long, ProdSku> skuMap = skuMapper.selectBatchIds(rules.stream().map(InvStockRule::getSkuId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(ProdSku::getId, k -> k));
        Map<Long, OrgStore> storeMap = storeMapper.selectBatchIds(rules.stream().map(InvStockRule::getStoreId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(OrgStore::getId, s -> s));
        String kw = keyword == null ? null : keyword.trim().toLowerCase();
        List<WarningVO> out = new ArrayList<>();
        for (InvStockRule r : rules) {
            ProdSku sku = skuMap.get(r.getSkuId());
            OrgStore st = storeMap.get(r.getStoreId());
            if (sku == null || st == null) continue;
            if (kw != null && !kw.isEmpty() && !(sku.getName() + " " + sku.getCode() + " " + st.getName()).toLowerCase().contains(kw)) continue;
            BigDecimal qty = NumUtil.nz(stockMapper.sumQtyByStoreSku(tenantId, r.getStoreId(), r.getSkuId()));
            InvStock any = stockMapper.selectOne(new LambdaQueryWrapper<InvStock>().eq(InvStock::getTenantId, tenantId)
                    .eq(InvStock::getStoreId, r.getStoreId()).eq(InvStock::getSkuId, r.getSkuId()).orderByDesc(InvStock::getQty).last("limit 1"));
            BigDecimal avg = any == null ? BigDecimal.ZERO : NumUtil.nz(any.getAvgCost());
            String type = null;
            if (r.getMinQty() != null && qty.compareTo(r.getMinQty()) <= 0) type = "low";
            else if (r.getMaxQty() != null && qty.compareTo(r.getMaxQty()) >= 0) type = "over";
            if (type != null) {
                out.add(new WarningVO(r.getId(), r.getStoreId(), st.getName(), r.getSkuId(), sku.getCode(), sku.getName(), sku.getUnit(),
                        qty, r.getMinQty(), r.getMaxQty(), avg, NumUtil.money(qty.multiply(avg)), type));
            }
        }
        out.sort(Comparator.comparing(WarningVO::qty));
        return out.size() > 500 ? out.subList(0, 500) : out;
    }

    // ==================== 辅助 ====================

    public List<Long> allowedStores(Long storeId) {
        List<Long> accessible = storeScope.accessibleStoreIds();
        if (storeId != null) {
            storeScope.requireStore(storeId);
            return List.of(storeId);
        }
        return accessible;
    }

    public List<Long> matchSkuIds(Long tenantId, String keyword) {
        String kw = keyword.trim();
        List<Long> ids = skuMapper.selectList(new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, tenantId)
                        .and(w -> w.like(ProdSku::getCode, kw).or().like(ProdSku::getName, kw).or().like(ProdSku::getPrimaryBarcode, kw)))
                .stream().map(ProdSku::getId).toList();
        if (ids.isEmpty()) {
            List<Long> spuIds = spuMapper.selectList(new LambdaQueryWrapper<ProdSpu>().eq(ProdSpu::getTenantId, tenantId).like(ProdSpu::getName, kw))
                    .stream().map(ProdSpu::getId).toList();
            if (!spuIds.isEmpty()) {
                ids = skuMapper.selectList(new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, tenantId).in(ProdSku::getSpuId, spuIds))
                        .stream().map(ProdSku::getId).toList();
            }
        }
        return ids;
    }

    public String specsText(String specsJson) {
        List<Object> list = JsonUtil.toList(specsJson);
        List<String> parts = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) parts.add(m.get("name") + ":" + m.get("value"));
        }
        return String.join(" / ", parts);
    }
}
