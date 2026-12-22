package com.stocknews.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.auth.AccessTokenVerifier;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Registers the Claude access check after the admin and sign-in checks (orders 0 and 1) and before the controllers. */
@Configuration
class AiProviderAccessConfig {

    @Bean
    FilterRegistrationBean<AiProviderAccessFilter> aiProviderAccessFilter(AccessTokenVerifier verifier,
            AiProviderSettings settings, ObjectMapper objectMapper) {
        FilterRegistrationBean<AiProviderAccessFilter> registration =
                new FilterRegistrationBean<>(new AiProviderAccessFilter(verifier, settings, objectMapper));
        registration.addUrlPatterns("/api/*");
        registration.setOrder(2);
        return registration;
    }
}
