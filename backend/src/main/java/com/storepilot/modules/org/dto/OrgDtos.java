package com.storepilot.modules.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class OrgDtos {

    public record StoreReq(
            @NotBlank(message = "门店编码不能为空") @Pattern(regexp = "^[A-Za-z0-9_-]{2,20}$", message = "门店编码需为 2-20 位字母、数字、下划线或短横线") String code,
            @NotBlank(message = "门店名称不能为空") @Size(max = 100, message = "门店名称过长") String name,
            String address,
            String phone,
            String managerName,
            String businessHours,
            @Pattern(regexp = "^(active|disabled)$", message = "状态不合法") String status,
            Boolean isMain,
            LocalDate openedAt,
            String remark) {}

    public record WarehouseReq(
            @NotBlank(message = "仓库编码不能为空") @Pattern(regexp = "^[A-Za-z0-9_-]{2,20}$", message = "仓库编码需为 2-20 位字母、数字、下划线或短横线") String code,
            @NotBlank(message = "仓库名称不能为空") String name,
            @jakarta.validation.constraints.NotNull(message = "请选择所属门店") Long storeId,
            @Pattern(regexp = "^(store|central)$", message = "仓库类型不合法") String type,
            @Pattern(regexp = "^(active|disabled)$", message = "状态不合法") String status,
            String remark) {}

    public record StatusReq(@NotBlank(message = "状态不能为空") String status) {}

    public record WarehouseVO(Long id, Long storeId, String storeName, String code, String name, String type, String status,
                              String remark, LocalDateTime createdAt) {}

    public record StoreVO(Long id, String code, String name, String address, String phone, String managerName, String businessHours,
                          String status, Boolean isMain, LocalDate openedAt, String remark, LocalDateTime createdAt,
                          List<WarehouseVO> warehouses) {}

    public record DepartmentReq(@NotBlank(message = "部门名称不能为空") String name, Long parentId, Integer sort) {}

    public record DepartmentVO(Long id, String name, Long parentId, Integer sort, LocalDateTime createdAt) {}
}
