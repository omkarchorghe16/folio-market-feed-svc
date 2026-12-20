package com.stocknews.common.ratelimit;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Limits per minute of the AI endpoints (see application.yml); 0 turns a limit off. */
@Component
@ConfigurationProperties(prefix = "ratelimit")
@Data
public class RateLimitProperties {
    private boolean enabled = true;
    /** AI calls one signed-in person may start per minute. */
    private int aiPerUserPerMinute = 6;
    /** AI calls one client address may start per minute, signed in or not. */
    private int aiPerAddressPerMinute = 20;
}
