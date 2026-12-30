package com.storepilot.modules.member.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("mbr_member")
public class MbrMember {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String memberNo;
    private String name;
    private String phone;
    private String gender;
    private LocalDate birthday;
    private Long levelId;
    private Integer points;
    private BigDecimal balance;
    private BigDecimal totalConsumed;
    private Integer orderCount;
    private LocalDateTime lastVisitAt;
    private String tags;
    private String remark;
    private String status;
    private Long registeredStoreId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime deletedAt;
}
