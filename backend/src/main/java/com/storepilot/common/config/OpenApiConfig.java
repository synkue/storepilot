package com.storepilot.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI storePilotOpenApi() {
        final String scheme = "bearerAuth";
        return new OpenAPI()
                .info(new Info()
                        .title("StorePilot 店航 API 文档")
                        .version("v1")
                        .description("多租户智能门店经营管理平台 REST API。所有接口统一前缀 /api/v1，统一响应结构 {code,message,data,timestamp}；"
                                + "业务错误通过 code 区分（40000 参数错误、40100 未登录、40300 无权限、40400 不存在、40900 冲突、42200 业务校验失败）。"
                                + "除登录外均需在 Header 携带 Authorization: Bearer <token>。")
                        .contact(new Contact().name("StorePilot Team")))
                .components(new Components().addSecuritySchemes(scheme,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(scheme));
    }
}
