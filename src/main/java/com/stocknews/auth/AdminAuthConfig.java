package com.stocknews.auth;

import tools.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Wires the sign-in check for every call and the admin check for the admin calls (sectors and industries, AI prompts, job starts). Tests replace the {@link JwksSource} and the clock. */
@Configuration
public class AdminAuthConfig {

    @Bean
    AuthSettings authSettings(@Value("${auth.jwks-url:http://localhost:8083/api/v1/auth/jwks}") String jwksUrl,
                              @Value("${auth.issuer:folio-accounts-api}") String issuer,
                              @Value("${auth.refresh-seconds:30}") int refreshSeconds) {
        return new AuthSettings(jwksUrl, issuer, refreshSeconds);
    }

    @Bean
    @ConditionalOnMissingBean
    JwksSource jwksSource(AuthSettings settings) {
        return new HttpJwksSource(settings.jwksUrl());
    }

    @Bean
    @ConditionalOnMissingBean
    Clock authClock() {
        return Clock.systemUTC();
    }

    @Bean
    AccessTokenVerifier accessTokenVerifier(JwksSource source, AuthSettings settings, Clock authClock) {
        return new AccessTokenVerifier(source, settings, authClock);
    }

    @Bean
    FilterRegistrationBean<AdminOnlyFilter> adminOnlyFilter(AccessTokenVerifier verifier, ObjectMapper objectMapper) {
        FilterRegistrationBean<AdminOnlyFilter> registration = new FilterRegistrationBean<>(new AdminOnlyFilter(verifier, objectMapper));
        registration.addUrlPatterns("/api/research/sectors", "/api/research/sectors/*", "/api/prompts", "/api/prompts/*",
                "/api/digest/run", "/api/india/nse/sync", "/api/us/nasdaq/sync", "/api/mutual-funds/sync", "/api/ai/providers/claude",
                "/api/ai/providers/switches", "/api/ai/providers/switches/*", "/api/ai/providers/usage", "/api/ai/raw",
                "/api/ai/holdings-files/types/*",
                "/api/jobs", "/api/jobs/*");
        registration.setOrder(0);
        return registration;
    }

    /** Every {@code /api} call needs a valid token ({@code auth.require-sign-in}, on unless a test turns it off). Runs after the admin check. */
    @Bean
    @ConditionalOnProperty(name = "auth.require-sign-in", havingValue = "true", matchIfMissing = true)
    FilterRegistrationBean<SignedInFilter> signedInFilter(AccessTokenVerifier verifier, ObjectMapper objectMapper) {
        FilterRegistrationBean<SignedInFilter> registration = new FilterRegistrationBean<>(new SignedInFilter(verifier, objectMapper));
        registration.addUrlPatterns("/api/*");
        registration.setOrder(1);
        return registration;
    }
}
