package com.storepilot.common.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.storepilot.common.security.AuthContext;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Set;

/**
 * MyBatis-Plus 拦截器：
 * 1. 租户行拦截器（自动为租户表追加 tenant_id 条件，作为应用层显式校验之外的第二道防线）
 * 2. 分页插件
 * 说明：MyBatis-Plus 仅用于 ORM，禁止自动建表；表结构完全由 Flyway 迁移管理。
 */
@Configuration
public class MybatisPlusConfig {

    /** 无 tenant_id 或属于平台级的表不参与自动租户过滤（查询时由服务层显式控制） */
    private static final Set<String> IGNORE_TABLES = Set.of(
            "sys_user", "sys_permission", "sys_login_log", "sys_file",
            "aud_operation_log", "tnt_plan", "tnt_tenant", "tnt_subscription",
            "ntf_template", "flyway_schema_history"
    );

    @Bean
    public com.baomidou.mybatisplus.autoconfigure.ConfigurationCustomizer pgLocalDateTimeCustomizer() {
        return configuration -> configuration.getTypeHandlerRegistry().register(java.time.LocalDateTime.class, new PgLocalDateTimeTypeHandler());
    }

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
            @Override
            public Expression getTenantId() {
                Long tid = AuthContext.tenantId();
                return new LongValue(tid == null ? -1L : tid);
            }

            @Override
            public String getTenantIdColumn() {
                return "tenant_id";
            }

            @Override
            public boolean ignoreTable(String tableName) {
                if (tableName == null) return true;
                String t = tableName.replace("\"", "").toLowerCase();
                if (t.contains(".")) {
                    t = t.substring(t.lastIndexOf('.') + 1);
                }
                // 无租户上下文（登录前、平台管理端、后台任务）时不自动拼接，由服务层显式控制
                return AuthContext.tenantId() == null || IGNORE_TABLES.contains(t);
            }
        }));
        PaginationInnerInterceptor pagination = new PaginationInnerInterceptor(DbType.POSTGRE_SQL);
        pagination.setMaxLimit(200L);
        pagination.setOverflow(false);
        interceptor.addInnerInterceptor(pagination);
        return interceptor;
    }
}
