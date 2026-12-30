package com.storepilot.modules.product.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.util.CsvUtil;
import com.storepilot.common.util.JsonUtil;
import com.storepilot.modules.inventory.entity.*;
import com.storepilot.modules.inventory.mapper.*;
import com.storepilot.modules.product.dto.ProductDtos.*;
import com.storepilot.modules.product.entity.*;
import com.storepilot.modules.product.mapper.*;
import com.storepilot.modules.purchase.entity.PurOrderItem;
import com.storepilot.modules.purchase.entity.PurSupplier;
import com.storepilot.modules.purchase.mapper.PurOrderItemMapper;
import com.storepilot.modules.purchase.mapper.PurSupplierMapper;
import com.storepilot.modules.sales.entity.SaleOrderItem;
import com.storepilot.modules.sales.mapper.SaleOrderItemMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProdCategoryMapper categoryMapper;
    private final ProdBrandMapper brandMapper;
    private final ProdSpuMapper spuMapper;
    private final ProdSkuMapper skuMapper;
    private final ProdBarcodeMapper barcodeMapper;
    private final PurSupplierMapper supplierMapper;
    private final PurOrderItemMapper purOrderItemMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final InvStockMapper invStockMapper;
    private final InvStockLogMapper invStockLogMapper;
    private final InvStocktakeItemMapper stocktakeItemMapper;
    private final InvTransferItemMapper transferItemMapper;
    private final InvAdjustmentItemMapper adjustmentItemMapper;
    private final TransactionTemplate transactionTemplate;

    // ==================== 分类 ====================

    public List<CategoryVO> categoryTree() {
        Long tenantId = AuthContext.requireTenantId();
        List<ProdCategory> all = categoryMapper.selectList(new LambdaQueryWrapper<ProdCategory>()
                .eq(ProdCategory::getTenantId, tenantId).orderByAsc(ProdCategory::getSort).orderByAsc(ProdCategory::getId));
        Map<Long, Long> counts = spuMapper.selectList(new LambdaQueryWrapper<ProdSpu>().eq(ProdSpu::getTenantId, tenantId))
                .stream().collect(Collectors.groupingBy(ProdSpu::getCategoryId, Collectors.counting()));
        Set<Long> ids = all.stream().map(ProdCategory::getId).collect(Collectors.toSet());
        Map<Long, List<ProdCategory>> children = new LinkedHashMap<>();
        List<ProdCategory> roots = new ArrayList<>();
        for (ProdCategory c : all) {
            if (c.getParentId() == null || !ids.contains(c.getParentId())) roots.add(c);
            else children.computeIfAbsent(c.getParentId(), k -> new ArrayList<>()).add(c);
        }
        return roots.stream().map(r -> buildCategoryNode(r, children, counts)).toList();
    }

    private CategoryVO buildCategoryNode(ProdCategory c, Map<Long, List<ProdCategory>> children, Map<Long, Long> counts) {
        List<CategoryVO> childVOs = children.getOrDefault(c.getId(), List.of()).stream().map(ch -> buildCategoryNode(ch, children, counts)).toList();
        return new CategoryVO(c.getId(), c.getName(), c.getParentId(), c.getCode(), c.getSort(), c.getStatus(),
                counts.getOrDefault(c.getId(), 0L), childVOs);
    }

    public List<CategoryVO> categoryFlat() {
        Long tenantId = AuthContext.requireTenantId();
        return categoryMapper.selectList(new LambdaQueryWrapper<ProdCategory>().eq(ProdCategory::getTenantId, tenantId)
                        .orderByAsc(ProdCategory::getSort).orderByAsc(ProdCategory::getId))
                .stream().map(c -> new CategoryVO(c.getId(), c.getName(), c.getParentId(), c.getCode(), c.getSort(), c.getStatus(), 0, List.of())).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public CategoryVO saveCategory(Long id, CategoryReq req) {
        Long tenantId = AuthContext.requireTenantId();
        if (req.parentId() != null) {
            ProdCategory parent = categoryMapper.selectById(req.parentId());
            if (parent == null || !tenantId.equals(parent.getTenantId())) throw BizException.badRequest("上级分类不存在");
            if (id != null) {
                if (id.equals(req.parentId())) throw BizException.badRequest("上级分类不能是自身");
                Long cur = parent.getParentId();
                int guard = 0;
                while (cur != null && guard++ < 50) {
                    if (cur.equals(id)) throw BizException.badRequest("不能将分类移动到其子分类下");
                    ProdCategory p = categoryMapper.selectById(cur);
                    cur = p == null ? null : p.getParentId();
                }
            }
        }
        ProdCategory c = id == null ? new ProdCategory() : categoryMapper.selectById(id);
        if (c == null || (id != null && !tenantId.equals(c.getTenantId()))) throw BizException.notFound("分类不存在");
        c.setTenantId(tenantId);
        c.setName(req.name().trim());
        c.setParentId(req.parentId());
        c.setCode(req.code());
        c.setSort(req.sort() == null ? 0 : req.sort());
        c.setStatus(req.status() == null ? "active" : req.status());
        if (id == null) categoryMapper.insert(c); else categoryMapper.updateById(c);
        return new CategoryVO(c.getId(), c.getName(), c.getParentId(), c.getCode(), c.getSort(), c.getStatus(), 0, List.of());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteCategory(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        ProdCategory c = categoryMapper.selectById(id);
        if (c == null || !tenantId.equals(c.getTenantId())) throw BizException.notFound("分类不存在");
        if (categoryMapper.selectCount(new LambdaQueryWrapper<ProdCategory>().eq(ProdCategory::getTenantId, tenantId).eq(ProdCategory::getParentId, id)) > 0) {
            throw BizException.business("该分类下存在子分类，请先删除子分类");
        }
        if (spuMapper.selectCount(new LambdaQueryWrapper<ProdSpu>().eq(ProdSpu::getTenantId, tenantId).eq(ProdSpu::getCategoryId, id)) > 0) {
            throw BizException.business("该分类下存在商品，无法删除");
        }
        categoryMapper.deleteById(id);
    }

    // ==================== 品牌 ====================

    public List<BrandVO> listBrands() {
        Long tenantId = AuthContext.requireTenantId();
        Map<Long, Long> counts = spuMapper.selectList(new LambdaQueryWrapper<ProdSpu>().eq(ProdSpu::getTenantId, tenantId))
                .stream().filter(s -> s.getBrandId() != null).collect(Collectors.groupingBy(ProdSpu::getBrandId, Collectors.counting()));
        return brandMapper.selectList(new LambdaQueryWrapper<ProdBrand>().eq(ProdBrand::getTenantId, tenantId).orderByAsc(ProdBrand::getId))
                .stream().map(b -> new BrandVO(b.getId(), b.getName(), b.getLogoUrl(), b.getStatus(), b.getRemark(),
                        counts.getOrDefault(b.getId(), 0L), b.getCreatedAt())).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public BrandVO saveBrand(Long id, BrandReq req) {
        Long tenantId = AuthContext.requireTenantId();
        Long dup = brandMapper.selectCount(new LambdaQueryWrapper<ProdBrand>().eq(ProdBrand::getTenantId, tenantId)
                .eq(ProdBrand::getName, req.name().trim()).ne(id != null, ProdBrand::getId, id));
        if (dup > 0) throw BizException.conflict("品牌名称已存在");
        ProdBrand b = id == null ? new ProdBrand() : brandMapper.selectById(id);
        if (b == null || (id != null && !tenantId.equals(b.getTenantId()))) throw BizException.notFound("品牌不存在");
        b.setTenantId(tenantId);
        b.setName(req.name().trim());
        b.setLogoUrl(req.logoUrl());
        b.setStatus(req.status() == null ? "active" : req.status());
        b.setRemark(req.remark());
        if (id == null) brandMapper.insert(b); else brandMapper.updateById(b);
        return new BrandVO(b.getId(), b.getName(), b.getLogoUrl(), b.getStatus(), b.getRemark(), 0, b.getCreatedAt());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteBrand(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        ProdBrand b = brandMapper.selectById(id);
        if (b == null || !tenantId.equals(b.getTenantId())) throw BizException.notFound("品牌不存在");
        if (spuMapper.selectCount(new LambdaQueryWrapper<ProdSpu>().eq(ProdSpu::getTenantId, tenantId).eq(ProdSpu::getBrandId, id)) > 0) {
            throw BizException.business("该品牌下存在商品，无法删除");
        }
        brandMapper.deleteById(id);
    }

    // ==================== 商品 SPU / SKU ====================

    public PageResult<SpuListVO> listSpus(String keyword, Long categoryId, Long brandId, String status, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        List<Long> categoryIds = null;
        if (categoryId != null) {
            categoryIds = collectCategoryIds(tenantId, categoryId);
        }
        LambdaQueryWrapper<ProdSpu> qw = new LambdaQueryWrapper<ProdSpu>()
                .eq(ProdSpu::getTenantId, tenantId)
                .in(categoryIds != null, ProdSpu::getCategoryId, categoryIds == null ? List.of() : categoryIds)
                .eq(brandId != null, ProdSpu::getBrandId, brandId)
                .eq(status != null && !status.isBlank(), ProdSpu::getStatus, status)
                .orderByDesc(ProdSpu::getId);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            // 支持按商品名称/编码或 SKU 条码搜索
            List<Long> skuSpuIds = skuMapper.selectList(new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, tenantId)
                            .and(w -> w.like(ProdSku::getPrimaryBarcode, kw).or().like(ProdSku::getCode, kw).or().like(ProdSku::getName, kw)))
                    .stream().map(ProdSku::getSpuId).distinct().toList();
            List<Long> barcodeSkuIds = barcodeMapper.selectList(new LambdaQueryWrapper<ProdBarcode>().eq(ProdBarcode::getTenantId, tenantId)
                            .like(ProdBarcode::getBarcode, kw)).stream().map(ProdBarcode::getSkuId).toList();
            if (!barcodeSkuIds.isEmpty()) {
                List<Long> more = skuMapper.selectBatchIds(barcodeSkuIds).stream().map(ProdSku::getSpuId).toList();
                skuSpuIds = new ArrayList<>(skuSpuIds);
                skuSpuIds.addAll(more);
            }
            Set<Long> allSpuIds = new HashSet<>(skuSpuIds);
            qw.and(w -> {
                w.like(ProdSpu::getName, kw).or().like(ProdSpu::getCode, kw);
                if (!allSpuIds.isEmpty()) w.or().in(ProdSpu::getId, allSpuIds);
            });
        }
        Page<ProdSpu> p = spuMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), qw);
        return PageResult.of(p.getRecords().stream().map(this::toSpuListVO).toList(), p.getTotal(), p.getCurrent(), p.getSize());
    }

    private List<Long> collectCategoryIds(Long tenantId, Long rootId) {
        List<ProdCategory> all = categoryMapper.selectList(new LambdaQueryWrapper<ProdCategory>().eq(ProdCategory::getTenantId, tenantId));
        Set<Long> result = new LinkedHashSet<>();
        result.add(rootId);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (ProdCategory c : all) {
                if (c.getParentId() != null && result.contains(c.getParentId()) && result.add(c.getId())) changed = true;
            }
        }
        return new ArrayList<>(result);
    }

    private SpuListVO toSpuListVO(ProdSpu s) {
        ProdCategory cat = categoryMapper.selectById(s.getCategoryId());
        ProdBrand brand = s.getBrandId() == null ? null : brandMapper.selectById(s.getBrandId());
        List<ProdSku> skus = skuMapper.selectList(new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, s.getTenantId()).eq(ProdSku::getSpuId, s.getId()));
        BigDecimal min = skus.stream().map(ProdSku::getSalePrice).filter(Objects::nonNull).min(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
        BigDecimal max = skus.stream().map(ProdSku::getSalePrice).filter(Objects::nonNull).max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
        return new SpuListVO(s.getId(), s.getCode(), s.getName(), s.getCategoryId(), cat == null ? null : cat.getName(),
                s.getBrandId(), brand == null ? null : brand.getName(), s.getUnit(), s.getStatus(), s.getIsWeighed(), skus.size(),
                min, max, toStringList(s.getImages()), s.getCreatedAt());
    }

    public SpuDetailVO getSpu(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        ProdSpu s = requireSpu(id);
        ProdCategory cat = categoryMapper.selectById(s.getCategoryId());
        ProdBrand brand = s.getBrandId() == null ? null : brandMapper.selectById(s.getBrandId());
        List<ProdSku> skus = skuMapper.selectList(new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, tenantId).eq(ProdSku::getSpuId, id).orderByAsc(ProdSku::getId));
        Map<Long, String> suppliers = supplierMapper.selectList(new LambdaQueryWrapper<PurSupplier>().eq(PurSupplier::getTenantId, tenantId))
                .stream().collect(Collectors.toMap(PurSupplier::getId, PurSupplier::getName));
        List<SkuVO> skuVOs = skus.stream().map(k -> {
            List<BarcodeVO> bars = barcodeMapper.selectList(new LambdaQueryWrapper<ProdBarcode>().eq(ProdBarcode::getTenantId, tenantId)
                            .eq(ProdBarcode::getSkuId, k.getId()).orderByDesc(ProdBarcode::getIsPrimary).orderByAsc(ProdBarcode::getId))
                    .stream().map(b -> new BarcodeVO(b.getId(), b.getBarcode(), b.getType(), b.getIsPrimary())).toList();
            return new SkuVO(k.getId(), k.getSpuId(), k.getCode(), k.getName(), JsonUtil.toList(k.getSpecs()), k.getPrimaryBarcode(),
                    k.getSalePrice(), k.getPurchasePrice(), k.getMemberPrice(), k.getUnit(), k.getIsWeighed(), k.getDefaultSupplierId(),
                    k.getDefaultSupplierId() == null ? null : suppliers.get(k.getDefaultSupplierId()), k.getStatus(), bars);
        }).toList();
        return new SpuDetailVO(s.getId(), s.getCode(), s.getName(), s.getCategoryId(), cat == null ? null : cat.getName(),
                s.getBrandId(), brand == null ? null : brand.getName(), s.getUnit(), s.getAuxUnit(), s.getUnitRatio(),
                s.getDescription(), toStringList(s.getImages()), s.getTaxRate(), s.getIsWeighed(), s.getStatus(),
                toStringList(s.getTags()), s.getCreatedAt(), s.getUpdatedAt(), skuVOs);
    }

    @Transactional(rollbackFor = Exception.class)
    public SpuDetailVO createSpu(SpuReq req) {
        Long tenantId = AuthContext.requireTenantId();
        validateSpuRefs(tenantId, req);
        if (spuMapper.selectCount(new LambdaQueryWrapper<ProdSpu>().eq(ProdSpu::getTenantId, tenantId).eq(ProdSpu::getCode, req.code().trim())) > 0) {
            throw BizException.conflict("商品编码已存在");
        }
        List<String> skuCodes = req.skus().stream().map(s -> s.code().trim()).toList();
        if (new HashSet<>(skuCodes).size() != skuCodes.size()) throw BizException.conflict("SKU 编码在请求中重复");
        if (skuMapper.selectCount(new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, tenantId).in(ProdSku::getCode, skuCodes)) > 0) {
            throw BizException.conflict("SKU 编码已存在");
        }
        List<String> allBarcodes = collectBarcodes(req.skus());
        assertBarcodesFree(tenantId, allBarcodes, Set.of());

        ProdSpu spu = new ProdSpu();
        spu.setTenantId(tenantId);
        spu.setCode(req.code().trim());
        spu.setName(req.name().trim());
        spu.setCategoryId(req.categoryId());
        spu.setBrandId(req.brandId());
        spu.setUnit(req.unit());
        spu.setAuxUnit(req.auxUnit());
        spu.setUnitRatio(req.unitRatio());
        spu.setDescription(req.description());
        spu.setImages(JsonUtil.toJson(req.images() == null ? List.of() : req.images()));
        spu.setTaxRate(req.taxRate() == null ? BigDecimal.ZERO : req.taxRate());
        spu.setIsWeighed(Boolean.TRUE.equals(req.isWeighed()));
        spu.setStatus(req.status() == null ? "active" : req.status());
        spu.setTags(JsonUtil.toJson(req.tags() == null ? List.of() : req.tags()));
        spu.setCreatedBy(AuthContext.userId());
        spuMapper.insert(spu);

        for (SkuReq sr : req.skus()) {
            insertSku(spu, sr, tenantId);
        }
        return getSpu(spu.getId());
    }

    private void insertSku(ProdSpu spu, SkuReq sr, Long tenantId) {
        ProdSku k = new ProdSku();
        k.setTenantId(tenantId);
        k.setSpuId(spu.getId());
        k.setCode(sr.code().trim());
        k.setName(sr.name().trim());
        k.setSpecs(JsonUtil.toJson(sr.specs() == null ? List.of() : sr.specs()));
        k.setPrimaryBarcode(blankToNull(sr.primaryBarcode()));
        k.setSalePrice(money(sr.salePrice()));
        k.setPurchasePrice(money(sr.purchasePrice()));
        k.setMemberPrice(sr.memberPrice() == null ? null : money(sr.memberPrice()));
        k.setUnit(sr.unit() == null || sr.unit().isBlank() ? spu.getUnit() : sr.unit());
        k.setIsWeighed(Boolean.TRUE.equals(sr.isWeighed()));
        k.setDefaultSupplierId(sr.defaultSupplierId());
        k.setStatus(sr.status() == null ? "active" : sr.status());
        skuMapper.insert(k);
        insertBarcodes(tenantId, k.getId(), k.getPrimaryBarcode(), sr.secondaryBarcodes());
    }

    private void insertBarcodes(Long tenantId, Long skuId, String primary, List<String> secondaries) {
        if (primary != null) {
            ProdBarcode b = new ProdBarcode();
            b.setTenantId(tenantId);
            b.setSkuId(skuId);
            b.setBarcode(primary);
            b.setType(primary.length() == 13 ? "international" : "custom");
            b.setIsPrimary(true);
            barcodeMapper.insert(b);
        }
        if (secondaries != null) {
            for (String code : secondaries.stream().map(this::blankToNull).filter(Objects::nonNull).distinct().toList()) {
                if (code.equals(primary)) continue;
                ProdBarcode b = new ProdBarcode();
                b.setTenantId(tenantId);
                b.setSkuId(skuId);
                b.setBarcode(code);
                b.setType(code.length() == 13 ? "international" : "custom");
                b.setIsPrimary(false);
                barcodeMapper.insert(b);
            }
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public SpuDetailVO updateSpu(Long id, SpuReq req) {
        Long tenantId = AuthContext.requireTenantId();
        ProdSpu spu = requireSpu(id);
        validateSpuRefs(tenantId, req);
        if (!spu.getCode().equals(req.code().trim()) && spuMapper.selectCount(new LambdaQueryWrapper<ProdSpu>()
                .eq(ProdSpu::getTenantId, tenantId).eq(ProdSpu::getCode, req.code().trim()).ne(ProdSpu::getId, id)) > 0) {
            throw BizException.conflict("商品编码已存在");
        }
        List<ProdSku> existing = skuMapper.selectList(new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, tenantId).eq(ProdSku::getSpuId, id));
        Map<Long, ProdSku> existMap = existing.stream().collect(Collectors.toMap(ProdSku::getId, k -> k));

        // SKU 编码重复检查
        List<String> reqCodes = req.skus().stream().map(s -> s.code().trim()).toList();
        if (new HashSet<>(reqCodes).size() != reqCodes.size()) throw BizException.conflict("SKU 编码在请求中重复");
        Set<Long> keepSkuIds = req.skus().stream().map(SkuReq::id).filter(Objects::nonNull).collect(Collectors.toSet());
        for (SkuReq sr : req.skus()) {
            if (sr.id() != null && !existMap.containsKey(sr.id())) throw BizException.badRequest("SKU 不属于该商品");
            if (skuMapper.selectCount(new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, tenantId)
                    .eq(ProdSku::getCode, sr.code().trim()).ne(sr.id() != null, ProdSku::getId, sr.id())) > 0) {
                throw BizException.conflict("SKU 编码已存在：" + sr.code());
            }
        }
        // 条码唯一性（排除本商品保留的 SKU）
        List<String> allBarcodes = collectBarcodes(req.skus());
        assertBarcodesFree(tenantId, allBarcodes, keepSkuIds);

        spu.setCode(req.code().trim());
        spu.setName(req.name().trim());
        spu.setCategoryId(req.categoryId());
        spu.setBrandId(req.brandId());
        spu.setUnit(req.unit());
        spu.setAuxUnit(req.auxUnit());
        spu.setUnitRatio(req.unitRatio());
        spu.setDescription(req.description());
        spu.setImages(JsonUtil.toJson(req.images() == null ? List.of() : req.images()));
        spu.setTaxRate(req.taxRate() == null ? BigDecimal.ZERO : req.taxRate());
        spu.setIsWeighed(Boolean.TRUE.equals(req.isWeighed()));
        if (req.status() != null) spu.setStatus(req.status());
        spu.setTags(JsonUtil.toJson(req.tags() == null ? List.of() : req.tags()));
        spuMapper.updateById(spu);

        // 删除被移除的 SKU
        for (ProdSku old : existing) {
            if (!keepSkuIds.contains(old.getId())) {
                if (skuReferenced(tenantId, old.getId())) {
                    throw BizException.business("SKU【" + old.getName() + "】已被库存或业务单据引用，无法删除，请改为停用");
                }
                barcodeMapper.delete(new LambdaQueryWrapper<ProdBarcode>().eq(ProdBarcode::getTenantId, tenantId).eq(ProdBarcode::getSkuId, old.getId()));
                skuMapper.deleteById(old.getId());
            }
        }
        // 更新 / 新增
        for (SkuReq sr : req.skus()) {
            if (sr.id() == null) {
                insertSku(spu, sr, tenantId);
            } else {
                ProdSku k = existMap.get(sr.id());
                k.setCode(sr.code().trim());
                k.setName(sr.name().trim());
                k.setSpecs(JsonUtil.toJson(sr.specs() == null ? List.of() : sr.specs()));
                k.setPrimaryBarcode(blankToNull(sr.primaryBarcode()));
                k.setSalePrice(money(sr.salePrice()));
                k.setPurchasePrice(money(sr.purchasePrice()));
                k.setMemberPrice(sr.memberPrice() == null ? null : money(sr.memberPrice()));
                k.setUnit(sr.unit() == null || sr.unit().isBlank() ? spu.getUnit() : sr.unit());
                k.setIsWeighed(Boolean.TRUE.equals(sr.isWeighed()));
                k.setDefaultSupplierId(sr.defaultSupplierId());
                if (sr.status() != null) k.setStatus(sr.status());
                skuMapper.updateById(k);
                // 同步条码
                List<String> desired = new ArrayList<>();
                if (k.getPrimaryBarcode() != null) desired.add(k.getPrimaryBarcode());
                if (sr.secondaryBarcodes() != null) {
                    sr.secondaryBarcodes().stream().map(this::blankToNull).filter(Objects::nonNull).distinct().forEach(c -> {
                        if (!desired.contains(c)) desired.add(c);
                    });
                }
                barcodeMapper.delete(new LambdaQueryWrapper<ProdBarcode>().eq(ProdBarcode::getTenantId, tenantId).eq(ProdBarcode::getSkuId, k.getId()));
                insertBarcodes(tenantId, k.getId(), k.getPrimaryBarcode(), desired.stream().filter(c -> !c.equals(k.getPrimaryBarcode())).toList());
            }
        }
        return getSpu(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSpu(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        requireSpu(id);
        List<ProdSku> skus = skuMapper.selectList(new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, tenantId).eq(ProdSku::getSpuId, id));
        for (ProdSku k : skus) {
            if (skuReferenced(tenantId, k.getId())) {
                throw BizException.business("商品【" + k.getName() + "】已被库存或业务单据引用，无法删除，请改为停用");
            }
        }
        for (ProdSku k : skus) {
            barcodeMapper.delete(new LambdaQueryWrapper<ProdBarcode>().eq(ProdBarcode::getTenantId, tenantId).eq(ProdBarcode::getSkuId, k.getId()));
            skuMapper.deleteById(k.getId());
        }
        spuMapper.deleteById(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void changeSpuStatus(Long id, String status) {
        if (!"active".equals(status) && !"inactive".equals(status)) throw BizException.badRequest("状态不合法");
        Long tenantId = AuthContext.requireTenantId();
        requireSpu(id);
        ProdSpu s = new ProdSpu();
        s.setId(id);
        s.setStatus(status);
        spuMapper.updateById(s);
        skuMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ProdSku>()
                .eq(ProdSku::getTenantId, tenantId).eq(ProdSku::getSpuId, id).set(ProdSku::getStatus, status));
    }

    private boolean skuReferenced(Long tenantId, Long skuId) {
        if (invStockMapper.selectCount(new LambdaQueryWrapper<InvStock>().eq(InvStock::getTenantId, tenantId).eq(InvStock::getSkuId, skuId)) > 0) return true;
        if (invStockLogMapper.selectCount(new LambdaQueryWrapper<InvStockLog>().eq(InvStockLog::getTenantId, tenantId).eq(InvStockLog::getSkuId, skuId)) > 0) return true;
        if (saleOrderItemMapper.selectCount(new LambdaQueryWrapper<SaleOrderItem>().eq(SaleOrderItem::getTenantId, tenantId).eq(SaleOrderItem::getSkuId, skuId)) > 0) return true;
        if (purOrderItemMapper.selectCount(new LambdaQueryWrapper<PurOrderItem>().eq(PurOrderItem::getTenantId, tenantId).eq(PurOrderItem::getSkuId, skuId)) > 0) return true;
        if (stocktakeItemMapper.selectCount(new LambdaQueryWrapper<InvStocktakeItem>().eq(InvStocktakeItem::getTenantId, tenantId).eq(InvStocktakeItem::getSkuId, skuId)) > 0) return true;
        if (transferItemMapper.selectCount(new LambdaQueryWrapper<InvTransferItem>().eq(InvTransferItem::getTenantId, tenantId).eq(InvTransferItem::getSkuId, skuId)) > 0) return true;
        return adjustmentItemMapper.selectCount(new LambdaQueryWrapper<InvAdjustmentItem>().eq(InvAdjustmentItem::getTenantId, tenantId).eq(InvAdjustmentItem::getSkuId, skuId)) > 0;
    }

    // ==================== 条码 ====================

    @Transactional(rollbackFor = Exception.class)
    public BarcodeVO addBarcode(Long skuId, BarcodeReq req) {
        Long tenantId = AuthContext.requireTenantId();
        ProdSku sku = skuMapper.selectById(skuId);
        if (sku == null || !tenantId.equals(sku.getTenantId())) throw BizException.notFound("SKU 不存在");
        String code = req.barcode().trim();
        if (!code.matches("^[A-Za-z0-9_-]{4,32}$")) throw BizException.badRequest("条码格式不正确（4-32 位字母、数字、下划线或短横线）");
        if (barcodeMapper.selectCount(new LambdaQueryWrapper<ProdBarcode>().eq(ProdBarcode::getTenantId, tenantId).eq(ProdBarcode::getBarcode, code)) > 0) {
            throw BizException.conflict("条码已被其他 SKU 使用");
        }
        ProdBarcode b = new ProdBarcode();
        b.setTenantId(tenantId);
        b.setSkuId(skuId);
        b.setBarcode(code);
        b.setType(req.type() == null ? (code.length() == 13 ? "international" : "custom") : req.type());
        b.setIsPrimary(false);
        barcodeMapper.insert(b);
        if (sku.getPrimaryBarcode() == null) {
            sku.setPrimaryBarcode(code);
            skuMapper.updateById(sku);
        }
        return new BarcodeVO(b.getId(), b.getBarcode(), b.getType(), b.getIsPrimary());
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeBarcode(Long barcodeId) {
        Long tenantId = AuthContext.requireTenantId();
        ProdBarcode b = barcodeMapper.selectById(barcodeId);
        if (b == null || !tenantId.equals(b.getTenantId())) throw BizException.notFound("条码不存在");
        ProdSku sku = skuMapper.selectById(b.getSkuId());
        if (Boolean.TRUE.equals(b.getIsPrimary())) {
            // 删除主条码时从其余条码中选取一个作为主条码
            List<ProdBarcode> others = barcodeMapper.selectList(new LambdaQueryWrapper<ProdBarcode>()
                    .eq(ProdBarcode::getTenantId, tenantId).eq(ProdBarcode::getSkuId, b.getSkuId()).ne(ProdBarcode::getId, barcodeId));
            if (!others.isEmpty()) {
                ProdBarcode next = others.get(0);
                next.setIsPrimary(true);
                barcodeMapper.updateById(next);
                if (sku != null) {
                    sku.setPrimaryBarcode(next.getBarcode());
                    skuMapper.updateById(sku);
                }
            } else if (sku != null) {
                sku.setPrimaryBarcode(null);
                skuMapper.updateById(sku);
            }
        }
        barcodeMapper.deleteById(barcodeId);
    }

    // ==================== SKU 选项（供采购/营销等选择） ====================

    public List<SkuOptionVO> skuOptions(String keyword, Long categoryId, int limit) {
        Long tenantId = AuthContext.requireTenantId();
        List<ProdSpu> spus = spuMapper.selectList(new LambdaQueryWrapper<ProdSpu>().eq(ProdSpu::getTenantId, tenantId));
        Map<Long, ProdSpu> spuMap = spus.stream().collect(Collectors.toMap(ProdSpu::getId, s -> s));
        Map<Long, String> catNames = categoryMapper.selectList(new LambdaQueryWrapper<ProdCategory>().eq(ProdCategory::getTenantId, tenantId))
                .stream().collect(Collectors.toMap(ProdCategory::getId, ProdCategory::getName));
        LambdaQueryWrapper<ProdSku> qw = new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, tenantId);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            List<Long> bSkuIds = barcodeMapper.selectList(new LambdaQueryWrapper<ProdBarcode>().eq(ProdBarcode::getTenantId, tenantId)
                    .like(ProdBarcode::getBarcode, kw)).stream().map(ProdBarcode::getSkuId).toList();
            qw.and(w -> {
                w.like(ProdSku::getName, kw).or().like(ProdSku::getCode, kw).or().like(ProdSku::getPrimaryBarcode, kw);
                if (!bSkuIds.isEmpty()) w.or().in(ProdSku::getId, bSkuIds);
            });
        }
        List<ProdSku> skus = skuMapper.selectList(qw.orderByDesc(ProdSku::getId).last("limit " + Math.min(Math.max(limit, 1), 100)));
        List<SkuOptionVO> out = new ArrayList<>();
        for (ProdSku k : skus) {
            ProdSpu s = spuMap.get(k.getSpuId());
            if (s == null || !"active".equals(s.getStatus()) || !"active".equals(k.getStatus())) continue;
            if (categoryId != null && !Objects.equals(s.getCategoryId(), categoryId)) continue;
            out.add(new SkuOptionVO(k.getId(), s.getId(), k.getCode(), k.getName(), s.getName(), JsonUtil.toList(k.getSpecs()),
                    k.getPrimaryBarcode(), k.getUnit(), k.getSalePrice(), k.getPurchasePrice(), k.getMemberPrice(), k.getIsWeighed(),
                    k.getStatus(), k.getDefaultSupplierId(), s.getCategoryId(), catNames.get(s.getCategoryId())));
        }
        return out;
    }

    // ==================== 导出 / 模板 / 导入 ====================

    public String exportCsv(String keyword, Long categoryId, String status) {
        Long tenantId = AuthContext.requireTenantId();
        List<ProdSpu> spus = spuMapper.selectList(new LambdaQueryWrapper<ProdSpu>().eq(ProdSpu::getTenantId, tenantId)
                .eq(status != null && !status.isBlank(), ProdSpu::getStatus, status)
                .like(keyword != null && !keyword.isBlank(), ProdSpu::getName, keyword)
                .orderByAsc(ProdSpu::getId));
        Map<Long, String> catNames = categoryMapper.selectList(new LambdaQueryWrapper<ProdCategory>().eq(ProdCategory::getTenantId, tenantId))
                .stream().collect(Collectors.toMap(ProdCategory::getId, ProdCategory::getName));
        Map<Long, String> brandNames = brandMapper.selectList(new LambdaQueryWrapper<ProdBrand>().eq(ProdBrand::getTenantId, tenantId))
                .stream().collect(Collectors.toMap(ProdBrand::getId, ProdBrand::getName));
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(CsvUtil.line("商品编码", "商品名称", "分类", "品牌", "单位", "SKU编码", "SKU名称", "规格", "条码", "售价", "参考进价", "会员价", "状态"));
        for (ProdSpu s : spus) {
            List<ProdSku> skus = skuMapper.selectList(new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, tenantId).eq(ProdSku::getSpuId, s.getId()));
            for (ProdSku k : skus) {
                sb.append(CsvUtil.line(s.getCode(), s.getName(), catNames.get(s.getCategoryId()), s.getBrandId() == null ? "" : brandNames.get(s.getBrandId()),
                        k.getUnit(), k.getCode(), k.getName(), specsToText(k.getSpecs()), k.getPrimaryBarcode(), k.getSalePrice(),
                        k.getPurchasePrice(), k.getMemberPrice() == null ? "" : k.getMemberPrice(), k.getStatus()));
            }
        }
        return sb.toString();
    }

    public String importTemplate() {
        return "\uFEFF" + CsvUtil.line("商品编码", "商品名称", "分类", "品牌", "单位", "SKU编码", "SKU名称", "规格", "条码", "售价", "参考进价", "会员价")
                + CsvUtil.line("P10001", "示例商品-苏打水", "饮料", "示例品牌", "瓶", "P10001-01", "示例商品-苏打水 500ml", "规格:500ml", "6900000000001", "5.00", "3.20", "4.80");
    }

    public ImportResult importCsv(java.io.InputStream in) {
        Long tenantId = AuthContext.requireTenantId();
        ImportResult result = new ImportResult(0, 0, new ArrayList<>());
        List<RowError> errors = new ArrayList<>();
        int success = 0, failed = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            if (header == null) throw BizException.badRequest("文件为空");
            header = header.replace("\uFEFF", "");
            String line;
            int rowNo = 1;
            while ((line = reader.readLine()) != null) {
                rowNo++;
                if (line.isBlank()) continue;
                List<String> cols = CsvUtil.parseLine(line);
                int finalRowNo = rowNo;
                try {
                    if (cols.size() < 11) throw new IllegalArgumentException("列数不足（至少需要 11 列）");
                    String spuCode = cols.get(0).trim(), spuName = cols.get(1).trim(), catName = cols.get(2).trim(), brandName = cols.get(3).trim();
                    String unit = cols.get(4).trim(), skuCode = cols.get(5).trim(), skuName = cols.get(6).trim(), specsText = cols.get(7).trim();
                    String barcode = cols.get(8).trim();
                    String saleStr = cols.get(9).trim(), purchaseStr = cols.get(10).trim();
                    String memberStr = cols.size() > 11 ? cols.get(11).trim() : "";
                    if (spuCode.isEmpty() || spuName.isEmpty() || catName.isEmpty() || skuCode.isEmpty() || skuName.isEmpty())
                        throw new IllegalArgumentException("商品编码、名称、分类、SKU 编码/名称为必填");
                    BigDecimal sale = new BigDecimal(saleStr), purchase = new BigDecimal(purchaseStr);
                    if (sale.signum() < 0 || purchase.signum() < 0) throw new IllegalArgumentException("价格不能为负");
                    BigDecimal member = memberStr.isEmpty() ? null : new BigDecimal(memberStr);
                    String stateLabel = cols.size() > 12 ? cols.get(12).trim() : "active";
                    String status = "inactive".equals(stateLabel) || "停用".equals(stateLabel) ? "inactive" : "active";
                    transactionTemplate.executeWithoutResult(tx -> importRow(tenantId, spuCode, spuName, catName, brandName, unit, skuCode, skuName,
                            specsText, barcode, sale, purchase, member, status));
                    success++;
                } catch (Exception e) {
                    failed++;
                    String msg = e instanceof BizException be ? be.getMessage()
                            : e instanceof DuplicateKeyException ? "编码或条码重复"
                            : (e.getMessage() == null ? "数据格式错误" : e.getMessage());
                    errors.add(new RowError(finalRowNo, msg));
                }
                if (rowNo > 5000) throw BizException.badRequest("单次导入不超过 5000 行");
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw BizException.badRequest("CSV 解析失败：" + e.getMessage());
        }
        result = new ImportResult(success, failed, errors);
        return result;
    }

    private void importRow(Long tenantId, String spuCode, String spuName, String catName, String brandName, String unit,
                           String skuCode, String skuName, String specsText, String barcode, BigDecimal sale, BigDecimal purchase,
                           BigDecimal member, String status) {
        if ((barcode != null && !barcode.isEmpty()) && !barcode.matches("^[A-Za-z0-9_-]{4,32}$")) {
            throw new IllegalArgumentException("条码格式不正确：" + barcode);
        }
        if (!spuCode.matches("^[A-Za-z0-9_-]{2,40}$") || !skuCode.matches("^[A-Za-z0-9_-]{2,60}$")) {
            throw new IllegalArgumentException("商品编码或 SKU 编码格式不正确");
        }
        if (skuMapper.selectCount(new LambdaQueryWrapper<ProdSku>().eq(ProdSku::getTenantId, tenantId).eq(ProdSku::getCode, skuCode)) > 0) {
            throw new IllegalArgumentException("SKU 编码已存在：" + skuCode);
        }
        if (barcode != null && !barcode.isEmpty() && barcodeMapper.selectCount(new LambdaQueryWrapper<ProdBarcode>()
                .eq(ProdBarcode::getTenantId, tenantId).eq(ProdBarcode::getBarcode, barcode)) > 0) {
            throw new IllegalArgumentException("条码已存在：" + barcode);
        }
        ProdSpu spu = spuMapper.selectOne(new LambdaQueryWrapper<ProdSpu>().eq(ProdSpu::getTenantId, tenantId).eq(ProdSpu::getCode, spuCode).last("limit 1"));
        if (spu == null) {
            ProdCategory cat = categoryMapper.selectOne(new LambdaQueryWrapper<ProdCategory>().eq(ProdCategory::getTenantId, tenantId)
                    .eq(ProdCategory::getName, catName).last("limit 1"));
            if (cat == null) {
                cat = new ProdCategory();
                cat.setTenantId(tenantId);
                cat.setName(catName);
                cat.setSort(0);
                cat.setStatus("active");
                categoryMapper.insert(cat);
            }
            Long brandId = null;
            if (!brandName.isEmpty()) {
                ProdBrand brand = brandMapper.selectOne(new LambdaQueryWrapper<ProdBrand>().eq(ProdBrand::getTenantId, tenantId)
                        .eq(ProdBrand::getName, brandName).last("limit 1"));
                if (brand == null) {
                    brand = new ProdBrand();
                    brand.setTenantId(tenantId);
                    brand.setName(brandName);
                    brand.setStatus("active");
                    brandMapper.insert(brand);
                }
                brandId = brand.getId();
            }
            spu = new ProdSpu();
            spu.setTenantId(tenantId);
            spu.setCode(spuCode);
            spu.setName(spuName);
            spu.setCategoryId(cat.getId());
            spu.setBrandId(brandId);
            spu.setUnit(unit.isEmpty() ? "件" : unit);
            spu.setTaxRate(BigDecimal.ZERO);
            spu.setIsWeighed(false);
            spu.setStatus("active");
            spu.setImages("[]");
            spu.setTags("[]");
            spu.setCreatedBy(AuthContext.userId());
            spuMapper.insert(spu);
        }
        SkuReq sr = new SkuReq(null, skuCode, skuName, parseSpecs(specsText), barcode.isEmpty() ? null : barcode, sale, purchase,
                member, unit.isEmpty() ? spu.getUnit() : unit, false, null, List.of(), status);
        insertSku(spu, sr, tenantId);
    }

    // ==================== 内部工具 ====================

    private void validateSpuRefs(Long tenantId, SpuReq req) {
        ProdCategory cat = categoryMapper.selectById(req.categoryId());
        if (cat == null || !tenantId.equals(cat.getTenantId())) throw BizException.badRequest("商品分类不存在");
        if (req.brandId() != null) {
            ProdBrand brand = brandMapper.selectById(req.brandId());
            if (brand == null || !tenantId.equals(brand.getTenantId())) throw BizException.badRequest("商品品牌不存在");
        }
        if (req.skus() != null) {
            for (SkuReq sr : req.skus()) {
                if (sr.primaryBarcode() != null && !sr.primaryBarcode().isBlank() && !sr.primaryBarcode().matches("^[A-Za-z0-9_-]{4,32}$")) {
                    throw BizException.badRequest("条码格式不正确：" + sr.primaryBarcode());
                }
                if (sr.secondaryBarcodes() != null) {
                    for (String code : sr.secondaryBarcodes()) {
                        if (code != null && !code.isBlank() && !code.matches("^[A-Za-z0-9_-]{4,32}$")) {
                            throw BizException.badRequest("条码格式不正确：" + code);
                        }
                    }
                }
                if (sr.memberPrice() != null && sr.salePrice() != null && sr.memberPrice().compareTo(sr.salePrice()) > 0) {
                    throw BizException.badRequest("会员价不能高于销售价");
                }
                if (sr.defaultSupplierId() != null) {
                    PurSupplier sup = supplierMapper.selectById(sr.defaultSupplierId());
                    if (sup == null || !tenantId.equals(sup.getTenantId())) throw BizException.badRequest("默认供应商不存在");
                }
            }
        }
    }

    private List<String> collectBarcodes(List<SkuReq> skus) {
        List<String> all = new ArrayList<>();
        for (SkuReq sr : skus) {
            if (sr.primaryBarcode() != null && !sr.primaryBarcode().isBlank()) all.add(sr.primaryBarcode().trim());
            if (sr.secondaryBarcodes() != null) {
                for (String c : sr.secondaryBarcodes()) if (c != null && !c.isBlank()) all.add(c.trim());
            }
        }
        Set<String> uniq = new HashSet<>();
        for (String c : all) {
            if (!uniq.add(c)) throw BizException.conflict("条码在请求中重复：" + c);
        }
        return all;
    }

    private void assertBarcodesFree(Long tenantId, List<String> barcodes, Set<Long> excludeSkuIds) {
        if (barcodes.isEmpty()) return;
        LambdaQueryWrapper<ProdBarcode> qw = new LambdaQueryWrapper<ProdBarcode>().eq(ProdBarcode::getTenantId, tenantId).in(ProdBarcode::getBarcode, barcodes);
        if (excludeSkuIds != null && !excludeSkuIds.isEmpty()) qw.notIn(ProdBarcode::getSkuId, excludeSkuIds);
        List<ProdBarcode> conflict = barcodeMapper.selectList(qw);
        if (!conflict.isEmpty()) {
            throw BizException.conflict("条码已被其他 SKU 使用：" + conflict.get(0).getBarcode());
        }
    }

    public ProdSpu requireSpu(Long id) {
        ProdSpu s = spuMapper.selectById(id);
        if (s == null) throw BizException.notFound("商品不存在");
        return s;
    }

    private BigDecimal money(BigDecimal v) {
        return v == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : v.setScale(2, RoundingMode.HALF_UP);
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private List<String> toStringList(String json) {
        return JsonUtil.toList(json).stream().map(String::valueOf).toList();
    }

    private String specsToText(String specsJson) {
        List<Object> list = JsonUtil.toList(specsJson);
        List<String> parts = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) parts.add(m.get("name") + ":" + m.get("value"));
        }
        return String.join(";", parts);
    }

    private List<SpecItem> parseSpecs(String text) {
        if (text == null || text.isBlank()) return List.of();
        List<SpecItem> list = new ArrayList<>();
        for (String part : text.split("[;；]")) {
            String[] kv = part.split("[:：]", 2);
            if (kv.length == 2 && !kv[0].isBlank() && !kv[1].isBlank()) list.add(new SpecItem(kv[0].trim(), kv[1].trim()));
        }
        return list;
    }
}
