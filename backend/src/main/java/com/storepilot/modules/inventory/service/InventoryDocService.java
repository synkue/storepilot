package com.storepilot.modules.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.common.security.StoreScopeService;
import com.storepilot.common.util.NumUtil;
import com.storepilot.common.util.OrderNoGenerator;
import com.storepilot.modules.inventory.dto.InventoryDtos.*;
import com.storepilot.modules.inventory.entity.*;
import com.storepilot.modules.inventory.mapper.*;
import com.storepilot.modules.notification.service.NotificationService;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.entity.OrgWarehouse;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.org.mapper.OrgWarehouseMapper;
import com.storepilot.modules.product.entity.ProdSku;
import com.storepilot.modules.product.entity.ProdSpu;
import com.storepilot.modules.product.mapper.ProdSkuMapper;
import com.storepilot.modules.product.mapper.ProdSpuMapper;
import com.storepilot.modules.system.entity.SysUser;
import com.storepilot.modules.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 库存单据：盘点、调拨、报损/报溢。所有状态流转使用「带前置状态条件的更新」防并发重复处理。
 */
@Service
@RequiredArgsConstructor
public class InventoryDocService {

    private final InvStocktakeMapper stocktakeMapper;
    private final InvStocktakeItemMapper stocktakeItemMapper;
    private final InvTransferMapper transferMapper;
    private final InvTransferItemMapper transferItemMapper;
    private final InvAdjustmentMapper adjustmentMapper;
    private final InvAdjustmentItemMapper adjustmentItemMapper;
    private final InvStockMapper stockMapper;
    private final OrgWarehouseMapper warehouseMapper;
    private final OrgStoreMapper storeMapper;
    private final ProdSkuMapper skuMapper;
    private final ProdSpuMapper spuMapper;
    private final StockService stockService;
    private final StoreScopeService storeScope;
    private final NotificationService notificationService;
    private final SysUserMapper userMapper;

    // ==================== 盘点 ====================

    @Transactional(rollbackFor = Exception.class)
    public StocktakeDetailVO createStocktake(StocktakeCreateReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        OrgWarehouse wh = requireWarehouse(tenantId, req.warehouseId());
        List<ProdSku> skus;
        if (req.skuIds() != null && !req.skuIds().isEmpty()) {
            Set<Long> ids = new LinkedHashSet<>(req.skuIds());
            skus = skuMapper.selectBatchIds(ids).stream().filter(k -> tenantId.equals(k.getTenantId())).toList();
            if (skus.size() != ids.size()) throw BizException.badRequest("包含无效的 SKU");
        } else {
            List<Long> activeSpuIds = spuMapper.selectList(new LambdaQueryWrapper<ProdSpu>().eq(ProdSpu::getTenantId, tenantId)
                    .eq(ProdSpu::getStatus, "active")).stream().map(ProdSpu::getId).toList();
            Map<Long, ProdSku> map = new LinkedHashMap<>();
            if (!activeSpuIds.isEmpty()) {
                for (ProdSku k : skuMapper.selectList(new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, tenantId)
                        .eq(ProdSku::getStatus, "active").in(ProdSku::getSpuId, activeSpuIds).orderByAsc(ProdSku::getId))) {
                    map.put(k.getId(), k);
                }
            }
            // 有库存的 SKU（即使已停用）也必须纳入盘点
            for (InvStock s : stockMapper.selectList(new LambdaQueryWrapper<InvStock>().eq(InvStock::getTenantId, tenantId)
                    .eq(InvStock::getWarehouseId, wh.getId()).ne(InvStock::getQty, BigDecimal.ZERO))) {
                if (!map.containsKey(s.getSkuId())) {
                    ProdSku k = skuMapper.selectById(s.getSkuId());
                    if (k != null) map.put(k.getId(), k);
                }
            }
            skus = new ArrayList<>(map.values());
        }
        if (skus.isEmpty()) throw BizException.business("当前没有可盘点的商品");

        InvStocktake st = new InvStocktake();
        st.setTenantId(tenantId);
        st.setStoreId(wh.getStoreId());
        st.setWarehouseId(wh.getId());
        st.setStocktakeNo(OrderNoGenerator.next("ST"));
        st.setName(req.name().trim());
        st.setStatus("counting");
        st.setRemark(req.remark());
        st.setCreatedBy(user.getUserId());
        st.setCreatedByName(user.getName());
        stocktakeMapper.insert(st);

        Map<Long, InvStock> stockMap = stockMapper.selectList(new LambdaQueryWrapper<InvStock>()
                        .eq(InvStock::getTenantId, tenantId).eq(InvStock::getWarehouseId, wh.getId())).stream()
                .collect(Collectors.toMap(InvStock::getSkuId, s -> s, (a, b) -> a));
        for (ProdSku k : skus) {
            InvStock stock = stockMap.get(k.getId());
            InvStocktakeItem item = new InvStocktakeItem();
            item.setTenantId(tenantId);
            item.setStocktakeId(st.getId());
            item.setSkuId(k.getId());
            item.setSkuCode(k.getCode());
            item.setSkuName(k.getName());
            item.setUnit(k.getUnit());
            item.setSystemQty(stock == null ? BigDecimal.ZERO : NumUtil.nz(stock.getQty()));
            item.setActualQty(null);
            item.setDiffQty(BigDecimal.ZERO);
            item.setAvgCost(stock == null ? BigDecimal.ZERO : NumUtil.nz(stock.getAvgCost()));
            item.setDiffAmount(BigDecimal.ZERO);
            stocktakeItemMapper.insert(item);
        }
        return stocktakeDetail(st.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public StocktakeItemVO addStocktakeItem(Long stocktakeId, Long skuId) {
        Long tenantId = AuthContext.requireTenantId();
        InvStocktake st = requireStocktake(stocktakeId);
        if (!"counting".equals(st.getStatus())) throw BizException.business("仅盘点中的任务可以添加商品");
        ProdSku k = skuMapper.selectById(skuId);
        if (k == null || !tenantId.equals(k.getTenantId())) throw BizException.badRequest("SKU 不存在");
        if (stocktakeItemMapper.selectCount(new LambdaQueryWrapper<InvStocktakeItem>()
                .eq(InvStocktakeItem::getTenantId, tenantId).eq(InvStocktakeItem::getStocktakeId, stocktakeId).eq(InvStocktakeItem::getSkuId, skuId)) > 0) {
            throw BizException.conflict("该商品已在盘点明细中");
        }
        InvStock stock = stockMapper.selectOne(new LambdaQueryWrapper<InvStock>().eq(InvStock::getTenantId, tenantId)
                .eq(InvStock::getWarehouseId, st.getWarehouseId()).eq(InvStock::getSkuId, skuId).last("limit 1"));
        InvStocktakeItem item = new InvStocktakeItem();
        item.setTenantId(tenantId);
        item.setStocktakeId(stocktakeId);
        item.setSkuId(k.getId());
        item.setSkuCode(k.getCode());
        item.setSkuName(k.getName());
        item.setUnit(k.getUnit());
        item.setSystemQty(stock == null ? BigDecimal.ZERO : NumUtil.nz(stock.getQty()));
        item.setDiffQty(BigDecimal.ZERO);
        item.setAvgCost(stock == null ? BigDecimal.ZERO : NumUtil.nz(stock.getAvgCost()));
        item.setDiffAmount(BigDecimal.ZERO);
        stocktakeItemMapper.insert(item);
        return toStocktakeItem(item);
    }

    public StocktakeDetailVO stocktakeDetail(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        InvStocktake st = requireStocktake(id);
        storeScope.requireStore(st.getStoreId());
        List<InvStocktakeItem> items = stocktakeItemMapper.selectList(new LambdaQueryWrapper<InvStocktakeItem>()
                .eq(InvStocktakeItem::getTenantId, tenantId).eq(InvStocktakeItem::getStocktakeId, id).orderByAsc(InvStocktakeItem::getId));
        return new StocktakeDetailVO(toStocktakeVO(st, items), items.stream().map(this::toStocktakeItem).toList(), List.of(st.getStoreId()));
    }

    public PageResult<StocktakeVO> listStocktakes(Long storeId, String status, String keyword, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = stockService.allowedStores(storeId);
        if (allowed.isEmpty()) return PageResult.of(List.of(), 0, pq.safePage(), pq.safePageSize());
        LambdaQueryWrapper<InvStocktake> qw = new LambdaQueryWrapper<InvStocktake>()
                .eq(InvStocktake::getTenantId, tenantId).in(InvStocktake::getStoreId, allowed)
                .eq(status != null && !status.isBlank(), InvStocktake::getStatus, status)
                .and(keyword != null && !keyword.isBlank(), w -> w.like(InvStocktake::getStocktakeNo, keyword.trim())
                        .or().like(InvStocktake::getName, keyword.trim()))
                .orderByDesc(InvStocktake::getId);
        Page<InvStocktake> p = stocktakeMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        List<StocktakeVO> items = p.getRecords().stream().map(st -> {
            List<InvStocktakeItem> its = stocktakeItemMapper.selectList(new LambdaQueryWrapper<InvStocktakeItem>()
                    .eq(InvStocktakeItem::getTenantId, tenantId).eq(InvStocktakeItem::getStocktakeId, st.getId()));
            return toStocktakeVO(st, its);
        }).toList();
        return PageResult.of(items, p.getTotal(), p.getCurrent(), p.getSize());
    }

    @Transactional(rollbackFor = Exception.class)
    public StocktakeDetailVO countStocktake(Long id, StocktakeCountReq req) {
        Long tenantId = AuthContext.requireTenantId();
        InvStocktake st = requireStocktake(id);
        if (!"counting".equals(st.getStatus())) throw BizException.business("仅盘点中的任务可以录入实盘数量");
        storeScope.requireStore(st.getStoreId());
        Map<Long, InvStocktakeItem> itemMap = stocktakeItemMapper.selectList(new LambdaQueryWrapper<InvStocktakeItem>()
                        .eq(InvStocktakeItem::getTenantId, tenantId).eq(InvStocktakeItem::getStocktakeId, id)).stream()
                .collect(Collectors.toMap(InvStocktakeItem::getId, i -> i));
        for (StocktakeCountItem ci : req.items()) {
            InvStocktakeItem item = itemMap.get(ci.itemId());
            if (item == null) throw BizException.badRequest("盘点明细不存在：" + ci.itemId());
            if (ci.actualQty() == null) continue;
            BigDecimal actual = ci.actualQty().setScale(3, RoundingMode.HALF_UP);
            item.setActualQty(actual);
            item.setDiffQty(actual.subtract(NumUtil.nz(item.getSystemQty())));
            item.setDiffAmount(NumUtil.money(item.getDiffQty().multiply(NumUtil.nz(item.getAvgCost()))));
            if (ci.remark() != null) item.setRemark(ci.remark());
            stocktakeItemMapper.updateById(item);
        }
        return stocktakeDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public StocktakeDetailVO submitStocktake(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        InvStocktake st = requireStocktake(id);
        storeScope.requireStore(st.getStoreId());
        if (!"counting".equals(st.getStatus())) throw BizException.business("当前状态不可提交复核");
        long counted = stocktakeItemMapper.selectCount(new LambdaQueryWrapper<InvStocktakeItem>()
                .eq(InvStocktakeItem::getTenantId, tenantId).eq(InvStocktakeItem::getStocktakeId, id).isNotNull(InvStocktakeItem::getActualQty));
        if (counted == 0) throw BizException.business("请至少录入一个商品的实盘数量后再提交");
        int rows = stocktakeMapper.update(null, new LambdaUpdateWrapper<InvStocktake>()
                .eq(InvStocktake::getId, id).eq(InvStocktake::getTenantId, tenantId).eq(InvStocktake::getStatus, "counting")
                .set(InvStocktake::getStatus, "pending_review"));
        if (rows == 0) throw BizException.conflict("盘点单状态已变更，请刷新后重试");
        Map<String, String> vars = new HashMap<>();
        vars.put("bizType", "盘点单");
        vars.put("bizNo", st.getStocktakeNo());
        vars.put("operatorName", user.getName());
        notificationService.notifyByPermission(tenantId, st.getStoreId(), "inventory:approve", "approval_pending", vars, "stocktake", id);
        return stocktakeDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public StocktakeDetailVO approveStocktake(Long id, String remark) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        InvStocktake st = requireStocktake(id);
        storeScope.requireStore(st.getStoreId());
        if (!"pending_review".equals(st.getStatus())) throw BizException.business("仅待复核的盘点单可以审批");
        int rows = stocktakeMapper.update(null, new LambdaUpdateWrapper<InvStocktake>()
                .eq(InvStocktake::getId, id).eq(InvStocktake::getTenantId, tenantId).eq(InvStocktake::getStatus, "pending_review")
                .set(InvStocktake::getStatus, "approved").set(InvStocktake::getReviewedBy, user.getUserId())
                .set(InvStocktake::getReviewedByName, user.getName()).set(InvStocktake::getReviewedAt, LocalDateTime.now())
                .set(InvStocktake::getReviewRemark, remark).set(InvStocktake::getCompletedAt, LocalDateTime.now()));
        if (rows == 0) throw BizException.conflict("盘点单状态已变更，请刷新后重试");
        OrgWarehouse wh = requireWarehouse(tenantId, st.getWarehouseId());
        List<InvStocktakeItem> items = stocktakeItemMapper.selectList(new LambdaQueryWrapper<InvStocktakeItem>()
                .eq(InvStocktakeItem::getTenantId, tenantId).eq(InvStocktakeItem::getStocktakeId, id).orderByAsc(InvStocktakeItem::getSkuId));
        for (InvStocktakeItem item : items) {
            if (item.getActualQty() == null) continue;
            ProdSku sku = skuMapper.selectById(item.getSkuId());
            if (sku == null) continue;
            BigDecimal actual = item.getActualQty().setScale(3, RoundingMode.HALF_UP);
            stockService.reconcileTo(tenantId, wh, sku, actual, st.getStocktakeNo(), user.getUserId(), user.getName(), "盘点单 " + st.getStocktakeNo());
            // 以实际调整结果回写差异
            BigDecimal diff = actual.subtract(NumUtil.nz(item.getSystemQty()));
            item.setDiffQty(diff);
            item.setDiffAmount(NumUtil.money(diff.multiply(NumUtil.nz(item.getAvgCost()))));
            stocktakeItemMapper.updateById(item);
        }
        notifyResult(tenantId, st.getStoreId(), st.getCreatedBy(), "盘点单", st.getStocktakeNo(), "审批通过", user.getName(), "stocktake", id);
        return stocktakeDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public StocktakeDetailVO rejectStocktake(Long id, String reason) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        InvStocktake st = requireStocktake(id);
        storeScope.requireStore(st.getStoreId());
        if (!"pending_review".equals(st.getStatus())) throw BizException.business("仅待复核的盘点单可以驳回");
        int rows = stocktakeMapper.update(null, new LambdaUpdateWrapper<InvStocktake>()
                .eq(InvStocktake::getId, id).eq(InvStocktake::getTenantId, tenantId).eq(InvStocktake::getStatus, "pending_review")
                .set(InvStocktake::getStatus, "rejected").set(InvStocktake::getReviewedBy, user.getUserId())
                .set(InvStocktake::getReviewedByName, user.getName()).set(InvStocktake::getReviewedAt, LocalDateTime.now())
                .set(InvStocktake::getReviewRemark, reason));
        if (rows == 0) throw BizException.conflict("盘点单状态已变更，请刷新后重试");
        notifyResult(tenantId, st.getStoreId(), st.getCreatedBy(), "盘点单", st.getStocktakeNo(), "驳回", user.getName(), "stocktake", id);
        return stocktakeDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancelStocktake(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        InvStocktake st = requireStocktake(id);
        storeScope.requireStore(st.getStoreId());
        if (!"counting".equals(st.getStatus())) throw BizException.business("仅盘点中的任务可以取消");
        int rows = stocktakeMapper.update(null, new LambdaUpdateWrapper<InvStocktake>()
                .eq(InvStocktake::getId, id).eq(InvStocktake::getTenantId, tenantId).eq(InvStocktake::getStatus, "counting")
                .set(InvStocktake::getStatus, "cancelled"));
        if (rows == 0) throw BizException.conflict("盘点单状态已变更，请刷新后重试");
    }

    // ==================== 调拨 ====================

    @Transactional(rollbackFor = Exception.class)
    public TransferDetailVO createTransfer(TransferCreateReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        if (req.fromWarehouseId().equals(req.toWarehouseId())) throw BizException.badRequest("调出仓库与调入仓库不能相同");
        OrgWarehouse from = requireWarehouse(tenantId, req.fromWarehouseId());
        OrgWarehouse to = requireWarehouse(tenantId, req.toWarehouseId());
        Map<Long, BigDecimal> merged = new LinkedHashMap<>();
        for (TransferItemReq item : req.items()) {
            BigDecimal q = item.qty().setScale(3, RoundingMode.HALF_UP);
            if (q.compareTo(BigDecimal.ZERO) <= 0) throw BizException.badRequest("调拨数量必须大于 0");
            merged.merge(item.skuId(), q, BigDecimal::add);
        }
        List<ProdSku> skus = skuMapper.selectBatchIds(merged.keySet()).stream().filter(k -> tenantId.equals(k.getTenantId())).toList();
        if (skus.size() != merged.size()) throw BizException.badRequest("包含无效的 SKU");
        InvTransfer t = new InvTransfer();
        t.setTenantId(tenantId);
        t.setTransferNo(OrderNoGenerator.next("TR"));
        t.setFromStoreId(from.getStoreId());
        t.setFromWarehouseId(from.getId());
        t.setToStoreId(to.getStoreId());
        t.setToWarehouseId(to.getId());
        t.setStatus("pending");
        t.setTotalQty(merged.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        t.setTotalAmount(BigDecimal.ZERO);
        t.setRemark(req.remark());
        t.setCreatedBy(user.getUserId());
        t.setCreatedByName(user.getName());
        transferMapper.insert(t);
        for (ProdSku k : skus) {
            InvTransferItem item = new InvTransferItem();
            item.setTenantId(tenantId);
            item.setTransferId(t.getId());
            item.setSkuId(k.getId());
            item.setSkuCode(k.getCode());
            item.setSkuName(k.getName());
            item.setUnit(k.getUnit());
            item.setQty(merged.get(k.getId()));
            item.setAvgCost(BigDecimal.ZERO);
            item.setAmount(BigDecimal.ZERO);
            transferItemMapper.insert(item);
        }
        Map<String, String> vars = new HashMap<>();
        vars.put("bizType", "调拨单");
        vars.put("bizNo", t.getTransferNo());
        vars.put("operatorName", user.getName());
        notificationService.notifyByPermission(tenantId, from.getStoreId(), "inventory:approve", "approval_pending", vars, "transfer", t.getId());
        return transferDetail(t.getId());
    }

    public PageResult<TransferVO> listTransfers(Long storeId, String status, String keyword, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = stockService.allowedStores(storeId);
        if (allowed.isEmpty()) return PageResult.of(List.of(), 0, pq.safePage(), pq.safePageSize());
        LambdaQueryWrapper<InvTransfer> qw = new LambdaQueryWrapper<InvTransfer>()
                .eq(InvTransfer::getTenantId, tenantId)
                .and(w -> {
                    if (storeId != null) {
                        w.eq(InvTransfer::getFromStoreId, storeId).or().eq(InvTransfer::getToStoreId, storeId);
                    } else {
                        w.in(InvTransfer::getFromStoreId, allowed).or().in(InvTransfer::getToStoreId, allowed);
                    }
                })
                .eq(status != null && !status.isBlank(), InvTransfer::getStatus, status)
                .like(keyword != null && !keyword.isBlank(), InvTransfer::getTransferNo, keyword)
                .orderByDesc(InvTransfer::getId);
        Page<InvTransfer> p = transferMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        return PageResult.of(p.getRecords().stream().map(this::toTransferVO).toList(), p.getTotal(), p.getCurrent(), p.getSize());
    }

    public TransferDetailVO transferDetail(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        InvTransfer t = requireTransfer(id);
        if (!storeScope.canAccessStore(t.getFromStoreId()) || !storeScope.canAccessStore(t.getToStoreId())) {
            throw BizException.forbidden("无权访问该调拨单");
        }
        List<InvTransferItem> items = transferItemMapper.selectList(new LambdaQueryWrapper<InvTransferItem>()
                .eq(InvTransferItem::getTenantId, tenantId).eq(InvTransferItem::getTransferId, id).orderByAsc(InvTransferItem::getId));
        return new TransferDetailVO(toTransferVO(t), items.stream().map(i -> new TransferItemVO(i.getId(), i.getSkuId(), i.getSkuCode(),
                i.getSkuName(), i.getUnit(), i.getQty(), i.getAvgCost(), i.getAmount())).toList());
    }

    @Transactional(rollbackFor = Exception.class)
    public TransferDetailVO approveTransfer(Long id) {
        transitionTransfer(id, "pending", "approved", "approved");
        return transferDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public TransferDetailVO rejectTransfer(Long id, String reason) {
        Long tenantId = AuthContext.requireTenantId();
        InvTransfer t = requireTransfer(id);
        storeScope.requireStore(t.getFromStoreId());
        int rows = transferMapper.update(null, new LambdaUpdateWrapper<InvTransfer>()
                .eq(InvTransfer::getId, id).eq(InvTransfer::getTenantId, tenantId).eq(InvTransfer::getStatus, "pending")
                .set(InvTransfer::getStatus, "rejected").set(InvTransfer::getRejectReason, reason));
        if (rows == 0) throw BizException.conflict("调拨单状态已变更，请刷新后重试");
        notifyResult(tenantId, t.getFromStoreId(), t.getCreatedBy(), "调拨单", t.getTransferNo(), "驳回", AuthContext.name(), "transfer", id);
        return transferDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancelTransfer(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        InvTransfer t = requireTransfer(id);
        storeScope.requireStore(t.getFromStoreId());
        if (!Set.of("pending", "approved").contains(t.getStatus())) throw BizException.business("当前状态不可取消");
        int rows = transferMapper.update(null, new LambdaUpdateWrapper<InvTransfer>()
                .eq(InvTransfer::getId, id).eq(InvTransfer::getTenantId, tenantId).in(InvTransfer::getStatus, List.of("pending", "approved"))
                .set(InvTransfer::getStatus, "cancelled"));
        if (rows == 0) throw BizException.conflict("调拨单状态已变更，请刷新后重试");
    }

    @Transactional(rollbackFor = Exception.class)
    public TransferDetailVO shipTransfer(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        InvTransfer t = requireTransfer(id);
        storeScope.requireStore(t.getFromStoreId());
        int rows = transferMapper.update(null, new LambdaUpdateWrapper<InvTransfer>()
                .eq(InvTransfer::getId, id).eq(InvTransfer::getTenantId, tenantId).eq(InvTransfer::getStatus, "approved")
                .set(InvTransfer::getStatus, "in_transit").set(InvTransfer::getShippedAt, LocalDateTime.now())
                .set(InvTransfer::getApprovedBy, user.getUserId()).set(InvTransfer::getApprovedByName, user.getName()));
        if (rows == 0) throw BizException.conflict("仅已审批的调拨单可以出库，请刷新后重试");
        OrgWarehouse from = requireWarehouse(tenantId, t.getFromWarehouseId());
        List<InvTransferItem> items = transferItemMapper.selectList(new LambdaQueryWrapper<InvTransferItem>()
                .eq(InvTransferItem::getTenantId, tenantId).eq(InvTransferItem::getTransferId, id).orderByAsc(InvTransferItem::getSkuId));
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (InvTransferItem item : items) {
            ProdSku sku = skuMapper.selectById(item.getSkuId());
            if (sku == null) throw BizException.business("调拨商品不存在：" + item.getSkuName());
            StockService.StockChangeResult r = stockService.applyChange(tenantId, from, sku, item.getQty().negate(), "transfer_out",
                    t.getTransferNo(), null, user.getUserId(), user.getName(), "调拨出库至门店 #" + t.getToStoreId());
            BigDecimal amt = NumUtil.money(r.costAmount());
            item.setAvgCost(r.unitCost());
            item.setAmount(amt);
            transferItemMapper.updateById(item);
            totalAmount = totalAmount.add(amt);
        }
        transferMapper.update(null, new LambdaUpdateWrapper<InvTransfer>().eq(InvTransfer::getId, id)
                .set(InvTransfer::getTotalAmount, NumUtil.money(totalAmount)));
        return transferDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public TransferDetailVO receiveTransfer(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        InvTransfer t = requireTransfer(id);
        if (!storeScope.canAccessStore(t.getToStoreId())) throw BizException.forbidden("无权操作该调入门店");
        int rows = transferMapper.update(null, new LambdaUpdateWrapper<InvTransfer>()
                .eq(InvTransfer::getId, id).eq(InvTransfer::getTenantId, tenantId).eq(InvTransfer::getStatus, "in_transit")
                .set(InvTransfer::getStatus, "completed").set(InvTransfer::getCompletedAt, LocalDateTime.now()));
        if (rows == 0) throw BizException.conflict("仅在途的调拨单可以收货，请刷新后重试");
        OrgWarehouse to = requireWarehouse(tenantId, t.getToWarehouseId());
        List<InvTransferItem> items = transferItemMapper.selectList(new LambdaQueryWrapper<InvTransferItem>()
                .eq(InvTransferItem::getTenantId, tenantId).eq(InvTransferItem::getTransferId, id).orderByAsc(InvTransferItem::getSkuId));
        for (InvTransferItem item : items) {
            ProdSku sku = skuMapper.selectById(item.getSkuId());
            if (sku == null) throw BizException.business("调拨商品不存在：" + item.getSkuName());
            stockService.applyChange(tenantId, to, sku, item.getQty(), "transfer_in", t.getTransferNo(),
                    NumUtil.nz(item.getAvgCost()), user.getUserId(), user.getName(), "调拨入库自门店 #" + t.getFromStoreId());
        }
        notifyResult(tenantId, t.getFromStoreId(), t.getCreatedBy(), "调拨单", t.getTransferNo(), "已完成调入", user.getName(), "transfer", id);
        return transferDetail(id);
    }

    private void transitionTransfer(Long id, String from, String toStatus, String mode) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        InvTransfer t = requireTransfer(id);
        storeScope.requireStore(t.getFromStoreId());
        int rows = transferMapper.update(null, new LambdaUpdateWrapper<InvTransfer>()
                .eq(InvTransfer::getId, id).eq(InvTransfer::getTenantId, tenantId).eq(InvTransfer::getStatus, from)
                .set(InvTransfer::getStatus, toStatus).set(InvTransfer::getApprovedBy, user.getUserId())
                .set(InvTransfer::getApprovedByName, user.getName()).set(InvTransfer::getApprovedAt, LocalDateTime.now()));
        if (rows == 0) throw BizException.conflict("调拨单状态已变更，请刷新后重试");
        notifyResult(tenantId, t.getFromStoreId(), t.getCreatedBy(), "调拨单", t.getTransferNo(), "审批通过", user.getName(), "transfer", id);
    }

    // ==================== 报损 / 报溢 ====================

    @Transactional(rollbackFor = Exception.class)
    public AdjustmentDetailVO createAdjustment(AdjustmentCreateReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        OrgWarehouse wh = requireWarehouse(tenantId, req.warehouseId());
        Map<Long, BigDecimal> merged = new LinkedHashMap<>();
        for (AdjustmentItemReq item : req.items()) {
            BigDecimal q = item.qty().setScale(3, RoundingMode.HALF_UP);
            if (q.compareTo(BigDecimal.ZERO) <= 0) throw BizException.badRequest("数量必须大于 0");
            merged.merge(item.skuId(), q, BigDecimal::add);
        }
        List<ProdSku> skus = skuMapper.selectBatchIds(merged.keySet()).stream().filter(k -> tenantId.equals(k.getTenantId())).toList();
        if (skus.size() != merged.size()) throw BizException.badRequest("包含无效的 SKU");
        Map<Long, InvStock> stockMap = stockMapper.selectList(new LambdaQueryWrapper<InvStock>().eq(InvStock::getTenantId, tenantId)
                        .eq(InvStock::getWarehouseId, wh.getId()).in(InvStock::getSkuId, merged.keySet())).stream()
                .collect(Collectors.toMap(InvStock::getSkuId, s -> s, (a, b) -> a));
        InvAdjustment adj = new InvAdjustment();
        adj.setTenantId(tenantId);
        adj.setStoreId(wh.getStoreId());
        adj.setWarehouseId(wh.getId());
        adj.setAdjNo(OrderOrderNo(req.type()));
        adj.setType(req.type());
        adj.setStatus("pending");
        adj.setReason(req.reason());
        adj.setCreatedBy(user.getUserId());
        adj.setCreatedByName(user.getName());
        adj.setTotalQty(merged.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        BigDecimal est = BigDecimal.ZERO;
        List<InvAdjustmentItem> items = new ArrayList<>();
        for (ProdSku k : skus) {
            InvStock s = stockMap.get(k.getId());
            BigDecimal avg = s == null ? BigDecimal.ZERO : NumUtil.nz(s.getAvgCost());
            BigDecimal qty = merged.get(k.getId());
            InvAdjustmentItem item = new InvAdjustmentItem();
            item.setTenantId(tenantId);
            item.setSkuId(k.getId());
            item.setSkuCode(k.getCode());
            item.setSkuName(k.getName());
            item.setQty(qty);
            item.setAvgCost(avg);
            item.setAmount(NumUtil.money(qty.multiply(avg)));
            est = est.add(item.getAmount());
            items.add(item);
        }
        adj.setTotalAmount(NumUtil.money(est));
        adjustmentMapper.insert(adj);
        for (InvAdjustmentItem item : items) {
            item.setAdjustmentId(adj.getId());
            adjustmentItemMapper.insert(item);
        }
        return adjustmentDetail(adj.getId());
    }

    private String OrderOrderNo(String type) {
        return OrderNoGenerator.next("loss".equals(type) ? "LS" : "PF");
    }

    public PageResult<AdjustmentVO> listAdjustments(Long storeId, String status, String type, String keyword, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = stockService.allowedStores(storeId);
        if (allowed.isEmpty()) return PageResult.of(List.of(), 0, pq.safePage(), pq.safePageSize());
        LambdaQueryWrapper<InvAdjustment> qw = new LambdaQueryWrapper<InvAdjustment>()
                .eq(InvAdjustment::getTenantId, tenantId).in(InvAdjustment::getStoreId, allowed)
                .eq(status != null && !status.isBlank(), InvAdjustment::getStatus, status)
                .eq(type != null && !type.isBlank(), InvAdjustment::getType, type)
                .like(keyword != null && !keyword.isBlank(), InvAdjustment::getAdjNo, keyword)
                .orderByDesc(InvAdjustment::getId);
        Page<InvAdjustment> p = adjustmentMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        return PageResult.of(p.getRecords().stream().map(this::toAdjustmentVO).toList(), p.getTotal(), p.getCurrent(), p.getSize());
    }

    public AdjustmentDetailVO adjustmentDetail(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        InvAdjustment adj = requireAdjustment(id);
        storeScope.requireStore(adj.getStoreId());
        List<InvAdjustmentItem> items = adjustmentItemMapper.selectList(new LambdaQueryWrapper<InvAdjustmentItem>()
                .eq(InvAdjustmentItem::getTenantId, tenantId).eq(InvAdjustmentItem::getAdjustmentId, id).orderByAsc(InvAdjustmentItem::getId));
        return new AdjustmentDetailVO(toAdjustmentVO(adj), items.stream().map(i -> new AdjustmentItemVO(i.getId(), i.getSkuId(),
                i.getSkuCode(), i.getSkuName(), i.getQty(), i.getAvgCost(), i.getAmount())).toList());
    }

    @Transactional(rollbackFor = Exception.class)
    public AdjustmentDetailVO approveAdjustment(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        InvAdjustment adj = requireAdjustment(id);
        storeScope.requireStore(adj.getStoreId());
        int rows = adjustmentMapper.update(null, new LambdaUpdateWrapper<InvAdjustment>()
                .eq(InvAdjustment::getId, id).eq(InvAdjustment::getTenantId, tenantId).eq(InvAdjustment::getStatus, "pending")
                .set(InvAdjustment::getStatus, "approved").set(InvAdjustment::getApprovedBy, user.getUserId())
                .set(InvAdjustment::getApprovedByName, user.getName()).set(InvAdjustment::getApprovedAt, LocalDateTime.now()));
        if (rows == 0) throw BizException.conflict("仅待审批的单据可以审批，请刷新后重试");
        OrgWarehouse wh = requireWarehouse(tenantId, adj.getWarehouseId());
        boolean loss = "loss".equals(adj.getType());
        List<InvAdjustmentItem> items = adjustmentItemMapper.selectList(new LambdaQueryWrapper<InvAdjustmentItem>()
                .eq(InvAdjustmentItem::getTenantId, tenantId).eq(InvAdjustmentItem::getAdjustmentId, id).orderByAsc(InvAdjustmentItem::getSkuId));
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (InvAdjustmentItem item : items) {
            ProdSku sku = skuMapper.selectById(item.getSkuId());
            if (sku == null) continue;
            BigDecimal delta = loss ? item.getQty().negate() : item.getQty();
            StockService.StockChangeResult r = stockService.applyChange(tenantId, wh, sku, delta,
                    loss ? "adjustment_loss" : "adjustment_profit", adj.getAdjNo(), loss ? null : NumUtil.nz(item.getAvgCost()),
                    user.getUserId(), user.getName(), adj.getReason());
            BigDecimal amt = NumUtil.money(r.costAmount());
            item.setAvgCost(r.unitCost());
            item.setAmount(amt);
            adjustmentItemMapper.updateById(item);
            totalAmount = totalAmount.add(amt);
        }
        adjustmentMapper.update(null, new LambdaUpdateWrapper<InvAdjustment>().eq(InvAdjustment::getId, id)
                .set(InvAdjustment::getTotalAmount, NumUtil.money(totalAmount)));
        notifyResult(tenantId, adj.getStoreId(), adj.getCreatedBy(), loss ? "报损单" : "报溢单", adj.getAdjNo(), "审批通过", user.getName(), "adjustment", id);
        return adjustmentDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public AdjustmentDetailVO rejectAdjustment(Long id, String reason) {
        Long tenantId = AuthContext.requireTenantId();
        InvAdjustment adj = requireAdjustment(id);
        storeScope.requireStore(adj.getStoreId());
        int rows = adjustmentMapper.update(null, new LambdaUpdateWrapper<InvAdjustment>()
                .eq(InvAdjustment::getId, id).eq(InvAdjustment::getTenantId, tenantId).eq(InvAdjustment::getStatus, "pending")
                .set(InvAdjustment::getStatus, "rejected").set(InvAdjustment::getRejectReason, reason));
        if (rows == 0) throw BizException.conflict("单据状态已变更，请刷新后重试");
        notifyResult(tenantId, adj.getStoreId(), adj.getCreatedBy(), "loss".equals(adj.getType()) ? "报损单" : "报溢单", adj.getAdjNo(), "驳回", AuthContext.name(), "adjustment", id);
        return adjustmentDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancelAdjustment(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        InvAdjustment adj = requireAdjustment(id);
        storeScope.requireStore(adj.getStoreId());
        int rows = adjustmentMapper.update(null, new LambdaUpdateWrapper<InvAdjustment>()
                .eq(InvAdjustment::getId, id).eq(InvAdjustment::getTenantId, tenantId).eq(InvAdjustment::getStatus, "pending")
                .set(InvAdjustment::getStatus, "cancelled"));
        if (rows == 0) throw BizException.conflict("仅待审批的单据可以取消");
    }

    // ==================== 通知与转换 ====================

    private void notifyResult(Long tenantId, Long storeId, Long creatorId, String bizType, String bizNo, String result,
                              String reviewer, String refType, Long refId) {
        if (creatorId == null) return;
        try {
            Map<String, String> vars = new HashMap<>();
            vars.put("bizType", bizType);
            vars.put("bizNo", bizNo);
            vars.put("result", result);
            vars.put("reviewer", reviewer == null ? "审批人" : reviewer);
            notificationService.notifyUsers(tenantId, storeId, List.of(creatorId), "approval_result", vars, refType, refId);
        } catch (Exception ignored) {
        }
    }

    private OrgWarehouse requireWarehouse(Long tenantId, Long warehouseId) {
        OrgWarehouse wh = warehouseMapper.selectById(warehouseId);
        if (wh == null || !tenantId.equals(wh.getTenantId())) throw BizException.badRequest("仓库不存在");
        storeScope.requireStore(wh.getStoreId());
        return wh;
    }

    private InvStocktake requireStocktake(Long id) {
        InvStocktake st = stocktakeMapper.selectById(id);
        if (st == null || !AuthContext.requireTenantId().equals(st.getTenantId())) throw BizException.notFound("盘点单不存在");
        return st;
    }

    private InvTransfer requireTransfer(Long id) {
        InvTransfer t = transferMapper.selectById(id);
        if (t == null || !AuthContext.requireTenantId().equals(t.getTenantId())) throw BizException.notFound("调拨单不存在");
        return t;
    }

    private InvAdjustment requireAdjustment(Long id) {
        InvAdjustment a = adjustmentMapper.selectById(id);
        if (a == null || !AuthContext.requireTenantId().equals(a.getTenantId())) throw BizException.notFound("报损报溢单不存在");
        return a;
    }

    private StocktakeVO toStocktakeVO(InvStocktake st, List<InvStocktakeItem> items) {
        OrgStore store = storeMapper.selectById(st.getStoreId());
        OrgWarehouse wh = warehouseMapper.selectById(st.getWarehouseId());
        int counted = (int) items.stream().filter(i -> i.getActualQty() != null).count();
        BigDecimal diffAmount = items.stream().map(i -> NumUtil.nz(i.getDiffAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new StocktakeVO(st.getId(), st.getStoreId(), store == null ? null : store.getName(), st.getWarehouseId(),
                wh == null ? null : wh.getName(), st.getStocktakeNo(), st.getName(), st.getStatus(), st.getRemark(),
                st.getCreatedByName(), st.getReviewedByName(), st.getReviewedAt(), st.getReviewRemark(), st.getCreatedAt(),
                st.getCompletedAt(), items.size(), counted, NumUtil.money(diffAmount));
    }

    private StocktakeItemVO toStocktakeItem(InvStocktakeItem i) {
        return new StocktakeItemVO(i.getId(), i.getSkuId(), i.getSkuCode(), i.getSkuName(), i.getUnit(), i.getSystemQty(),
                i.getActualQty(), i.getDiffQty(), i.getAvgCost(), i.getDiffAmount(), i.getRemark());
    }

    private TransferVO toTransferVO(InvTransfer t) {
        OrgStore fromStore = storeMapper.selectById(t.getFromStoreId());
        OrgStore toStore = storeMapper.selectById(t.getToStoreId());
        OrgWarehouse fromWh = warehouseMapper.selectById(t.getFromWarehouseId());
        OrgWarehouse toWh = warehouseMapper.selectById(t.getToWarehouseId());
        int itemCount = Math.toIntExact(transferItemMapper.selectCount(new LambdaQueryWrapper<InvTransferItem>()
                .eq(InvTransferItem::getTenantId, t.getTenantId()).eq(InvTransferItem::getTransferId, t.getId())));
        return new TransferVO(t.getId(), t.getTransferNo(), t.getFromStoreId(), fromStore == null ? null : fromStore.getName(),
                t.getFromWarehouseId(), fromWh == null ? null : fromWh.getName(), t.getToStoreId(), toStore == null ? null : toStore.getName(),
                t.getToWarehouseId(), toWh == null ? null : toWh.getName(), t.getStatus(), t.getTotalQty(), t.getTotalAmount(),
                t.getRemark(), t.getCreatedByName(), t.getApprovedByName(), t.getApprovedAt(), t.getRejectReason(), t.getShippedAt(),
                t.getCompletedAt(), t.getCreatedAt(), itemCount);
    }

    private AdjustmentVO toAdjustmentVO(InvAdjustment a) {
        OrgStore store = storeMapper.selectById(a.getStoreId());
        OrgWarehouse wh = warehouseMapper.selectById(a.getWarehouseId());
        int itemCount = Math.toIntExact(adjustmentItemMapper.selectCount(new LambdaQueryWrapper<InvAdjustmentItem>()
                .eq(InvAdjustmentItem::getTenantId, a.getTenantId()).eq(InvAdjustmentItem::getAdjustmentId, a.getId())));
        return new AdjustmentVO(a.getId(), a.getAdjNo(), a.getStoreId(), store == null ? null : store.getName(), a.getWarehouseId(),
                wh == null ? null : wh.getName(), a.getType(), a.getStatus(), a.getTotalQty(), a.getTotalAmount(), a.getReason(),
                a.getCreatedByName(), a.getApprovedByName(), a.getApprovedAt(), a.getRejectReason(), a.getCreatedAt(), itemCount);
    }
}
