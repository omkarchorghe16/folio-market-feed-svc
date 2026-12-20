package com.stocknews.common.ratelimit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.test.context.TestPropertySource;

/** The application registers the AI rate limit for every /api call, after the admin check, with the configured limits. */
@SpringBootTest
@TestPropertySource(properties = {
        "app.notifications.slack.webhook-url=",
        "app.notifications.telegram.bot-token=",
        "app.notifications.telegram.chat-id=",
        "app.apis.finnhub-key=",
        "app.apis.newsapi-key=",
        "ratelimit.ai-per-user-per-minute=4",
        "ratelimit.ai-per-address-per-minute=9"
})
class AiRateLimitWiringTest {

    @Autowired
    private FilterRegistrationBean<AiRateLimitFilter> registration;

    @Autowired
    private RateLimitProperties properties;

    @Test
    void theFilterIsRegisteredForTheApiAfterTheAdminCheck() {
        assertTrue(registration.getUrlPatterns().contains("/api/*"));
        assertEquals(1, registration.getOrder());
        assertTrue(registration.isEnabled());
    }

    @Test
    void theLimitsComeFromTheConfiguration() {
        assertEquals(4, properties.getAiPerUserPerMinute());
        assertEquals(9, properties.getAiPerAddressPerMinute());
        assertTrue(properties.isEnabled());
    }
}
