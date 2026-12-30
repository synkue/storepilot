package com.storepilot.modules.purchase.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.common.security.StoreScopeService;
import com.storepilot.common.util.CsvUtil;
import com.storepilot.common.util.NumUtil;
import com.storepilot.common.util.OrderNoGenerator;
import com.storepilot.modules.inventory.service.StockService;
import com.storepilot.modules.notification.service.NotificationService;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.entity.OrgWarehouse;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.org.mapper.OrgWarehouseMapper;
import com.storepilot.modules.product.entity.ProdSku;
import com.storepilot.modules.product.mapper.ProdSkuMapper;
import com.storepilot.modules.purchase.dto.PurchaseDtos.*;
import com.storepilot.modules.purchase.entity.*;
import com.storepilot.modules.purchase.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PurchaseService {

    private final PurSupplierMapper supplierMapper;
    private final PurOrderMapper orderMapper;
    private final PurOrderItemMapper orderItemMapper;
    private final PurReceiptMapper receiptMapper;
    private final PurReceiptItemMapper receiptItemMapper;
    private final PurReturnMapper returnMapper;
    private final PurReturnItemMapper returnItemMapper;
    private final OrgWarehouseMapper warehouseMapper;
    private final OrgStoreMapper storeMapper;
    private final ProdSkuMapper skuMapper;
    private final StockService stockService;
    private final StoreScopeService storeScope;
    private final NotificationService notificationService;

    public static final Map<String, String> ORDER_STATUS_LABEL = Map.of(
            "draft", "草稿", "pending", "待审批", "approved", "已审批", "rejected", "已驳回",
            "receiving", "部分收货", "completed", "已完成", "cancelled", "已取消");

    // ==================== 供应商 ====================

    public PageResult<SupplierVO> listSuppliers(String keyword, String status, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<PurSupplier> qw = new LambdaQueryWrapper<PurSupplier>()
                .eq(PurSupplier::getTenantId, tenantId)
                .and(keyword != null && !keyword.isBlank(), w -> w.like(PurSupplier::getName, keyword.trim())
                        .or().like(PurSupplier::getCode, keyword.trim()).or().like(PurSupplier::getContactName, keyword.trim()))
                .eq(status != null && !status.isBlank(), PurSupplier::getStatus, status)
                .orderByDesc(PurSupplier::getId);
        Page<PurSupplier> p = supplierMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        Map<Long, Long> counts = orderMapper.selectList(new LambdaQueryWrapper<PurOrder>().eq(PurOrder::getTenantId, tenantId)
                        .isNull(PurOrder::getDeletedAt)).stream()
                .filter(o -> o.getSupplierId() != null).collect(Collectors.groupingBy(PurOrder::getSupplierId, Collectors.counting()));
        return PageResult.of(p.getRecords().stream().map(s -> toSupplierVO(s, counts.getOrDefault(s.getId(), 0L))).toList(),
                p.getTotal(), p.getCurrent(), p.getSize());
    }

    public List<SupplierVO> supplierOptions() {
        Long tenantId = AuthContext.requireTenantId();
        return supplierMapper.selectList(new LambdaQueryWrapper<PurSupplier>().eq(PurSupplier::getTenantId, tenantId)
                        .eq(PurSupplier::getStatus, "active").orderByAsc(PurSupplier::getName))
                .stream().map(s -> toSupplierVO(s, 0)).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public SupplierVO saveSupplier(Long id, SupplierReq req) {
        Long tenantId = AuthContext.requireTenantId();
        String code = req.code().trim().toUpperCase();
        if (supplierMapper.selectCount(new LambdaQueryWrapper<PurSupplier>().eq(PurSupplier::getTenantId, tenantId)
                .eq(PurSupplier::getCode, code).ne(id != null, PurSupplier::getId, id)) > 0) {
            throw BizException.conflict("供应商编码已存在");
        }
        PurSupplier s = id == null ? new PurSupplier() : supplierMapper.selectById(id);
        if (s == null || (id != null && !tenantId.equals(s.getTenantId()))) throw BizException.notFound("供应商不存在");
        s.setTenantId(tenantId);
        s.setCode(code);
        s.setName(req.name().trim());
        s.setContactName(req.contactName());
        s.setPhone(blankToNull(req.phone()));
        s.setEmail(blankToNull(req.email()));
        s.setAddress(req.address());
        s.setBankName(req.bankName());
        s.setBankAccount(req.bankAccount());
        s.setTaxNo(req.taxNo());
        s.setSettlementType(req.settlementType() == null ? "monthly" : req.settlementType());
        s.setStatus(req.status() == null ? "active" : req.status());
        s.setRemark(req.remark());
        if (id == null) supplierMapper.insert(s); else supplierMapper.updateById(s);
        return toSupplierVO(s, 0);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSupplier(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        PurSupplier s = supplierMapper.selectById(id);
        if (s == null || !tenantId.equals(s.getTenantId())) throw BizException.notFound("供应商不存在");
        if (orderMapper.selectCount(new LambdaQueryWrapper<PurOrder>().eq(PurOrder::getTenantId, tenantId).eq(PurOrder::getSupplierId, id)) > 0) {
            throw BizException.business("该供应商存在采购单据，无法删除，可改为停用");
        }
        if (returnMapper.selectCount(new LambdaQueryWrapper<PurReturn>().eq(PurReturn::getTenantId, tenantId).eq(PurReturn::getSupplierId, id)) > 0) {
            throw BizException.business("该供应商存在采购退货单据，无法删除，可改为停用");
        }
        supplierMapper.deleteById(id);
    }

    private SupplierVO toSupplierVO(PurSupplier s, long orderCount) {
        return new SupplierVO(s.getId(), s.getCode(), s.getName(), s.getContactName(), s.getPhone(), s.getEmail(), s.getAddress(),
                s.getBankName(), s.getBankAccount(), s.getTaxNo(), s.getSettlementType(), s.getStatus(), s.getRemark(), orderCount, s.getCreatedAt());
    }

    // ==================== 采购订单 ====================

    @Transactional(rollbackFor = Exception.class)
    public OrderDetailVO createOrder(OrderReq req) {
        return createOrder(req, "manual");
    }

    /** source: manual（手工创建）| ai_replenish（AI 补货建议确认后生成） */
    @Transactional(rollbackFor = Exception.class)
    public OrderDetailVO createOrder(OrderReq req, String source) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        OrgWarehouse wh = requireWarehouse(tenantId, req.warehouseId());
        requireSupplier(tenantId, req.supplierId());
        Map<Long, BigDecimal> qty = new LinkedHashMap<>();
        Map<Long, BigDecimal> cost = new LinkedHashMap<>();
        Map<Long, String> remarks = new HashMap<>();
        for (OrderItemReq it : req.items()) {
            BigDecimal q = NumUtil.qty(it.qty());
            if (q.compareTo(BigDecimal.ZERO) <= 0) throw BizException.badRequest("采购数量必须大于 0");
            qty.merge(it.skuId(), q, BigDecimal::add);
            cost.putIfAbsent(it.skuId(), NumUtil.cost(it.unitCost()));
            if (it.remark() != null) remarks.putIfAbsent(it.skuId(), it.remark());
        }
        Map<Long, ProdSku> skus = skuMapper.selectBatchIds(qty.keySet()).stream()
                .filter(k -> tenantId.equals(k.getTenantId())).collect(Collectors.toMap(ProdSku::getId, k -> k));
        if (skus.size() != qty.size()) throw BizException.badRequest("包含无效的 SKU");

        PurOrder order = new PurOrder();
        order.setTenantId(tenantId);
        order.setStoreId(wh.getStoreId());
        order.setWarehouseId(wh.getId());
        order.setOrderNo(OrderNoGenerator.next("PO"));
        order.setSupplierId(req.supplierId());
        order.setStatus("draft");
        order.setRemark(req.remark());
        order.setSource(source == null ? "manual" : source);
        order.setCreatedBy(user.getUserId());
        order.setCreatedByName(user.getName());
        BigDecimal totalQty = BigDecimal.ZERO, totalAmount = BigDecimal.ZERO;
        List<PurOrderItem> items = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal> e : qty.entrySet()) {
            ProdSku k = skus.get(e.getKey());
            PurOrderItem item = new PurOrderItem();
            item.setTenantId(tenantId);
            item.setSkuId(k.getId());
            item.setSkuCode(k.getCode());
            item.setSkuName(k.getName());
            item.setUnit(k.getUnit());
            item.setQty(e.getValue());
            item.setReceivedQty(BigDecimal.ZERO);
            item.setUnitCost(cost.get(k.getId()));
            item.setAmount(NumUtil.money(e.getValue().multiply(cost.get(k.getId()))));
            item.setRemark(remarks.get(k.getId()));
            items.add(item);
            totalQty = totalQty.add(e.getValue());
            totalAmount = totalAmount.add(item.getAmount());
        }
        order.setTotalQty(NumUtil.qty(totalQty));
        order.setTotalAmount(NumUtil.money(totalAmount));
        orderMapper.insert(order);
        for (PurOrderItem it : items) {
            it.setOrderId(order.getId());
            orderItemMapper.insert(it);
        }
        return orderDetail(order.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public OrderDetailVO updateOrder(Long id, OrderReq req) {
        Long tenantId = AuthContext.requireTenantId();
        PurOrder order = requireOrder(id);
        storeScope.requireStore(order.getStoreId());
        if (!"draft".equals(order.getStatus())) throw BizException.business("仅草稿状态的采购单可以编辑");
        OrgWarehouse wh = requireWarehouse(tenantId, req.warehouseId());
        requireSupplier(tenantId, req.supplierId());
        Map<Long, BigDecimal> qty = new LinkedHashMap<>();
        Map<Long, BigDecimal> cost = new LinkedHashMap<>();
        for (OrderItemReq it : req.items()) {
            BigDecimal q = NumUtil.qty(it.qty());
            if (q.compareTo(BigDecimal.ZERO) <= 0) throw BizException.badRequest("采购数量必须大于 0");
            qty.merge(it.skuId(), q, BigDecimal::add);
            cost.putIfAbsent(it.skuId(), NumUtil.cost(it.unitCost()));
        }
        Map<Long, ProdSku> skus = skuMapper.selectBatchIds(qty.keySet()).stream()
                .filter(k -> tenantId.equals(k.getTenantId())).collect(Collectors.toMap(ProdSku::getId, k -> k));
        if (skus.size() != qty.size()) throw BizException.badRequest("包含无效的 SKU");
        orderItemMapper.delete(new LambdaQueryWrapper<PurOrderItem>().eq(PurOrderItem::getTenantId, tenantId).eq(PurOrderItem::getOrderId, id));
        BigDecimal totalQty = BigDecimal.ZERO, totalAmount = BigDecimal.ZERO;
        for (Map.Entry<Long, BigDecimal> e : qty.entrySet()) {
            ProdSku k = skus.get(e.getKey());
            PurOrderItem item = new PurOrderItem();
            item.setTenantId(tenantId);
            item.setOrderId(id);
            item.setSkuId(k.getId());
            item.setSkuCode(k.getCode());
            item.setSkuName(k.getName());
            item.setUnit(k.getUnit());
            item.setQty(e.getValue());
            item.setReceivedQty(BigDecimal.ZERO);
            item.setUnitCost(cost.get(k.getId()));
            item.setAmount(NumUtil.money(e.getValue().multiply(cost.get(k.getId()))));
            orderItemMapper.insert(item);
            totalQty = totalQty.add(e.getValue());
            totalAmount = totalAmount.add(item.getAmount());
        }
        order.setWarehouseId(wh.getId());
        order.setStoreId(wh.getStoreId());
        order.setSupplierId(req.supplierId());
        order.setRemark(req.remark());
        order.setTotalQty(NumUtil.qty(totalQty));
        order.setTotalAmount(NumUtil.money(totalAmount));
        orderMapper.updateById(order);
        return orderDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteOrder(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        PurOrder order = requireOrder(id);
        storeScope.requireStore(order.getStoreId());
        if (!"draft".equals(order.getStatus()) || !"draft".equals(statusOf(id))) {
            throw BizException.business("仅草稿状态的采购单可以删除");
        }
        if (receiptMapper.selectCount(new LambdaQueryWrapper<PurReceipt>().eq(PurReceipt::getTenantId, tenantId).eq(PurReceipt::getOrderId, id)) > 0) {
            throw BizException.business("采购单已存在收货记录，无法删除");
        }
        orderMapper.deleteById(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public OrderDetailVO submitOrder(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        PurOrder order = requireOrder(id);
        storeScope.requireStore(order.getStoreId());
        int rows = orderMapper.update(null, new LambdaUpdateWrapper<PurOrder>()
                .eq(PurOrder::getId, id).eq(PurOrder::getTenantId, tenantId).eq(PurOrder::getStatus, "draft")
                .set(PurOrder::getStatus, "pending").set(PurOrder::getSubmittedAt, LocalDateTime.now()));
        if (rows == 0) throw BizException.conflict("仅草稿状态的采购单可以提交，请刷新后重试");
        Map<String, String> vars = new HashMap<>();
        vars.put("bizType", "采购单");
        vars.put("bizNo", order.getOrderNo());
        vars.put("operatorName", user.getName());
        notificationService.notifyByPermission(tenantId, order.getStoreId(), "purchase:approve", "approval_pending", vars, "purchase_order", id);
        return orderDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public OrderDetailVO approveOrder(Long id) {
        return decideOrder(id, true, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public OrderDetailVO rejectOrder(Long id, String reason) {
        return decideOrder(id, false, reason);
    }

    private OrderDetailVO decideOrder(Long id, boolean approve, String reason) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        PurOrder order = requireOrder(id);
        storeScope.requireStore(order.getStoreId());
        int rows = orderMapper.update(null, new LambdaUpdateWrapper<PurOrder>()
                .eq(PurOrder::getId, id).eq(PurOrder::getTenantId, tenantId).eq(PurOrder::getStatus, "pending")
                .set(PurOrder::getStatus, approve ? "approved" : "rejected")
                .set(PurOrder::getApprovedBy, user.getUserId()).set(PurOrder::getApprovedByName, user.getName())
                .set(PurOrder::getApprovedAt, LocalDateTime.now()).set(PurOrder::getRejectReason, approve ? null : reason));
        if (rows == 0) throw BizException.conflict("仅待审批的采购单可以审批，请刷新后重试");
        notifyResult(tenantId, order.getStoreId(), order.getCreatedBy(), "采购单", order.getOrderNo(), approve ? "通过" : "驳回", user.getName(), "purchase_order", id);
        return orderDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancelOrder(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        PurOrder order = requireOrder(id);
        storeScope.requireStore(order.getStoreId());
        if (receiptMapper.selectCount(new LambdaQueryWrapper<PurReceipt>().eq(PurReceipt::getTenantId, tenantId).eq(PurReceipt::getOrderId, id)) > 0) {
            throw BizException.business("采购单已存在收货记录，无法取消");
        }
        int rows = orderMapper.update(null, new LambdaUpdateWrapper<PurOrder>()
                .eq(PurOrder::getId, id).eq(PurOrder::getTenantId, tenantId).in(PurOrder::getStatus, List.of("draft", "pending", "approved"))
                .set(PurOrder::getStatus, "cancelled"));
        if (rows == 0) throw BizException.conflict("当前状态的采购单不可取消");
    }

    /**
     * 收货入库：幂等键保证重复提交不会重复入库；采购单行锁串行化并发收货；库存变动写入库存流水。
     */
    @Transactional(rollbackFor = Exception.class)
    public ReceiptDetailVO receiveOrder(Long id, ReceiveReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        String idemKey = req.idempotencyKey().trim();
        PurReceipt existing = receiptMapper.selectOne(new LambdaQueryWrapper<PurReceipt>()
                .eq(PurReceipt::getTenantId, tenantId).eq(PurReceipt::getIdempotencyKey, idemKey).last("limit 1"));
        if (existing != null) {
            if (!existing.getOrderId().equals(id)) throw BizException.conflict("幂等键已被其他采购单使用");
            return receiptDetail(existing.getId());
        }
        PurOrder order = orderMapper.selectForUpdate(id, tenantId);
        if (order == null || order.getDeletedAt() != null) throw BizException.notFound("采购单不存在");
        storeScope.requireStore(order.getStoreId());
        if (!Set.of("approved", "receiving").contains(order.getStatus())) {
            throw BizException.business("仅已审批或部分收货的采购单可以收货");
        }
        OrgWarehouse wh = requireWarehouse(tenantId, order.getWarehouseId());
        Map<Long, PurOrderItem> itemMap = orderItemMapper.selectList(new LambdaQueryWrapper<PurOrderItem>()
                        .eq(PurOrderItem::getTenantId, tenantId).eq(PurOrderItem::getOrderId, id)).stream()
                .collect(Collectors.toMap(PurOrderItem::getId, i -> i));
        Map<Long, BigDecimal> reqQty = new LinkedHashMap<>();
        for (ReceiveItemReq ri : req.items()) {
            if (!itemMap.containsKey(ri.orderItemId())) throw BizException.badRequest("收货明细不属于该采购单");
            BigDecimal q = NumUtil.qty(ri.qty());
            if (q.compareTo(BigDecimal.ZERO) <= 0) throw BizException.badRequest("收货数量必须大于 0");
            reqQty.merge(ri.orderItemId(), q, BigDecimal::add);
        }
        // 校验不超收
        for (Map.Entry<Long, BigDecimal> e : reqQty.entrySet()) {
            PurOrderItem item = itemMap.get(e.getKey());
            BigDecimal remaining = NumUtil.nz(item.getQty()).subtract(NumUtil.nz(item.getReceivedQty()));
            if (e.getValue().compareTo(remaining) > 0) {
                throw BizException.business("【" + item.getSkuName() + "】收货数量 " + e.getValue().stripTrailingZeros().toPlainString()
                        + " 超过未收数量 " + remaining.stripTrailingZeros().toPlainString());
            }
        }
        PurReceipt receipt = new PurReceipt();
        receipt.setTenantId(tenantId);
        receipt.setStoreId(wh.getStoreId());
        receipt.setWarehouseId(wh.getId());
        receipt.setOrderId(id);
        receipt.setReceiptNo(OrderNoGenerator.next("RC"));
        receipt.setReceivedBy(user.getUserId());
        receipt.setReceivedByName(user.getName());
        receipt.setReceivedAt(LocalDateTime.now());
        receipt.setRemark(req.remark());
        receipt.setIdempotencyKey(idemKey);
        receipt.setTotalQty(BigDecimal.ZERO);
        receipt.setTotalAmount(BigDecimal.ZERO);
        receiptMapper.insert(receipt);

        // 按 skuId 排序后逐项入库，避免并发死锁
        List<Map.Entry<Long, BigDecimal>> entries = new ArrayList<>(reqQty.entrySet());
        entries.sort(Comparator.comparing(e -> itemMap.get(e.getKey()).getSkuId()));
        BigDecimal totalQty = BigDecimal.ZERO, totalAmount = BigDecimal.ZERO;
        for (Map.Entry<Long, BigDecimal> e : entries) {
            PurOrderItem item = itemMap.get(e.getKey());
            BigDecimal q = e.getValue();
            ProdSku sku = skuMapper.selectById(item.getSkuId());
            if (sku == null) throw BizException.business("SKU 不存在：" + item.getSkuName());
            BigDecimal unitCost = NumUtil.cost(item.getUnitCost());
            BigDecimal amount = NumUtil.money(q.multiply(unitCost));
            PurReceiptItem ri = new PurReceiptItem();
            ri.setTenantId(tenantId);
            ri.setReceiptId(receipt.getId());
            ri.setOrderItemId(item.getId());
            ri.setSkuId(item.getSkuId());
            ri.setSkuCode(item.getSkuCode());
            ri.setSkuName(item.getSkuName());
            ri.setQty(q);
            ri.setUnitCost(unitCost);
            ri.setAmount(amount);
            receiptItemMapper.insert(ri);

            stockService.applyChange(tenantId, wh, sku, q, "purchase_in", order.getOrderNo(), unitCost,
                    user.getUserId(), user.getName(), "采购收货单 " + receipt.getReceiptNo());
            item.setReceivedQty(NumUtil.nz(item.getReceivedQty()).add(q));
            orderItemMapper.updateById(item);
            totalQty = totalQty.add(q);
            totalAmount = totalAmount.add(amount);
        }
        receipt.setTotalQty(NumUtil.qty(totalQty));
        receipt.setTotalAmount(NumUtil.money(totalAmount));
        receiptMapper.updateById(receipt);

        boolean allReceived = itemMap.values().stream().allMatch(i -> NumUtil.nz(i.getReceivedQty()).compareTo(NumUtil.nz(i.getQty())) >= 0);
        order.setStatus(allReceived ? "completed" : "receiving");
        if (allReceived) order.setCompletedAt(LocalDateTime.now());
        orderMapper.updateById(order);
        return receiptDetail(receipt.getId());
    }

    public OrderDetailVO orderDetail(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        PurOrder o = requireOrder(id);
        storeScope.requireStore(o.getStoreId());
        List<PurOrderItem> items = orderItemMapper.selectList(new LambdaQueryWrapper<PurOrderItem>()
                .eq(PurOrderItem::getTenantId, tenantId).eq(PurOrderItem::getOrderId, id).orderByAsc(PurOrderItem::getId));
        List<ReceiptVO> receipts = receiptMapper.selectList(new LambdaQueryWrapper<PurReceipt>()
                        .eq(PurReceipt::getTenantId, tenantId).eq(PurReceipt::getOrderId, id).orderByAsc(PurReceipt::getId))
                .stream().map(this::toReceiptVO).toList();
        return new OrderDetailVO(toOrderVO(o, items), items.stream().map(i -> new OrderItemVO(i.getId(), i.getSkuId(), i.getSkuCode(),
                i.getSkuName(), i.getUnit(), i.getQty(), i.getReceivedQty(), i.getUnitCost(), i.getAmount(), i.getRemark())).toList(), receipts);
    }

    public PageResult<OrderVO> listOrders(Long storeId, Long supplierId, String status, String keyword, LocalDate startDate,
                                          LocalDate endDate, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = storeServiceAllowed(storeId);
        if (allowed.isEmpty()) return PageResult.of(List.of(), 0, pq.safePage(), pq.safePageSize());
        LambdaQueryWrapper<PurOrder> qw = new LambdaQueryWrapper<PurOrder>()
                .eq(PurOrder::getTenantId, tenantId).in(PurOrder::getStoreId, allowed)
                .eq(supplierId != null, PurOrder::getSupplierId, supplierId)
                .eq(status != null && !status.isBlank(), PurOrder::getStatus, status)
                .like(keyword != null && !keyword.isBlank(), PurOrder::getOrderNo, keyword == null ? null : keyword.trim())
                .ge(startDate != null, PurOrder::getCreatedAt, startDate == null ? null : startDate.atStartOfDay())
                .lt(endDate != null, PurOrder::getCreatedAt, endDate == null ? null : endDate.plusDays(1).atStartOfDay())
                .orderByDesc(PurOrder::getId);
        Page<PurOrder> p = orderMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        List<OrderVO> items = p.getRecords().stream().map(o -> toOrderVO(o, null)).toList();
        return PageResult.of(items, p.getTotal(), p.getCurrent(), p.getSize());
    }

    public ReceiptDetailVO receiptDetail(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        PurReceipt r = receiptMapper.selectById(id);
        if (r == null || !tenantId.equals(r.getTenantId())) throw BizException.notFound("收货单不存在");
        storeScope.requireStore(r.getStoreId());
        List<ReceiptItemVO> items = receiptItemMapper.selectList(new LambdaQueryWrapper<PurReceiptItem>()
                .eq(PurReceiptItem::getTenantId, tenantId).eq(PurReceiptItem::getReceiptId, id).orderByAsc(PurReceiptItem::getId))
                .stream().map(i -> new ReceiptItemVO(i.getId(), i.getOrderItemId(), i.getSkuId(), i.getSkuCode(), i.getSkuName(),
                        i.getQty(), i.getUnitCost(), i.getAmount())).toList();
        return new ReceiptDetailVO(toReceiptVO(r), items);
    }

    public PageResult<ReceiptVO> listReceipts(Long storeId, Long orderId, String keyword, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = storeServiceAllowed(storeId);
        if (allowed.isEmpty()) return PageResult.of(List.of(), 0, pq.safePage(), pq.safePageSize());
        LambdaQueryWrapper<PurReceipt> qw = new LambdaQueryWrapper<PurReceipt>()
                .eq(PurReceipt::getTenantId, tenantId).in(PurReceipt::getStoreId, allowed)
                .eq(orderId != null, PurReceipt::getOrderId, orderId)
                .like(keyword != null && !keyword.isBlank(), PurReceipt::getReceiptNo, keyword == null ? null : keyword.trim())
                .orderByDesc(PurReceipt::getId);
        Page<PurReceipt> p = receiptMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        return PageResult.of(p.getRecords().stream().map(this::toReceiptVO).toList(), p.getTotal(), p.getCurrent(), p.getSize());
    }

    // ==================== 采购退货 ====================

    @Transactional(rollbackFor = Exception.class)
    public ReturnDetailVO createReturn(ReturnReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        OrgWarehouse wh = requireWarehouse(tenantId, req.warehouseId());
        requireSupplier(tenantId, req.supplierId());
        if (req.orderId() != null) {
            PurOrder order = requireOrder(req.orderId());
            if (!order.getSupplierId().equals(req.supplierId())) throw BizException.badRequest("采购退货的供应商必须与原采购单一致");
        }
        Map<Long, BigDecimal> merged = new LinkedHashMap<>();
        Map<Long, BigDecimal> costs = new LinkedHashMap<>();
        for (ReturnItemReq it : req.items()) {
            BigDecimal q = NumUtil.qty(it.qty());
            if (q.compareTo(BigDecimal.ZERO) <= 0) throw BizException.badRequest("退货数量必须大于 0");
            merged.merge(it.skuId(), q, BigDecimal::add);
            costs.putIfAbsent(it.skuId(), NumUtil.cost(it.unitCost()));
        }
        Map<Long, ProdSku> skus = skuMapper.selectBatchIds(merged.keySet()).stream()
                .filter(k -> tenantId.equals(k.getTenantId())).collect(Collectors.toMap(ProdSku::getId, k -> k));
        if (skus.size() != merged.size()) throw BizException.badRequest("包含无效的 SKU");
        PurReturn ret = new PurReturn();
        ret.setTenantId(tenantId);
        ret.setStoreId(wh.getStoreId());
        ret.setWarehouseId(wh.getId());
        ret.setSupplierId(req.supplierId());
        ret.setOrderId(req.orderId());
        ret.setReturnNo(OrderNoGenerator.next("PR"));
        ret.setStatus("pending");
        ret.setReason(req.reason());
        ret.setCreatedBy(user.getUserId());
        ret.setCreatedByName(user.getName());
        BigDecimal totalQty = BigDecimal.ZERO, totalAmount = BigDecimal.ZERO;
        List<PurReturnItem> items = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal> e : merged.entrySet()) {
            ProdSku k = skus.get(e.getKey());
            PurReturnItem item = new PurReturnItem();
            item.setTenantId(tenantId);
            item.setSkuId(k.getId());
            item.setSkuCode(k.getCode());
            item.setSkuName(k.getName());
            item.setQty(e.getValue());
            item.setUnitCost(costs.get(k.getId()));
            item.setAmount(NumUtil.money(e.getValue().multiply(costs.get(k.getId()))));
            items.add(item);
            totalQty = totalQty.add(e.getValue());
            totalAmount = totalAmount.add(item.getAmount());
        }
        ret.setTotalQty(NumUtil.qty(totalQty));
        ret.setTotalAmount(NumUtil.money(totalAmount));
        returnMapper.insert(ret);
        for (PurReturnItem it : items) {
            it.setReturnId(ret.getId());
            returnItemMapper.insert(it);
        }
        Map<String, String> vars = new HashMap<>();
        vars.put("bizType", "采购退货单");
        vars.put("bizNo", ret.getReturnNo());
        vars.put("operatorName", user.getName());
        notificationService.notifyByPermission(tenantId, wh.getStoreId(), "purchase:approve", "approval_pending", vars, "purchase_return", ret.getId());
        return returnDetail(ret.getId());
    }

    public ReturnDetailVO returnDetail(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        PurReturn r = requireReturn(id);
        storeScope.requireStore(r.getStoreId());
        List<ReturnItemVO> items = returnItemMapper.selectList(new LambdaQueryWrapper<PurReturnItem>()
                .eq(PurReturnItem::getTenantId, tenantId).eq(PurReturnItem::getReturnId, id).orderByAsc(PurReturnItem::getId))
                .stream().map(i -> new ReturnItemVO(i.getId(), i.getSkuId(), i.getSkuCode(), i.getSkuName(), i.getQty(), i.getUnitCost(), i.getAmount())).toList();
        return new ReturnDetailVO(toReturnVO(r), items);
    }

    public PageResult<ReturnVO> listReturns(Long storeId, Long supplierId, String status, String keyword, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = storeServiceAllowed(storeId);
        if (allowed.isEmpty()) return PageResult.of(List.of(), 0, pq.safePage(), pq.safePageSize());
        LambdaQueryWrapper<PurReturn> qw = new LambdaQueryWrapper<PurReturn>()
                .eq(PurReturn::getTenantId, tenantId).in(PurReturn::getStoreId, allowed)
                .eq(supplierId != null, PurReturn::getSupplierId, supplierId)
                .eq(status != null && !status.isBlank(), PurReturn::getStatus, status)
                .like(keyword != null && !keyword.isBlank(), PurReturn::getReturnNo, keyword == null ? null : keyword.trim())
                .orderByDesc(PurReturn::getId);
        Page<PurReturn> p = returnMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        return PageResult.of(p.getRecords().stream().map(this::toReturnVO).toList(), p.getTotal(), p.getCurrent(), p.getSize());
    }

    @Transactional(rollbackFor = Exception.class)
    public ReturnDetailVO approveReturn(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        PurReturn ret = requireReturn(id);
        storeScope.requireStore(ret.getStoreId());
        int rows = returnMapper.update(null, new LambdaUpdateWrapper<PurReturn>()
                .eq(PurReturn::getId, id).eq(PurReturn::getTenantId, tenantId).eq(PurReturn::getStatus, "pending")
                .set(PurReturn::getStatus, "completed").set(PurReturn::getApprovedBy, user.getUserId())
                .set(PurReturn::getApprovedByName, user.getName()).set(PurReturn::getApprovedAt, LocalDateTime.now())
                .set(PurReturn::getCompletedAt, LocalDateTime.now()));
        if (rows == 0) throw BizException.conflict("仅待审批的采购退货单可以审批，请刷新后重试");
        OrgWarehouse wh = requireWarehouse(tenantId, ret.getWarehouseId());
        List<PurReturnItem> items = returnItemMapper.selectList(new LambdaQueryWrapper<PurReturnItem>()
                .eq(PurReturnItem::getTenantId, tenantId).eq(PurReturnItem::getReturnId, id).orderByAsc(PurReturnItem::getSkuId));
        for (PurReturnItem item : items) {
            ProdSku sku = skuMapper.selectById(item.getSkuId());
            if (sku == null) throw BizException.business("退货商品不存在：" + item.getSkuName());
            // 退货出库按当前移动加权平均成本结转，保证库存成本口径一致
            stockService.applyChange(tenantId, wh, sku, item.getQty().negate(), "purchase_return", ret.getReturnNo(), null,
                    user.getUserId(), user.getName(), "采购退货给供应商");
        }
        notifyResult(tenantId, ret.getStoreId(), ret.getCreatedBy(), "采购退货单", ret.getReturnNo(), "通过", user.getName(), "purchase_return", id);
        return returnDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public ReturnDetailVO rejectReturn(Long id, String reason) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        PurReturn ret = requireReturn(id);
        storeScope.requireStore(ret.getStoreId());
        int rows = returnMapper.update(null, new LambdaUpdateWrapper<PurReturn>()
                .eq(PurReturn::getId, id).eq(PurReturn::getTenantId, tenantId).eq(PurReturn::getStatus, "pending")
                .set(PurReturn::getStatus, "rejected").set(PurReturn::getRejectReason, reason)
                .set(PurReturn::getApprovedByName, user.getName()).set(PurReturn::getApprovedAt, LocalDateTime.now()));
        if (rows == 0) throw BizException.conflict("仅待审批的采购退货单可以驳回，请刷新后重试");
        notifyResult(tenantId, ret.getStoreId(), ret.getCreatedBy(), "采购退货单", ret.getReturnNo(), "驳回", user.getName(), "purchase_return", id);
        return returnDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancelReturn(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        PurReturn ret = requireReturn(id);
        storeScope.requireStore(ret.getStoreId());
        int rows = returnMapper.update(null, new LambdaUpdateWrapper<PurReturn>()
                .eq(PurReturn::getId, id).eq(PurReturn::getTenantId, tenantId).eq(PurReturn::getStatus, "pending")
                .set(PurReturn::getStatus, "cancelled"));
        if (rows == 0) throw BizException.conflict("仅待审批的采购退货单可以取消");
    }

    // ==================== 导出 ====================

    public String exportOrdersCsv(Long storeId, Long supplierId, String status, String keyword, LocalDate startDate, LocalDate endDate) {
        PageQuery all = new PageQuery();
        all.setPage(1);
        all.setPageSize(200);
        PageResult<OrderVO> page = listOrders(storeId, supplierId, status, keyword, startDate, endDate, all);
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(CsvUtil.line("采购单号", "门店", "仓库", "供应商", "状态", "总数量", "总金额", "来源", "创建人", "创建时间", "审批人", "审批时间", "备注"));
        for (OrderVO o : page.items()) {
            sb.append(CsvUtil.line(o.orderNo(), o.storeName(), o.warehouseName(), o.supplierName(),
                    ORDER_STATUS_LABEL.getOrDefault(o.status(), o.status()), o.totalQty(), o.totalAmount(),
                    "ai_replenish".equals(o.source()) ? "AI 补货" : "手工创建", o.createdByName(),
                    o.createdAt(), o.approvedByName(), o.approvedAt(), o.remark()));
        }
        return sb.toString();
    }

    // ==================== 内部辅助 ====================

    private List<Long> storeServiceAllowed(Long storeId) {
        List<Long> accessible = storeScope.accessibleStoreIds();
        if (storeId != null) {
            storeScope.requireStore(storeId);
            return List.of(storeId);
        }
        return accessible;
    }

    private OrgWarehouse requireWarehouse(Long tenantId, Long warehouseId) {
        OrgWarehouse wh = warehouseMapper.selectById(warehouseId);
        if (wh == null || !tenantId.equals(wh.getTenantId())) throw BizException.badRequest("仓库不存在");
        storeScope.requireStore(wh.getStoreId());
        return wh;
    }

    private PurSupplier requireSupplier(Long tenantId, Long supplierId) {
        PurSupplier s = supplierMapper.selectById(supplierId);
        if (s == null || !tenantId.equals(s.getTenantId())) throw BizException.badRequest("供应商不存在");
        if (!"active".equals(s.getStatus())) throw BizException.business("供应商已停用");
        return s;
    }

    private PurOrder requireOrder(Long id) {
        PurOrder o = orderMapper.selectById(id);
        if (o == null || !AuthContext.requireTenantId().equals(o.getTenantId())) throw BizException.notFound("采购单不存在");
        return o;
    }

    private String statusOf(Long id) {
        PurOrder o = orderMapper.selectById(id);
        return o == null ? null : o.getStatus();
    }

    private PurReturn requireReturn(Long id) {
        PurReturn r = returnMapper.selectById(id);
        if (r == null || !AuthContext.requireTenantId().equals(r.getTenantId())) throw BizException.notFound("采购退货单不存在");
        return r;
    }

    private void notifyResult(Long tenantId, Long storeId, Long userId, String bizType, String bizNo, String result, String reviewer,
                              String refType, Long refId) {
        if (userId == null) return;
        try {
            Map<String, String> vars = new HashMap<>();
            vars.put("bizType", bizType);
            vars.put("bizNo", bizNo);
            vars.put("result", result);
            vars.put("reviewer", reviewer == null ? "审批人" : reviewer);
            notificationService.notifyUsers(tenantId, storeId, List.of(userId), "approval_result", vars, refType, refId);
        } catch (Exception ignored) {
        }
    }

    private OrderVO toOrderVO(PurOrder o, List<PurOrderItem> items) {
        OrgStore store = storeMapper.selectById(o.getStoreId());
        OrgWarehouse wh = warehouseMapper.selectById(o.getWarehouseId());
        PurSupplier sup = supplierMapper.selectById(o.getSupplierId());
        List<PurOrderItem> its = items != null ? items : orderItemMapper.selectList(new LambdaQueryWrapper<PurOrderItem>()
                .eq(PurOrderItem::getTenantId, o.getTenantId()).eq(PurOrderItem::getOrderId, o.getId()));
        BigDecimal received = its.stream().map(i -> NumUtil.nz(i.getReceivedQty())).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new OrderVO(o.getId(), o.getOrderNo(), o.getStoreId(), store == null ? null : store.getName(), o.getWarehouseId(),
                wh == null ? null : wh.getName(), o.getSupplierId(), sup == null ? null : sup.getName(), o.getStatus(), o.getTotalQty(),
                o.getTotalAmount(), o.getRemark(), o.getSource(), o.getCreatedByName(), o.getSubmittedAt(), o.getApprovedByName(),
                o.getApprovedAt(), o.getRejectReason(), o.getCompletedAt(), o.getCreatedAt(), its.size(), received);
    }

    private ReceiptVO toReceiptVO(PurReceipt r) {
        OrgStore store = storeMapper.selectById(r.getStoreId());
        OrgWarehouse wh = warehouseMapper.selectById(r.getWarehouseId());
        int cnt = Math.toIntExact(receiptItemMapper.selectCount(new LambdaQueryWrapper<PurReceiptItem>()
                .eq(PurReceiptItem::getTenantId, r.getTenantId()).eq(PurReceiptItem::getReceiptId, r.getId())));
        return new ReceiptVO(r.getId(), r.getReceiptNo(), r.getOrderId(), r.getStoreId(), store == null ? null : store.getName(),
                r.getWarehouseId(), wh == null ? null : wh.getName(), r.getReceivedByName(), r.getReceivedAt(), r.getTotalQty(),
                r.getTotalAmount(), r.getRemark(), cnt);
    }

    private ReturnVO toReturnVO(PurReturn r) {
        OrgStore store = storeMapper.selectById(r.getStoreId());
        OrgWarehouse wh = warehouseMapper.selectById(r.getWarehouseId());
        PurSupplier sup = supplierMapper.selectById(r.getSupplierId());
        PurOrder order = r.getOrderId() == null ? null : orderMapper.selectById(r.getOrderId());
        int cnt = Math.toIntExact(returnItemMapper.selectCount(new LambdaQueryWrapper<PurReturnItem>()
                .eq(PurReturnItem::getTenantId, r.getTenantId()).eq(PurReturnItem::getReturnId, r.getId())));
        return new ReturnVO(r.getId(), r.getReturnNo(), r.getStoreId(), store == null ? null : store.getName(), r.getWarehouseId(),
                wh == null ? null : wh.getName(), r.getSupplierId(), sup == null ? null : sup.getName(), r.getOrderId(),
                order == null ? null : order.getOrderNo(), r.getStatus(), r.getTotalQty(), r.getTotalAmount(), r.getReason(),
                r.getCreatedByName(), r.getApprovedByName(), r.getApprovedAt(), r.getRejectReason(), r.getCompletedAt(),
                r.getCreatedAt(), cnt);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
