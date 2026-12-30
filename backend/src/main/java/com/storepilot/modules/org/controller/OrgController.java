package com.storepilot.modules.org.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.security.Audit;
import com.storepilot.common.security.RequirePermission;
import com.storepilot.modules.org.dto.OrgDtos.*;
import com.storepilot.modules.org.service.OrgService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "组织门店与仓库")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class OrgController {

    private final OrgService orgService;

    @Operation(summary = "门店列表（分页）")
    @GetMapping("/stores")
    @RequirePermission("store:manage")
    public ApiResponse<PageResult<StoreVO>> stores(@RequestParam(required = false) String keyword,
                                                   @RequestParam(required = false) String status, PageQuery pq) {
        return ApiResponse.ok(orgService.listStores(keyword, status, pq));
    }

    @Operation(summary = "新建门店（自动创建门店仓并校验套餐门店上限）")
    @PostMapping("/stores")
    @RequirePermission("store:manage")
    @Audit(module = "store", action = "新建门店")
    public ApiResponse<StoreVO> createStore(@Valid @RequestBody StoreReq req) {
        return ApiResponse.ok(orgService.createStore(req));
    }

    @Operation(summary = "编辑门店")
    @PutMapping("/stores/{id}")
    @RequirePermission("store:manage")
    @Audit(module = "store", action = "编辑门店")
    public ApiResponse<StoreVO> updateStore(@PathVariable Long id, @Valid @RequestBody StoreReq req) {
        return ApiResponse.ok(orgService.updateStore(id, req));
    }

    @Operation(summary = "启用/停用门店")
    @PatchMapping("/stores/{id}/status")
    @RequirePermission("store:manage")
    @Audit(module = "store", action = "启停门店")
    public ApiResponse<StoreVO> changeStoreStatus(@PathVariable Long id, @RequestBody StatusReq req) {
        return ApiResponse.ok(orgService.changeStoreStatus(id, req.status()));
    }

    @Operation(summary = "删除门店（主门店或存在库存的门店不可删除）")
    @DeleteMapping("/stores/{id}")
    @RequirePermission("store:manage")
    @Audit(module = "store", action = "删除门店")
    public ApiResponse<Void> deleteStore(@PathVariable Long id) {
        orgService.deleteStore(id);
        return ApiResponse.ok();
    }

    @Operation(summary = "仓库列表（分页，按授权门店过滤）")
    @GetMapping("/warehouses")
    @RequirePermission("inventory:view")
    public ApiResponse<PageResult<WarehouseVO>> warehouses(@RequestParam(required = false) String keyword,
                                                           @RequestParam(required = false) Long storeId, PageQuery pq) {
        return ApiResponse.ok(orgService.listWarehousesAll(keyword, storeId, pq));
    }

    @Operation(summary = "仓库下拉选项（授权门店范围内）")
    @GetMapping("/warehouses/options")
    public ApiResponse<List<WarehouseVO>> warehouseOptions(@RequestParam(required = false) Long storeId) {
        return ApiResponse.ok(orgService.warehousesForSelect(storeId));
    }

    @Operation(summary = "新建仓库")
    @PostMapping("/warehouses")
    @RequirePermission("store:manage")
    @Audit(module = "store", action = "新建仓库")
    public ApiResponse<WarehouseVO> createWarehouse(@Valid @RequestBody WarehouseReq req) {
        return ApiResponse.ok(orgService.createWarehouse(req));
    }

    @Operation(summary = "编辑仓库")
    @PutMapping("/warehouses/{id}")
    @RequirePermission("store:manage")
    @Audit(module = "store", action = "编辑仓库")
    public ApiResponse<WarehouseVO> updateWarehouse(@PathVariable Long id, @Valid @RequestBody WarehouseReq req) {
        return ApiResponse.ok(orgService.updateWarehouse(id, req));
    }

    @Operation(summary = "删除仓库（存在库存或为门店唯一仓库时不可删除）")
    @DeleteMapping("/warehouses/{id}")
    @RequirePermission("store:manage")
    @Audit(module = "store", action = "删除仓库")
    public ApiResponse<Void> deleteWarehouse(@PathVariable Long id) {
        orgService.deleteWarehouse(id);
        return ApiResponse.ok();
    }

    @Operation(summary = "部门列表")
    @GetMapping("/departments")
    @RequirePermission("staff:view")
    public ApiResponse<List<DepartmentVO>> departments() {
        return ApiResponse.ok(orgService.listDepartments());
    }

    @Operation(summary = "新建/编辑部门")
    @PostMapping("/departments")
    @RequirePermission("staff:manage")
    @Audit(module = "store", action = "保存部门")
    public ApiResponse<DepartmentVO> saveDepartment(@RequestParam(required = false) Long id, @Valid @RequestBody DepartmentReq req) {
        return ApiResponse.ok(orgService.saveDepartment(id, req));
    }

    @Operation(summary = "删除部门")
    @DeleteMapping("/departments/{id}")
    @RequirePermission("staff:manage")
    @Audit(module = "store", action = "删除部门")
    public ApiResponse<Void> deleteDepartment(@PathVariable Long id) {
        orgService.deleteDepartment(id);
        return ApiResponse.ok();
    }
}
