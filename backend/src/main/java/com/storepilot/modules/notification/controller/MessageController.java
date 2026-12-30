package com.storepilot.modules.notification.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.modules.notification.entity.NtfMessage;
import com.storepilot.modules.notification.mapper.NtfMessageMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

@Tag(name = "站内消息")
@RestController
@RequestMapping("/api/v1/messages")
@RequiredArgsConstructor
public class MessageController {

    private final NtfMessageMapper messageMapper;

    @Operation(summary = "我的消息列表")
    @GetMapping
    public ApiResponse<PageResult<NtfMessage>> list(@RequestParam(required = false) Boolean unreadOnly, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        Long userId = AuthContext.require().getUserId();
        LambdaQueryWrapper<NtfMessage> w = new LambdaQueryWrapper<NtfMessage>()
                .eq(NtfMessage::getTenantId, tenantId).eq(NtfMessage::getUserId, userId);
        if (Boolean.TRUE.equals(unreadOnly)) w.eq(NtfMessage::getIsRead, false);
        w.orderByDesc(NtfMessage::getId);
        Page<NtfMessage> page = messageMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), w);
        return ApiResponse.ok(PageResult.of(page));
    }

    @Operation(summary = "未读消息数量")
    @GetMapping("/unread-count")
    public ApiResponse<Map<String, Long>> unreadCount() {
        Long tenantId = AuthContext.requireTenantId();
        Long userId = AuthContext.require().getUserId();
        Long count = messageMapper.selectCount(new LambdaQueryWrapper<NtfMessage>()
                .eq(NtfMessage::getTenantId, tenantId).eq(NtfMessage::getUserId, userId).eq(NtfMessage::getIsRead, false));
        return ApiResponse.ok(Map.of("count", count == null ? 0L : count));
    }

    @Operation(summary = "标记单条消息已读")
    @PostMapping("/{id}/read")
    public ApiResponse<Void> read(@PathVariable Long id) {
        Long tenantId = AuthContext.requireTenantId();
        Long userId = AuthContext.require().getUserId();
        NtfMessage m = messageMapper.selectById(id);
        if (m == null || !tenantId.equals(m.getTenantId()) || !userId.equals(m.getUserId())) {
            throw BizException.notFound("消息不存在");
        }
        if (!Boolean.TRUE.equals(m.getIsRead())) {
            messageMapper.update(null, new LambdaUpdateWrapper<NtfMessage>()
                    .eq(NtfMessage::getId, id).eq(NtfMessage::getTenantId, tenantId).eq(NtfMessage::getUserId, userId)
                    .set(NtfMessage::getIsRead, true).set(NtfMessage::getReadAt, LocalDateTime.now()));
        }
        return ApiResponse.ok(null);
    }

    @Operation(summary = "全部标记已读")
    @PostMapping("/read-all")
    public ApiResponse<Integer> readAll() {
        Long tenantId = AuthContext.requireTenantId();
        Long userId = AuthContext.require().getUserId();
        int n = messageMapper.update(null, new LambdaUpdateWrapper<NtfMessage>()
                .eq(NtfMessage::getTenantId, tenantId).eq(NtfMessage::getUserId, userId).eq(NtfMessage::getIsRead, false)
                .set(NtfMessage::getIsRead, true).set(NtfMessage::getReadAt, LocalDateTime.now()));
        return ApiResponse.ok(n);
    }
}
