package com.stocknews.common.logging;

import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OutboundCallLoggingInterceptorTest {

    @Test
    void dropsTheQueryString() {
        assertEquals("api.example.test/stable/profile", OutboundCallLoggingInterceptor.target(
                URI.create("https://api.example.test/stable/profile?apikey=secret")));
    }

    @Test
    void hidesPathsThatHoldCredentials() {
        assertEquals("api.telegram.org/[REDACTED]", OutboundCallLoggingInterceptor.target(
                URI.create("https://api.telegram.org/botsecret/sendMessage")));
        assertEquals("hooks.slack.com/[REDACTED]", OutboundCallLoggingInterceptor.target(
                URI.create("https://hooks.slack.com/services/T1/B2/secret")));
        assertEquals("hooks.example.test/services/[REDACTED]", OutboundCallLoggingInterceptor.target(
                URI.create("https://hooks.example.test/services/T1/B2/secret")));
    }
}
