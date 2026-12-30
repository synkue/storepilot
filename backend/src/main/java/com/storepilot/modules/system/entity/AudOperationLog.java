package com.storepilot.modules.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("aud_operation_log")
public class AudOperationLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long userId;
    private String username;
    private String module;
    private String action;
    private String summary;
    private String method;
    private String path;
    private String targetType;
    private String targetId;
    private String detail;
    private String ip;
    private Boolean success;
    private LocalDateTime createdAt;
}
