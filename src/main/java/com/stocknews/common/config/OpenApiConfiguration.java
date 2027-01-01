package com.stocknews.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@SecurityScheme(name = OpenApiConfiguration.ACCESS_TOKEN, type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT",
        description = "The access token of a sign in. Run POST /api/v1/auth/login (or "
                + "/api/v1/auth/admin/login) in the Swagger of folio-accounts-api, copy accessToken from "
                + "the answer and paste it here, without the word Bearer. It is valid for a few minutes.")
@Configuration
public class OpenApiConfiguration {
    /** Gives Swagger its Authorize button. Every call is marked as needing it, except one with an empty @SecurityRequirements. */
    public static final String ACCESS_TOKEN = "accessToken";

    @Bean
    public OpenAPI stockNewsOpenApi() {
        return new OpenAPI().addSecurityItem(new SecurityRequirement().addList(ACCESS_TOKEN)).info(new Info()
                .title("Stock News Scheduler API")
                .version("1.0.0")
                .description("""
                        Market data, AI analyses and news of Folio Pro: combined US and India market data, symbol lists, IPOs, \
                        ETFs, mutual funds, the AI analyses with their prompts and providers, the news digest and the switches \
                        of the scheduled jobs. Every call except GET /api/digest/health needs "Authorization: Bearer" with an \
                        access token of folio-accounts-api (401 without one); a call marked "Admin only" needs an admin's (403)."""));
    }
}
