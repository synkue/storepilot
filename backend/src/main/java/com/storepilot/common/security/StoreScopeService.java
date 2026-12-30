package com.storepilot.common.security;

import com.storepilot.common.exception.BizException;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 多门店数据权限：所有门店维度的读写都必须通过这里校验和过滤。
 */
@Service
public class StoreScopeService {

    public List<Long> accessibleStoreIds() {
        LoginUser u = AuthContext.require();
        return u.getStoreIds() == null ? List.of() : u.getStoreIds();
    }

    /** 校验当前用户有权访问该门店，返回门店 ID */
    public Long requireStore(Long storeId) {
        if (storeId == null) {
            throw BizException.badRequest("请指定门店");
        }
        if (!accessibleStoreIds().contains(storeId)) {
            throw BizException.forbidden("无权访问该门店数据");
        }
        return storeId;
    }

    /**
     * 解析列表查询的门店过滤：
     * - 未传 storeId：返回 null 表示查询当前用户可访问的全部门店（由查询层使用 accessibleStoreIds）
     * - 传入 storeId：必须在授权范围内
     */
    public Long resolveOptionalStore(Long storeId) {
        if (storeId == null) return null;
        return requireStore(storeId);
    }

    public Long defaultStoreId() {
        LoginUser u = AuthContext.require();
        if (u.getDefaultStoreId() != null) return u.getDefaultStoreId();
        List<Long> ids = accessibleStoreIds();
        if (ids.isEmpty()) {
            throw BizException.forbidden("当前账号未授权任何门店");
        }
        return ids.get(0);
    }

    public boolean canAccessStore(Long storeId) {
        return storeId != null && accessibleStoreIds().contains(storeId);
    }
}
