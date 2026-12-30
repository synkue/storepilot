package com.storepilot.modules.tenant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("tnt_tenant")
public class TntTenant {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    private String industry;
    private String contactName;
    private String contactPhone;
    private String contactEmail;
    private String status;
    private Long planId;
    private LocalDateTime planExpiresAt;
    private LocalDateTime trialEndsAt;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime deletedAt;
}
