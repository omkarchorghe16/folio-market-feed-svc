package com.stocknews.common.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.auth.AccessTokenVerifier;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Registers the rate limit of the AI calls, after the admin check (order 0) and before the controllers. */
@Configuration
public class RateLimitConfig {

    @Bean
    FilterRegistrationBean<AiRateLimitFilter> aiRateLimitFilter(RateLimitProperties properties,
                                                                AccessTokenVerifier verifier,
                                                                ObjectMapper objectMapper, MeterRegistry meters) {
        FilterRegistrationBean<AiRateLimitFilter> registration =
                new FilterRegistrationBean<>(new AiRateLimitFilter(properties, verifier, objectMapper, meters));
        registration.addUrlPatterns("/api/*");
        registration.setOrder(1);
        return registration;
    }
}
