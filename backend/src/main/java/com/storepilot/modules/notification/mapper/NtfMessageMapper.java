package com.storepilot.modules.notification.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.notification.entity.NtfMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface NtfMessageMapper extends BaseMapper<NtfMessage> {

    /** 查询拥有某权限且可访问指定门店（或数据范围为全部门店）的启用用户 */
    @Select("""
            SELECT DISTINCT u.id FROM sys_user u
            JOIN sys_user_role ur ON ur.user_id = u.id AND ur.tenant_id = u.tenant_id
            JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = u.tenant_id AND r.deleted_at IS NULL
            JOIN sys_role_permission rp ON rp.role_id = r.id AND rp.tenant_id = u.tenant_id
            JOIN sys_permission p ON p.id = rp.permission_id
            WHERE u.tenant_id = #{tenantId} AND u.status = 'active' AND u.deleted_at IS NULL
              AND p.code = #{perm}
              AND (r.data_scope = 'all' OR #{storeId} IS NULL
                   OR EXISTS (SELECT 1 FROM sys_user_store us WHERE us.user_id = u.id AND us.store_id = #{storeId}))
            """)
    List<Long> selectRecipients(@Param("tenantId") Long tenantId, @Param("perm") String perm, @Param("storeId") Long storeId);
}
