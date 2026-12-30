package com.storepilot.modules.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.common.security.StoreScopeService;
import com.storepilot.common.util.JsonUtil;
import com.storepilot.common.util.NumUtil;
import com.storepilot.common.util.OrderNoGenerator;
import com.storepilot.modules.ai.dto.AiDtos.*;
import com.storepilot.modules.ai.entity.AiRecommendation;
import com.storepilot.modules.ai.mapper.AiRecommendationMapper;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.entity.OrgWarehouse;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.org.mapper.OrgWarehouseMapper;
import com.storepilot.modules.product.entity.ProdSku;
import com.storepilot.modules.product.mapper.ProdSkuMapper;
import com.storepilot.modules.purchase.dto.PurchaseDtos.OrderItemReq;
import com.storepilot.modules.purchase.dto.PurchaseDtos.OrderReq;
import com.storepilot.modules.purchase.entity.PurSupplier;
import com.storepilot.modules.purchase.mapper.PurSupplierMapper;
import com.storepilot.modules.purchase.service.PurchaseService;
import com.storepilot.modules.tenant.service.TenantConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * AI 经营分析：补货建议与滞销识别。
 * 所有结论都来自可解释的统计规则（销量、库存、提前期、安全库存、季节系数），不会自动创建采购单，
 * 必须由用户确认后才生成 source=ai_replenish 的采购草稿。
 */
@Service
@RequiredArgsConstructor
public class AiAnalysisService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final int SALES_WINDOW = 30;
    private static final int SLOW_DAYS_OF_SUPPLY = 90;

    private final AiRecommendationMapper recoMapper;
    private final ProdSkuMapper skuMapper;
    private final OrgStoreMapper storeMapper;
    private final OrgWarehouseMapper warehouseMapper;
    private final PurSupplierMapper supplierMapper;
    private final TenantConfigService configService;
    private final StoreScopeService storeScope;
    private final PurchaseService purchaseService;
    private final NamedParameterJdbcTemplate jdbc;

    // ==================== 生成建议 ====================

    @Transactional(rollbackFor = Exception.class)
    public GenerateResult generate(Long storeId) {
        Long tenantId = AuthContext.requireTenantId();
        Long sid = storeScope.requireStore(storeId);
        OrgStore store = storeMapper.selectById(sid);
        if (store == null || !tenantId.equals(store.getTenantId()) || store.getDeletedAt() != null) {
            throw BizException.badRequest("门店不存在");
        }
        int lead = configService.getInt(tenantId, TenantConfigService.AI_LEAD_DAYS, 7);
        int review = configService.getInt(tenantId, TenantConfigService.AI_REVIEW_DAYS, 3);
        int safety = configService.getInt(tenantId, TenantConfigService.AI_SAFETY_DAYS, 3);
        BigDecimal season = configService.getDecimal(tenantId, TenantConfigService.AI_SEASON_FACTOR, BigDecimal.ONE);
        if (season.compareTo(ZERO) <= 0) season = BigDecimal.ONE;
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(SALES_WINDOW - 1L);

        List<ProdSku> skus = skuMapper.selectList(new LambdaQueryWrapper<ProdSku>()
                .eq(ProdSku::getTenantId, tenantId).eq(ProdSku::getStatus, "active").isNull(ProdSku::getDeletedAt));
        String batchNo = OrderNoGenerator.next("AI");

        // 旧批次待处理建议标记为已过期
        recoMapper.update(null, new LambdaUpdateWrapper<AiRecommendation>()
                .eq(AiRecommendation::getTenantId, tenantId).eq(AiRecommendation::getStoreId, sid)
                .eq(AiRecommendation::getStatus, "pending").set(AiRecommendation::getStatus, "superseded"));

        Map<String, Object> params = new MapSqlParameterSource()
                .addValue("tid", tenantId).addValue("sid", sid).addValue("start", start).addValue("today", today).getValues();
        MapSqlParameterSource p = new MapSqlParameterSource(params);

        Map<Long, BigDecimal> stockQty = new HashMap<>();
        Map<Long, BigDecimal> stockAmt = new HashMap<>();
        jdbc.query("SELECT sku_id, COALESCE(SUM(qty),0) qty, COALESCE(SUM(qty * avg_cost),0) amt FROM inv_stock "
                + "WHERE tenant_id = :tid AND store_id = :sid GROUP BY sku_id", p, rs -> {
            long skuId = rs.getLong("sku_id");
            stockQty.put(skuId, NumUtil.nz(rs.getBigDecimal("qty")));
            stockAmt.put(skuId, NumUtil.money(rs.getBigDecimal("amt")));
        });
        Map<Long, BigDecimal> sales30 = new HashMap<>();
        Map<Long, Integer> activeDays = new HashMap<>();
        jdbc.query("SELECT i.sku_id, COALESCE(SUM(i.qty - i.refunded_qty),0) qty, "
                + "COUNT(DISTINCT CASE WHEN i.qty - i.refunded_qty > 0 THEN o.biz_date END) active_days "
                + "FROM sale_order_item i JOIN sale_order o ON o.id = i.order_id AND o.tenant_id = i.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id = :sid AND o.biz_date BETWEEN :start AND :today "
                + "GROUP BY i.sku_id", p, rs -> {
            long skuId = rs.getLong("sku_id");
            sales30.put(skuId, NumUtil.nz(rs.getBigDecimal("qty")));
            activeDays.put(skuId, rs.getInt("active_days"));
        });

        List<AiRecommendation> list = new ArrayList<>();
        int replenishCount = 0, slowCount = 0;
        BigDecimal window = BigDecimal.valueOf(SALES_WINDOW);
        for (ProdSku sku : skus) {
            BigDecimal qty = stockQty.getOrDefault(sku.getId(), ZERO);
            BigDecimal amt = stockAmt.getOrDefault(sku.getId(), ZERO.setScale(2));
            BigDecimal s30 = sales30.getOrDefault(sku.getId(), ZERO);
            int dataDays = activeDays.getOrDefault(sku.getId(), 0);
            BigDecimal avg = s30.divide(window, 4, RoundingMode.HALF_UP);

            // 补货建议
            if (avg.compareTo(ZERO) > 0) {
                BigDecimal reorderPoint = avg.multiply(season).multiply(BigDecimal.valueOf(lead + safety));
                BigDecimal target = avg.multiply(season).multiply(BigDecimal.valueOf(lead + review + safety));
                if (qty.compareTo(reorderPoint) <= 0) {
                    BigDecimal suggest = target.subtract(qty);
                    if (suggest.compareTo(ZERO) > 0) {
                        suggest = Boolean.TRUE.equals(sku.getIsWeighed())
                                ? suggest.setScale(3, RoundingMode.CEILING)
                                : suggest.setScale(0, RoundingMode.CEILING);
                    }
                    if (suggest.compareTo(ZERO) > 0) {
                        BigDecimal daysOfSupply = qty.divide(avg, 1, RoundingMode.HALF_UP);
                        AiRecommendation r = new AiRecommendation();
                        r.setTenantId(tenantId);
                        r.setStoreId(sid);
                        r.setSkuId(sku.getId());
                        r.setType("replenish");
                        r.setTitle("补货建议：" + sku.getName());
                        r.setSuggestQty(NumUtil.qty(suggest));
                        r.setCurrentQty(NumUtil.qty(qty));
                        r.setAvgDailySales(avg.setScale(3, RoundingMode.HALF_UP));
                        r.setDaysOfSupply(daysOfSupply);
                        r.setStockAmount(amt);
                        r.setReason("近" + SALES_WINDOW + "天日均销量 " + avg.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
                                + " 件，当前库存 " + qty.stripTrailingZeros().toPlainString() + " 件（约可售 "
                                + daysOfSupply.stripTrailingZeros().toPlainString() + " 天），已低于补货点 "
                                + reorderPoint.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + " 件。按提前期 "
                                + lead + " 天、安全库存 " + safety + " 天、补货周期 " + review + " 天、季节系数 "
                                + season.stripTrailingZeros().toPlainString() + " 测算，目标库存 "
                                + target.setScale(0, RoundingMode.CEILING).toPlainString() + " 件，建议补货 "
                                + suggest.stripTrailingZeros().toPlainString() + " 件。");
                        BigDecimal conf = BigDecimal.valueOf(0.60 + 0.30 * Math.min(1.0, dataDays / 20.0)).setScale(2, RoundingMode.HALF_UP);
                        r.setConfidence(conf);
                        r.setScore(NumUtil.money(avg.multiply(suggest)));
                        Map<String, Object> meta = new LinkedHashMap<>();
                        meta.put("leadDays", lead);
                        meta.put("safetyDays", safety);
                        meta.put("reviewDays", review);
                        meta.put("seasonFactor", season);
                        meta.put("reorderPoint", reorderPoint.setScale(2, RoundingMode.HALF_UP));
                        meta.put("targetQty", target.setScale(3, RoundingMode.HALF_UP));
                        meta.put("sales30", s30);
                        meta.put("activeDays", dataDays);
                        meta.put("defaultSupplierId", sku.getDefaultSupplierId());
                        meta.put("purchasePrice", sku.getPurchasePrice());
                        r.setMeta(JsonUtil.toJson(meta));
                        r.setStatus("pending");
                        r.setBatchNo(batchNo);
                        list.add(r);
                        replenishCount++;
                    }
                }
            }

            // 滞销预警
            if (qty.compareTo(ZERO) > 0) {
                BigDecimal daysOfSupply = avg.compareTo(ZERO) > 0 ? qty.divide(avg, 1, RoundingMode.HALF_UP) : null;
                boolean noSales = s30.compareTo(ZERO) <= 0;
                boolean slowTurnover = daysOfSupply != null && daysOfSupply.compareTo(BigDecimal.valueOf(SLOW_DAYS_OF_SUPPLY)) > 0;
                if (noSales || slowTurnover) {
                    AiRecommendation r = new AiRecommendation();
                    r.setTenantId(tenantId);
                    r.setStoreId(sid);
                    r.setSkuId(sku.getId());
                    r.setType("slow_moving");
                    r.setTitle("滞销预警：" + sku.getName());
                    r.setSuggestQty(NumUtil.qty(ZERO));
                    r.setCurrentQty(NumUtil.qty(qty));
                    r.setAvgDailySales(avg.setScale(3, RoundingMode.HALF_UP));
                    r.setDaysOfSupply(daysOfSupply);
                    r.setStockAmount(amt);
                    String reason;
                    if (noSales) {
                        reason = "近" + SALES_WINDOW + "天无销售，当前库存 " + qty.stripTrailingZeros().toPlainString()
                                + " 件，占用资金 " + amt.toPlainString() + " 元，建议通过促销、组合销售或调拨消化库存。";
                    } else {
                        reason = "近" + SALES_WINDOW + "天销量 " + s30.stripTrailingZeros().toPlainString() + " 件，日均 "
                                + avg.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + " 件，当前库存 "
                                + qty.stripTrailingZeros().toPlainString() + " 件，预计可售 " + daysOfSupply.stripTrailingZeros().toPlainString()
                                + " 天（超过 " + SLOW_DAYS_OF_SUPPLY + " 天），占用资金 " + amt.toPlainString() + " 元，建议控制补货并加强促销。";
                    }
                    r.setReason(reason);
                    r.setConfidence(new BigDecimal("0.75"));
                    r.setScore(amt);
                    Map<String, Object> meta = new LinkedHashMap<>();
                    meta.put("sales30", s30);
                    meta.put("activeDays", dataDays);
                    meta.put("daysOfSupply", daysOfSupply);
                    meta.put("thresholdDays", SLOW_DAYS_OF_SUPPLY);
                    r.setMeta(JsonUtil.toJson(meta));
                    r.setStatus("pending");
                    r.setBatchNo(batchNo);
                    list.add(r);
                    slowCount++;
                }
            }
        }

        list.sort(Comparator.comparing((AiRecommendation r) -> r.getType().equals("replenish") ? 0 : 1)
                .thenComparing(AiRecommendation::getScore, Comparator.reverseOrder()));
        for (AiRecommendation r : list) recoMapper.insert(r);
        return new GenerateResult(replenishCount, slowCount, batchNo, LocalDateTime.now());
    }

    // ==================== 查询 ====================

    public PageResult<RecoVO> list(Long storeId, String type, String status, String keyword, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<AiRecommendation> w = new LambdaQueryWrapper<>();
        w.eq(AiRecommendation::getTenantId, tenantId);
        if (storeId != null) {
            w.eq(AiRecommendation::getStoreId, storeScope.requireStore(storeId));
        } else {
            List<Long> ids = storeScope.accessibleStoreIds();
            if (ids.isEmpty()) return new PageResult<>(List.of(), 0, pq.safePage(), pq.safePageSize());
            w.in(AiRecommendation::getStoreId, ids);
        }
        if (type != null && !type.isBlank()) w.eq(AiRecommendation::getType, type);
        if (status != null && !status.isBlank()) w.eq(AiRecommendation::getStatus, status);
        if (keyword != null && !keyword.isBlank()) w.like(AiRecommendation::getTitle, keyword.trim());
        w.orderByDesc(AiRecommendation::getScore).orderByDesc(AiRecommendation::getId);
        Page<AiRecommendation> page = recoMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), w);
        return new PageResult<>(toVOs(page.getRecords()), page.getTotal(), page.getCurrent(), page.getSize());
    }

    public RecoVO get(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        AiRecommendation r = requireReco(tenantId, id);
        return toVOs(List.of(r)).get(0);
    }

    private List<RecoVO> toVOs(List<AiRecommendation> list) {
        if (list.isEmpty()) return List.of();
        Set<Long> storeIds = list.stream().map(AiRecommendation::getStoreId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> skuIds = list.stream().map(AiRecommendation::getSkuId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> storeNames = storeIds.isEmpty() ? Map.of() : storeMapper.selectBatchIds(storeIds).stream()
                .collect(Collectors.toMap(OrgStore::getId, OrgStore::getName));
        Map<Long, ProdSku> skus = skuIds.isEmpty() ? Map.of() : skuMapper.selectBatchIds(skuIds).stream()
                .collect(Collectors.toMap(ProdSku::getId, s -> s));
        return list.stream().map(r -> {
            ProdSku sku = skus.get(r.getSkuId());
            return new RecoVO(r.getId(), r.getStoreId(), storeNames.get(r.getStoreId()), r.getSkuId(),
                    sku == null ? null : sku.getCode(), sku == null ? null : sku.getName(), r.getType(), r.getTitle(),
                    r.getSuggestQty(), r.getCurrentQty(), r.getAvgDailySales(), r.getDaysOfSupply(), r.getStockAmount(),
                    r.getReason(), r.getConfidence(), r.getScore(), r.getStatus(), JsonUtil.toMap(r.getMeta()),
                    r.getBatchNo(), r.getCreatedAt());
        }).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void dismiss(Long id, String reason) {
        Long tenantId = AuthContext.requireTenantId();
        AiRecommendation r = requireReco(tenantId, id);
        if (!storeScope.canAccessStore(r.getStoreId())) throw BizException.forbidden("无权操作该门店建议");
        if (!"pending".equals(r.getStatus())) throw BizException.conflict("该建议已处理，无法忽略");
        Map<String, Object> meta = new LinkedHashMap<>(JsonUtil.toMap(r.getMeta()));
        if (reason != null && !reason.isBlank()) meta.put("dismissReason", reason.trim());
        int updated = recoMapper.update(null, new LambdaUpdateWrapper<AiRecommendation>()
                .eq(AiRecommendation::getId, id).eq(AiRecommendation::getTenantId, tenantId)
                .eq(AiRecommendation::getStatus, "pending")
                .set(AiRecommendation::getStatus, "dismissed")
                .set(AiRecommendation::getMeta, JsonUtil.toJson(meta)));
        if (updated != 1) throw BizException.conflict("该建议已处理，无法忽略");
    }

    @Transactional(rollbackFor = Exception.class)
    public AcceptResultVO accept(AcceptReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        AiRecommendation r = requireReco(tenantId, req.recoId());
        if (!storeScope.canAccessStore(r.getStoreId())) throw BizException.forbidden("无权操作该门店建议");
        if (!"pending".equals(r.getStatus())) throw BizException.conflict("该建议已处理，无法重复采纳");
        if (!"replenish".equals(r.getType())) throw BizException.business("滞销预警建议不支持生成采购单，请忽略或用于促销决策");
        ProdSku sku = skuMapper.selectById(r.getSkuId());
        if (sku == null || !tenantId.equals(sku.getTenantId())) throw BizException.notFound("商品不存在");
        Map<String, Object> meta = JsonUtil.toMap(r.getMeta());

        BigDecimal qty = req.qty() != null ? NumUtil.qty(req.qty()) : NumUtil.qty(r.getSuggestQty());
        if (qty.compareTo(ZERO) <= 0) throw BizException.badRequest("采购数量必须大于 0");

        Long supplierId = req.supplierId();
        if (supplierId == null && meta.get("defaultSupplierId") != null) {
            supplierId = Long.valueOf(String.valueOf(meta.get("defaultSupplierId")));
        }
        PurSupplier supplier = null;
        if (supplierId != null) {
            supplier = supplierMapper.selectById(supplierId);
            if (supplier == null || !tenantId.equals(supplier.getTenantId()) || !"active".equals(supplier.getStatus())) {
                supplier = null;
            }
        }
        if (supplier == null) {
            supplier = supplierMapper.selectOne(new LambdaQueryWrapper<PurSupplier>()
                    .eq(PurSupplier::getTenantId, tenantId).eq(PurSupplier::getStatus, "active")
                    .orderByAsc(PurSupplier::getId).last("LIMIT 1"));
        }
        if (supplier == null) throw BizException.business("尚未维护可用供应商，请先在供应商管理中新增供应商");

        Long warehouseId = req.warehouseId();
        if (warehouseId == null) {
            OrgWarehouse wh = warehouseMapper.selectOne(new LambdaQueryWrapper<OrgWarehouse>()
                    .eq(OrgWarehouse::getTenantId, tenantId).eq(OrgWarehouse::getStoreId, r.getStoreId())
                    .eq(OrgWarehouse::getType, "store").eq(OrgWarehouse::getStatus, "active")
                    .isNull(OrgWarehouse::getDeletedAt).orderByAsc(OrgWarehouse::getId).last("LIMIT 1"));
            if (wh == null) throw BizException.business("门店尚未配置门店仓库");
            warehouseId = wh.getId();
        }

        BigDecimal unitCost = req.unitCost() != null ? NumUtil.cost(req.unitCost()) : NumUtil.cost(sku.getPurchasePrice());
        String remark = req.remark() != null && !req.remark().isBlank() ? req.remark().trim()
                : "AI 补货建议采纳生成（建议批次 " + r.getBatchNo() + "）";
        var detail = purchaseService.createOrder(new OrderReq(warehouseId, supplier.getId(), remark,
                List.of(new OrderItemReq(sku.getId(), qty, unitCost, r.getReason()))), "ai_replenish");

        Map<String, Object> newMeta = new LinkedHashMap<>(meta);
        newMeta.put("acceptedOrderId", detail.header().id());
        newMeta.put("acceptedOrderNo", detail.header().orderNo());
        newMeta.put("acceptedQty", qty);
        newMeta.put("acceptedBy", user.getName());
        newMeta.put("acceptedAt", LocalDateTime.now().toString());
        int updated = recoMapper.update(null, new LambdaUpdateWrapper<AiRecommendation>()
                .eq(AiRecommendation::getId, r.getId()).eq(AiRecommendation::getTenantId, tenantId)
                .eq(AiRecommendation::getStatus, "pending")
                .set(AiRecommendation::getStatus, "accepted")
                .set(AiRecommendation::getMeta, JsonUtil.toJson(newMeta)));
        if (updated != 1) throw BizException.conflict("该建议已被处理，请刷新后重试");
        return new AcceptResultVO(r.getId(), detail.header().id(), detail.header().orderNo(), "draft");
    }

    private AiRecommendation requireReco(Long tenantId, Long id) {
        AiRecommendation r = recoMapper.selectById(id);
        if (r == null || !tenantId.equals(r.getTenantId())) throw BizException.notFound("建议不存在");
        return r;
    }
}
