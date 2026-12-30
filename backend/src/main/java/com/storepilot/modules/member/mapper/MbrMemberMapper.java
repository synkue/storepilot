package com.storepilot.modules.member.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.storepilot.modules.member.entity.MbrMember;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface MbrMemberMapper extends BaseMapper<MbrMember> {

    @Select("SELECT * FROM mbr_member WHERE id = #{id} AND tenant_id = #{tenantId} FOR UPDATE")
    MbrMember selectForUpdate(@Param("id") Long id, @Param("tenantId") Long tenantId);
}
