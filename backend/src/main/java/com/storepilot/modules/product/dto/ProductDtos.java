package com.storepilot.modules.product.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class ProductDtos {

    public record CategoryReq(
            @NotBlank(message = "分类名称不能为空") @Size(max = 60, message = "分类名称过长") String name,
            Long parentId, String code, Integer sort,
            @Pattern(regexp = "^(active|inactive)$", message = "状态不合法") String status) {}

    public record CategoryVO(Long id, String name, Long parentId, String code, Integer sort, String status,
                             long productCount, List<CategoryVO> children) {}

    public record BrandReq(@NotBlank(message = "品牌名称不能为空") @Size(max = 60, message = "品牌名称过长") String name,
                           String logoUrl, @Pattern(regexp = "^(active|inactive)$", message = "状态不合法") String status, String remark) {}

    public record BrandVO(Long id, String name, String logoUrl, String status, String remark, long productCount, LocalDateTime createdAt) {}

    public record SpecItem(@NotBlank(message = "规格名不能为空") String name, @NotBlank(message = "规格值不能为空") String value) {}

    public record SkuReq(
            Long id,
            @NotBlank(message = "SKU 编码不能为空") @Size(max = 60, message = "SKU 编码过长") String code,
            @NotBlank(message = "SKU 名称不能为空") @Size(max = 160, message = "SKU 名称过长") String name,
            List<SpecItem> specs,
            String primaryBarcode,
            @NotNull(message = "销售价不能为空") @DecimalMin(value = "0", message = "销售价不能为负") BigDecimal salePrice,
            @NotNull(message = "参考进价不能为空") @DecimalMin(value = "0", message = "参考进价不能为负") BigDecimal purchasePrice,
            @DecimalMin(value = "0", message = "会员价不能为负") BigDecimal memberPrice,
            @NotBlank(message = "单位不能为空") String unit,
            Boolean isWeighed,
            Long defaultSupplierId,
            List<String> secondaryBarcodes,
            @Pattern(regexp = "^(active|inactive)$", message = "状态不合法") String status) {}

    public record SpuReq(
            @NotBlank(message = "商品编码不能为空") @Size(max = 60, message = "商品编码过长") String code,
            @NotBlank(message = "商品名称不能为空") @Size(max = 120, message = "商品名称过长") String name,
            @NotNull(message = "请选择商品分类") Long categoryId,
            Long brandId,
            @NotBlank(message = "单位不能为空") String unit,
            String auxUnit,
            @DecimalMin(value = "0", message = "单位换算比例不能为负") BigDecimal unitRatio,
            String description,
            List<String> images,
            @DecimalMin(value = "0", message = "税率不能为负") @DecimalMax(value = "100", message = "税率不能超过 100") BigDecimal taxRate,
            Boolean isWeighed,
            List<String> tags,
            @Pattern(regexp = "^(active|inactive)$", message = "状态不合法") String status,
            @NotEmpty(message = "至少需要一个 SKU") @Valid List<SkuReq> skus) {}

    public record BarcodeVO(Long id, String barcode, String type, Boolean isPrimary) {}

    public record SkuVO(Long id, Long spuId, String code, String name, List<Object> specs, String primaryBarcode,
                        BigDecimal salePrice, BigDecimal purchasePrice, BigDecimal memberPrice, String unit, Boolean isWeighed,
                        Long defaultSupplierId, String defaultSupplierName, String status, List<BarcodeVO> barcodes) {}

    public record SpuListVO(Long id, String code, String name, Long categoryId, String categoryName, Long brandId, String brandName,
                            String unit, String status, Boolean isWeighed, long skuCount, BigDecimal minPrice, BigDecimal maxPrice,
                            List<String> images, LocalDateTime createdAt) {}

    public record SpuDetailVO(Long id, String code, String name, Long categoryId, String categoryName, Long brandId, String brandName,
                              String unit, String auxUnit, BigDecimal unitRatio, String description, List<String> images,
                              BigDecimal taxRate, Boolean isWeighed, String status, List<String> tags, LocalDateTime createdAt,
                              LocalDateTime updatedAt, List<SkuVO> skus) {}

    public record BarcodeReq(@NotBlank(message = "条码不能为空") String barcode, String type) {}

    public record SkuOptionVO(Long id, Long spuId, String skuCode, String name, String spuName, List<Object> specs,
                              String barcode, String unit, BigDecimal salePrice, BigDecimal purchasePrice, BigDecimal memberPrice,
                              Boolean isWeighed, String status, Long defaultSupplierId, Long categoryId, String categoryName) {}

    public record RowError(int row, String message) {}

    public record ImportResult(int successCount, int failedCount, List<RowError> errors) {}
}
