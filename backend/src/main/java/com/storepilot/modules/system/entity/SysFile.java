package com.storepilot.modules.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_file")
public class SysFile {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String originalName;
    private String storedName;
    private String url;
    private String mimeType;
    private Long sizeBytes;
    private String bizType;
    private Long uploadedBy;
    private LocalDateTime createdAt;
}
