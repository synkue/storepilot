package com.storepilot.modules.product.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.Audit;
import com.storepilot.common.security.RequirePermission;
import com.storepilot.modules.product.dto.ProductDtos.*;
import com.storepilot.modules.product.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Tag(name = "商品中心")
@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    // ---------- 分类 ----------

    @Operation(summary = "商品分类树")
    @GetMapping("/categories")
    @RequirePermission("product:view")
    public ApiResponse<List<CategoryVO>> categories() {
        return ApiResponse.ok(productService.categoryTree());
    }

    @Operation(summary = "商品分类平铺列表（下拉用）")
    @GetMapping("/categories/flat")
    public ApiResponse<List<CategoryVO>> categoriesFlat() {
        return ApiResponse.ok(productService.categoryFlat());
    }

    @Operation(summary = "新建分类")
    @PostMapping("/categories")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "新建商品分类")
    public ApiResponse<CategoryVO> createCategory(@Valid @RequestBody CategoryReq req) {
        return ApiResponse.ok(productService.saveCategory(null, req));
    }

    @Operation(summary = "编辑分类")
    @PutMapping("/categories/{id}")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "编辑商品分类")
    public ApiResponse<CategoryVO> updateCategory(@PathVariable Long id, @Valid @RequestBody CategoryReq req) {
        return ApiResponse.ok(productService.saveCategory(id, req));
    }

    @Operation(summary = "删除分类（存在子分类或商品时禁止删除）")
    @DeleteMapping("/categories/{id}")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "删除商品分类")
    public ApiResponse<Void> deleteCategory(@PathVariable Long id) {
        productService.deleteCategory(id);
        return ApiResponse.ok();
    }

    // ---------- 品牌 ----------

    @Operation(summary = "品牌列表")
    @GetMapping("/brands")
    @RequirePermission("product:view")
    public ApiResponse<List<BrandVO>> brands() {
        return ApiResponse.ok(productService.listBrands());
    }

    @Operation(summary = "新建品牌")
    @PostMapping("/brands")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "新建品牌")
    public ApiResponse<BrandVO> createBrand(@Valid @RequestBody BrandReq req) {
        return ApiResponse.ok(productService.saveBrand(null, req));
    }

    @Operation(summary = "编辑品牌")
    @PutMapping("/brands/{id}")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "编辑品牌")
    public ApiResponse<BrandVO> updateBrand(@PathVariable Long id, @Valid @RequestBody BrandReq req) {
        return ApiResponse.ok(productService.saveBrand(id, req));
    }

    @Operation(summary = "删除品牌")
    @DeleteMapping("/brands/{id}")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "删除品牌")
    public ApiResponse<Void> deleteBrand(@PathVariable Long id) {
        productService.deleteBrand(id);
        return ApiResponse.ok();
    }

    // ---------- 商品 SPU/SKU ----------

    @Operation(summary = "商品列表（分页，支持名称/编码/条码搜索、分类、品牌、状态筛选）")
    @GetMapping("/spus")
    @RequirePermission("product:view")
    public ApiResponse<PageResult<SpuListVO>> spus(@RequestParam(required = false) String keyword,
                                                   @RequestParam(required = false) Long categoryId,
                                                   @RequestParam(required = false) Long brandId,
                                                   @RequestParam(required = false) String status, PageQuery pq) {
        return ApiResponse.ok(productService.listSpus(keyword, categoryId, brandId, status, pq));
    }

    @Operation(summary = "商品详情（含 SKU 与条码）")
    @GetMapping("/spus/{id}")
    @RequirePermission("product:view")
    public ApiResponse<SpuDetailVO> spu(@PathVariable Long id) {
        return ApiResponse.ok(productService.getSpu(id));
    }

    @Operation(summary = "新建商品（SPU + 多 SKU + 多条码）")
    @PostMapping("/spus")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "新建商品")
    public ApiResponse<SpuDetailVO> createSpu(@Valid @RequestBody SpuReq req) {
        return ApiResponse.ok(productService.createSpu(req));
    }

    @Operation(summary = "编辑商品")
    @PutMapping("/spus/{id}")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "编辑商品")
    public ApiResponse<SpuDetailVO> updateSpu(@PathVariable Long id, @Valid @RequestBody SpuReq req) {
        return ApiResponse.ok(productService.updateSpu(id, req));
    }

    @Operation(summary = "删除商品（存在历史业务引用时禁止删除）")
    @DeleteMapping("/spus/{id}")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "删除商品")
    public ApiResponse<Void> deleteSpu(@PathVariable Long id) {
        productService.deleteSpu(id);
        return ApiResponse.ok();
    }

    @Operation(summary = "启用/停用商品")
    @PatchMapping("/spus/{id}/status")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "启停商品")
    public ApiResponse<Void> changeSpuStatus(@PathVariable Long id, @RequestParam String status) {
        productService.changeSpuStatus(id, status);
        return ApiResponse.ok();
    }

    @Operation(summary = "为 SKU 增加自定义条码")
    @PostMapping("/skus/{skuId}/barcodes")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "新增商品条码")
    public ApiResponse<BarcodeVO> addBarcode(@PathVariable Long skuId, @Valid @RequestBody BarcodeReq req) {
        return ApiResponse.ok(productService.addBarcode(skuId, req));
    }

    @Operation(summary = "删除条码")
    @DeleteMapping("/barcodes/{barcodeId}")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "删除商品条码")
    public ApiResponse<Void> removeBarcode(@PathVariable Long barcodeId) {
        productService.removeBarcode(barcodeId);
        return ApiResponse.ok();
    }

    @Operation(summary = "SKU 选项（采购、营销等场景选择商品）")
    @GetMapping("/sku-options")
    public ApiResponse<List<SkuOptionVO>> skuOptions(@RequestParam(required = false) String keyword,
                                                     @RequestParam(required = false) Long categoryId,
                                                     @RequestParam(defaultValue = "30") int limit) {
        return ApiResponse.ok(productService.skuOptions(keyword, categoryId, limit));
    }

    @Operation(summary = "导出商品 CSV（按租户隔离，按权限控制）")
    @GetMapping("/export")
    @RequirePermission("product:view")
    public void export(@RequestParam(required = false) String keyword, @RequestParam(required = false) Long categoryId,
                       @RequestParam(required = false) String status, HttpServletResponse response) throws IOException {
        String csv = productService.exportCsv(keyword, categoryId, status);
        writeCsv(response, "products.csv", csv);
    }

    @Operation(summary = "下载商品导入模板")
    @GetMapping("/import-template")
    @RequirePermission("product:view")
    public void template(HttpServletResponse response) throws IOException {
        writeCsv(response, "product-import-template.csv", productService.importTemplate());
    }

    @Operation(summary = "批量导入商品（CSV，逐行校验并反馈错误行）")
    @PostMapping("/import")
    @RequirePermission("product:manage")
    @Audit(module = "product", action = "批量导入商品")
    public ApiResponse<ImportResult> importCsv(@RequestParam("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) throw BizException.badRequest("请选择要导入的 CSV 文件");
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (!name.endsWith(".csv")) throw BizException.badRequest("仅支持 CSV 文件");
        return ApiResponse.ok(productService.importCsv(file.getInputStream()));
    }

    private void writeCsv(HttpServletResponse response, String filename, String csv) throws IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + URLEncoder.encode(filename, StandardCharsets.UTF_8));
        response.getWriter().write(csv);
    }
}
