package com.storepilot.modules.org.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.common.security.StoreScopeService;
import com.storepilot.modules.inventory.entity.InvStock;
import com.storepilot.modules.inventory.mapper.InvStockMapper;
import com.storepilot.modules.org.dto.OrgDtos.*;
import com.storepilot.modules.org.entity.OrgDepartment;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.entity.OrgWarehouse;
import com.storepilot.modules.org.mapper.OrgDepartmentMapper;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.org.mapper.OrgWarehouseMapper;
import com.storepilot.modules.tenant.service.TenantService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrgService {

    private final OrgStoreMapper storeMapper;
    private final OrgWarehouseMapper warehouseMapper;
    private final OrgDepartmentMapper departmentMapper;
    private final InvStockMapper stockMapper;
    private final TenantService tenantService;
    private final StoreScopeService storeScope;
    private final com.storepilot.common.security.AuthUserService authUserService;

    public PageResult<StoreVO> listStores(String keyword, String status, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<OrgStore> qw = new LambdaQueryWrapper<OrgStore>()
                .eq(OrgStore::getTenantId, tenantId)
                .and(keyword != null && !keyword.isBlank(), w -> w.like(OrgStore::getName, keyword.trim()).or().like(OrgStore::getCode, keyword.trim()))
                .eq(status != null && !status.isBlank(), OrgStore::getStatus, status)
                .orderByDesc(OrgStore::getIsMain).orderByAsc(OrgStore::getId);
        Page<OrgStore> p = storeMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        List<WarehouseVO> allWh = warehouseMapper.selectList(new LambdaQueryWrapper<OrgWarehouse>()
                .eq(OrgWarehouse::getTenantId, tenantId).orderByAsc(OrgWarehouse::getId))
                .stream().map(w -> toWhVO(w, null)).toList();
        Map<Long, List<WarehouseVO>> byStore = allWh.stream().collect(Collectors.groupingBy(WarehouseVO::storeId));
        Map<Long, String> storeNames = storeMapper.selectList(new LambdaQueryWrapper<OrgStore>().eq(OrgStore::getTenantId, tenantId))
                .stream().collect(Collectors.toMap(OrgStore::getId, OrgStore::getName));
        List<StoreVO> items = p.getRecords().stream().map(s -> toStoreVO(s, byStore.getOrDefault(s.getId(), List.of()).stream()
                .map(w -> new WarehouseVO(w.id(), w.storeId(), storeNames.get(w.storeId()), w.code(), w.name(), w.type(), w.status(), w.remark(), w.createdAt())).toList())).toList();
        return PageResult.of(items, p.getTotal(), p.getCurrent(), p.getSize());
    }

    @Transactional(rollbackFor = Exception.class)
    public StoreVO createStore(StoreReq req) {
        Long tenantId = AuthContext.requireTenantId();
        tenantService.assertCanAddStore(tenantId);
        String code = req.code().trim().toUpperCase();
        if (storeMapper.selectCount(new LambdaQueryWrapper<OrgStore>().eq(OrgStore::getTenantId, tenantId).eq(OrgStore::getCode, code)) > 0) {
            throw BizException.conflict("门店编码已存在");
        }
        boolean first = storeMapper.selectCount(new LambdaQueryWrapper<OrgStore>().eq(OrgStore::getTenantId, tenantId)) == 0;
        boolean isMain = Boolean.TRUE.equals(req.isMain()) || first;
        if (isMain) clearMain(tenantId);
        OrgStore s = new OrgStore();
        s.setTenantId(tenantId);
        s.setCode(code);
        s.setName(req.name().trim());
        s.setAddress(req.address());
        s.setPhone(req.phone());
        s.setManagerName(req.managerName());
        s.setBusinessHours(req.businessHours());
        s.setStatus(req.status() == null ? "active" : req.status());
        s.setIsMain(isMain);
        s.setOpenedAt(req.openedAt());
        s.setRemark(req.remark());
        storeMapper.insert(s);

        OrgWarehouse wh = new OrgWarehouse();
        wh.setTenantId(tenantId);
        wh.setStoreId(s.getId());
        wh.setCode("WH" + String.format("%03d", s.getId() % 1000) + "S");
        wh.setName("门店仓");
        wh.setType("store");
        wh.setStatus("active");
        warehouseMapper.insert(wh);
        // 新建门店后清除租户用户缓存，使新门店立即出现在已登录用户的授权门店范围内
        authUserService.evictTenant(tenantId);
        return toStoreVO(s, List.of(toWhVO(wh, s.getName())));
    }

    @Transactional(rollbackFor = Exception.class)
    public StoreVO updateStore(Long id, StoreReq req) {
        Long tenantId = AuthContext.requireTenantId();
        OrgStore s = requireStore(id);
        String code = req.code().trim().toUpperCase();
        Long dup = storeMapper.selectCount(new LambdaQueryWrapper<OrgStore>().eq(OrgStore::getTenantId, tenantId)
                .eq(OrgStore::getCode, code).ne(OrgStore::getId, id));
        if (dup > 0) throw BizException.conflict("门店编码已存在");
        if (Boolean.TRUE.equals(req.isMain()) && !Boolean.TRUE.equals(s.getIsMain())) clearMain(tenantId);
        s.setCode(code);
        s.setName(req.name().trim());
        s.setAddress(req.address());
        s.setPhone(req.phone());
        s.setManagerName(req.managerName());
        s.setBusinessHours(req.businessHours());
        if (req.status() != null) s.setStatus(req.status());
        if (req.isMain() != null) s.setIsMain(req.isMain());
        s.setOpenedAt(req.openedAt());
        s.setRemark(req.remark());
        storeMapper.updateById(s);
        authUserService.evictTenant(tenantId);
        return toStoreVO(s, warehousesOf(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public StoreVO changeStoreStatus(Long id, String status) {
        if (!"active".equals(status) && !"disabled".equals(status)) throw BizException.badRequest("状态不合法");
        OrgStore s = requireStore(id);
        s.setStatus(status);
        storeMapper.updateById(s);
        // 门店启停会影响用户可访问门店范围，清除该租户用户会话缓存
        authUserService.evictTenant(s.getTenantId());
        return toStoreVO(s, warehousesOf(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteStore(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        OrgStore s = requireStore(id);
        if (Boolean.TRUE.equals(s.getIsMain())) throw BizException.business("主门店不能删除");
        long stockRows = stockMapper.selectCount(new LambdaQueryWrapper<InvStock>()
                .eq(InvStock::getTenantId, tenantId).eq(InvStock::getStoreId, id).ne(InvStock::getQty, BigDecimal.ZERO));
        if (stockRows > 0) throw BizException.business("该门店仍有库存，无法删除");
        storeMapper.deleteById(id);
        warehouseMapper.delete(new LambdaQueryWrapper<OrgWarehouse>().eq(OrgWarehouse::getTenantId, tenantId).eq(OrgWarehouse::getStoreId, id));
        authUserService.evictTenant(tenantId);
    }

    private void clearMain(Long tenantId) {
        storeMapper.update(null, new LambdaUpdateWrapper<OrgStore>()
                .eq(OrgStore::getTenantId, tenantId).eq(OrgStore::getIsMain, true).set(OrgStore::getIsMain, false));
    }

    public OrgStore requireStore(Long id) {
        OrgStore s = storeMapper.selectById(id);
        if (s == null) throw BizException.notFound("门店不存在");
        return s;
    }

    public PageResult<WarehouseVO> listWarehousesAll(String keyword, Long storeId, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = storeScope.accessibleStoreIds();
        if (allowed.isEmpty()) return PageResult.of(List.of(), 0, pq.safePage(), pq.safePageSize());
        LambdaQueryWrapper<OrgWarehouse> qw = new LambdaQueryWrapper<OrgWarehouse>()
                .eq(OrgWarehouse::getTenantId, tenantId)
                .in(OrgWarehouse::getStoreId, allowed)
                .eq(storeId != null, OrgWarehouse::getStoreId, storeId)
                .and(keyword != null && !keyword.isBlank(), w -> w.like(OrgWarehouse::getName, keyword.trim()).or().like(OrgWarehouse::getCode, keyword.trim()))
                .orderByAsc(OrgWarehouse::getStoreId).orderByAsc(OrgWarehouse::getId);
        Page<OrgWarehouse> p = warehouseMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        Map<Long, String> storeNames = storeMapper.selectList(new LambdaQueryWrapper<OrgStore>().eq(OrgStore::getTenantId, tenantId))
                .stream().collect(Collectors.toMap(OrgStore::getId, OrgStore::getName));
        List<WarehouseVO> items = p.getRecords().stream().map(w -> toWhVO(w, storeNames.get(w.getStoreId()))).toList();
        return PageResult.of(items, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 下拉选择用：当前用户可访问门店的仓库列表 */
    public List<WarehouseVO> warehousesForSelect(Long storeId) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> allowed = storeScope.accessibleStoreIds();
        if (allowed.isEmpty()) return List.of();
        if (storeId != null) storeScope.requireStore(storeId);
        List<OrgWarehouse> list = warehouseMapper.selectList(new LambdaQueryWrapper<OrgWarehouse>()
                .eq(OrgWarehouse::getTenantId, tenantId).eq(OrgWarehouse::getStatus, "active")
                .in(OrgWarehouse::getStoreId, allowed)
                .eq(storeId != null, OrgWarehouse::getStoreId, storeId)
                .orderByAsc(OrgWarehouse::getStoreId).orderByAsc(OrgWarehouse::getId));
        Map<Long, String> storeNames = storeMapper.selectList(new LambdaQueryWrapper<OrgStore>().eq(OrgStore::getTenantId, tenantId))
                .stream().collect(Collectors.toMap(OrgStore::getId, OrgStore::getName));
        return list.stream().map(w -> toWhVO(w, storeNames.get(w.getStoreId()))).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public WarehouseVO createWarehouse(WarehouseReq req) {
        Long tenantId = AuthContext.requireTenantId();
        OrgStore store = requireStore(req.storeId());
        String code = req.code().trim().toUpperCase();
        if (warehouseMapper.selectCount(new LambdaQueryWrapper<OrgWarehouse>().eq(OrgWarehouse::getTenantId, tenantId).eq(OrgWarehouse::getCode, code)) > 0) {
            throw BizException.conflict("仓库编码已存在");
        }
        OrgWarehouse w = new OrgWarehouse();
        w.setTenantId(tenantId);
        w.setStoreId(store.getId());
        w.setCode(code);
        w.setName(req.name().trim());
        w.setType(req.type() == null ? "store" : req.type());
        w.setStatus(req.status() == null ? "active" : req.status());
        w.setRemark(req.remark());
        warehouseMapper.insert(w);
        return toWhVO(w, store.getName());
    }

    @Transactional(rollbackFor = Exception.class)
    public WarehouseVO updateWarehouse(Long id, WarehouseReq req) {
        Long tenantId = AuthContext.requireTenantId();
        OrgWarehouse w = requireWarehouse(id);
        OrgStore store = requireStore(req.storeId());
        String code = req.code().trim().toUpperCase();
        if (warehouseMapper.selectCount(new LambdaQueryWrapper<OrgWarehouse>().eq(OrgWarehouse::getTenantId, tenantId)
                .eq(OrgWarehouse::getCode, code).ne(OrgWarehouse::getId, id)) > 0) {
            throw BizException.conflict("仓库编码已存在");
        }
        if (!w.getStoreId().equals(req.storeId())) {
            long stock = stockMapper.selectCount(new LambdaQueryWrapper<InvStock>()
                    .eq(InvStock::getTenantId, tenantId).eq(InvStock::getWarehouseId, id).ne(InvStock::getQty, BigDecimal.ZERO));
            if (stock > 0) throw BizException.business("仓库存在库存，不能变更所属门店");
        }
        w.setCode(code);
        w.setName(req.name().trim());
        w.setStoreId(req.storeId());
        if (req.type() != null) w.setType(req.type());
        if (req.status() != null) w.setStatus(req.status());
        w.setRemark(req.remark());
        warehouseMapper.updateById(w);
        return toWhVO(w, store.getName());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteWarehouse(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        OrgWarehouse w = requireWarehouse(id);
        long stock = stockMapper.selectCount(new LambdaQueryWrapper<InvStock>()
                .eq(InvStock::getTenantId, tenantId).eq(InvStock::getWarehouseId, id).ne(InvStock::getQty, BigDecimal.ZERO));
        if (stock > 0) throw BizException.business("仓库仍有库存，无法删除");
        long whCount = warehouseMapper.selectCount(new LambdaQueryWrapper<OrgWarehouse>()
                .eq(OrgWarehouse::getTenantId, tenantId).eq(OrgWarehouse::getStoreId, w.getStoreId()));
        if (whCount <= 1) throw BizException.business("每个门店至少保留一个仓库");
        warehouseMapper.deleteById(id);
    }

    public OrgWarehouse requireWarehouse(Long id) {
        OrgWarehouse w = warehouseMapper.selectById(id);
        if (w == null) throw BizException.notFound("仓库不存在");
        return w;
    }

    public List<DepartmentVO> listDepartments() {
        Long tenantId = AuthContext.requireTenantId();
        return departmentMapper.selectList(new LambdaQueryWrapper<OrgDepartment>()
                        .eq(OrgDepartment::getTenantId, tenantId).orderByAsc(OrgDepartment::getSort).orderByAsc(OrgDepartment::getId))
                .stream().map(d -> new DepartmentVO(d.getId(), d.getName(), d.getParentId(), d.getSort(), d.getCreatedAt())).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public DepartmentVO saveDepartment(Long id, DepartmentReq req) {
        Long tenantId = AuthContext.requireTenantId();
        OrgDepartment d = id == null ? new OrgDepartment() : departmentMapper.selectById(id);
        if (d == null) throw BizException.notFound("部门不存在");
        d.setTenantId(tenantId);
        d.setName(req.name().trim());
        d.setParentId(req.parentId());
        d.setSort(req.sort() == null ? 0 : req.sort());
        if (id == null) departmentMapper.insert(d); else departmentMapper.updateById(d);
        return new DepartmentVO(d.getId(), d.getName(), d.getParentId(), d.getSort(), d.getCreatedAt());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteDepartment(Long id) {
        departmentMapper.deleteById(id);
    }

    private List<WarehouseVO> warehousesOf(Long storeId) {
        OrgStore store = storeMapper.selectById(storeId);
        return warehouseMapper.selectList(new LambdaQueryWrapper<OrgWarehouse>()
                        .eq(OrgWarehouse::getTenantId, AuthContext.requireTenantId()).eq(OrgWarehouse::getStoreId, storeId))
                .stream().map(w -> toWhVO(w, store == null ? null : store.getName())).toList();
    }

    private StoreVO toStoreVO(OrgStore s, List<WarehouseVO> warehouses) {
        return new StoreVO(s.getId(), s.getCode(), s.getName(), s.getAddress(), s.getPhone(), s.getManagerName(),
                s.getBusinessHours(), s.getStatus(), s.getIsMain(), s.getOpenedAt(), s.getRemark(), s.getCreatedAt(), warehouses);
    }

    private WarehouseVO toWhVO(OrgWarehouse w, String storeName) {
        return new WarehouseVO(w.getId(), w.getStoreId(), storeName, w.getCode(), w.getName(), w.getType(), w.getStatus(),
                w.getRemark(), w.getCreatedAt());
    }
}
