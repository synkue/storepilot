package com.storepilot.modules.notification.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.storepilot.modules.notification.entity.NtfMessage;
import com.storepilot.modules.notification.entity.NtfTemplate;
import com.storepilot.modules.notification.mapper.NtfMessageMapper;
import com.storepilot.modules.notification.mapper.NtfTemplateMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NtfMessageMapper messageMapper;
    private final NtfTemplateMapper templateMapper;

    /** 按权限点向门店相关员工发送站内通知 */
    public void notifyByPermission(Long tenantId, Long storeId, String permission, String templateCode,
                                   Map<String, String> vars, String refType, Long refId) {
        try {
            List<Long> userIds = messageMapper.selectRecipients(tenantId, permission, storeId);
            if (userIds == null || userIds.isEmpty()) return;
            send(tenantId, storeId, userIds, templateCode, vars, refType, refId);
        } catch (Exception e) {
            log.warn("发送通知失败: {}", e.getMessage());
        }
    }

    public void notifyUsers(Long tenantId, Long storeId, List<Long> userIds, String templateCode,
                            Map<String, String> vars, String refType, Long refId) {
        try {
            if (userIds == null || userIds.isEmpty()) return;
            send(tenantId, storeId, userIds, templateCode, vars, refType, refId);
        } catch (Exception e) {
            log.warn("发送通知失败: {}", e.getMessage());
        }
    }

    public void sendDirect(Long tenantId, Long storeId, Long userId, String type, String title, String content,
                           String refType, Long refId) {
        NtfMessage m = new NtfMessage();
        m.setTenantId(tenantId);
        m.setStoreId(storeId);
        m.setUserId(userId);
        m.setType(type);
        m.setTitle(truncate(title, 150));
        m.setContent(truncate(content, 480));
        m.setRefType(refType);
        m.setRefId(refId);
        m.setIsRead(false);
        messageMapper.insert(m);
    }

    private void send(Long tenantId, Long storeId, List<Long> userIds, String templateCode, Map<String, String> vars,
                      String refType, Long refId) {
        NtfTemplate tpl = templateMapper.selectOne(new LambdaQueryWrapper<NtfTemplate>()
                .eq(NtfTemplate::getCode, templateCode).eq(NtfTemplate::getIsActive, true).last("limit 1"));
        String title = tpl == null ? templateCode : render(tpl.getTitleTpl(), vars);
        String content = tpl == null ? String.valueOf(vars) : render(tpl.getContentTpl(), vars);
        for (Long uid : userIds) {
            sendDirect(tenantId, storeId, uid, templateCode, title, content, refType, refId);
        }
    }

    private String render(String tpl, Map<String, String> vars) {
        String out = tpl == null ? "" : tpl;
        if (vars != null) {
            for (Map.Entry<String, String> e : vars.entrySet()) {
                out = out.replace("{" + e.getKey() + "}", e.getValue() == null ? "" : e.getValue());
            }
        }
        return out;
    }

    private String truncate(String s, int len) {
        if (s == null) return "";
        return s.length() <= len ? s : s.substring(0, len);
    }
}
