package com.storepilot.modules.member.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("mbr_points_log")
public class MbrPointsLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long memberId;
    private String type;
    private Integer points;
    private Integer beforePoints;
    private Integer afterPoints;
    private Long orderId;
    private Long refundId;
    private String remark;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createdAt;
}
