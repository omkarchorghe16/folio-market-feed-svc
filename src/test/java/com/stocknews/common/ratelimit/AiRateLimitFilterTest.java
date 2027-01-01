package com.stocknews.common.ratelimit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.ObjectMapper;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import com.stocknews.auth.AccessTokenVerifier;
import com.stocknews.auth.AuthenticatedUser;
import com.stocknews.auth.InvalidTokenException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class AiRateLimitFilterTest {
    // Built as Spring Boot builds its own: with the date module and the ProblemDetail mixin the filter relies on.
    private final ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults()
            .addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class).build();
    private final AtomicInteger reachedController = new AtomicInteger();
    private RateLimitProperties properties;
    private AccessTokenVerifier verifier;
    private SimpleMeterRegistry meters;
    private AiRateLimitFilter filter;

    @BeforeEach
    void setUp() throws Exception {
        properties = new RateLimitProperties();
        properties.setAiPerUserPerMinute(2);
        properties.setAiPerAddressPerMinute(3);
        verifier = mock(AccessTokenVerifier.class);
        when(verifier.verify("token-of-7")).thenReturn(new AuthenticatedUser(7, false));
        when(verifier.verify("token-of-8")).thenReturn(new AuthenticatedUser(8, false));
        when(verifier.verify("bad")).thenThrow(new InvalidTokenException("bad"));
        meters = new SimpleMeterRegistry();
        filter = new AiRateLimitFilter(properties, verifier, mapper, meters);
    }

    private MockHttpServletResponse call(String method, String path, String forwardedFor, String token)
            throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRemoteAddr("10.0.0.1");
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        if (token != null) {
            request.addHeader("Authorization", "Bearer " + token);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                reachedController.incrementAndGet();
            }
        });
        return response;
    }

    @Test
    void theFourthCallFromOneAddressInAMinuteIsRefusedWithAProblemAndRetryAfter() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertEquals(200, call("POST", "/api/stocks/us/analysis", "203.0.113.5", null).getStatus());
        }
        MockHttpServletResponse refused = call("POST", "/api/stocks/us/analysis", "203.0.113.5", null);

        assertEquals(429, refused.getStatus());
        assertEquals(3, reachedController.get());
        assertTrue(Long.parseLong(refused.getHeader("Retry-After")) >= 1);
        assertTrue(refused.getContentType().startsWith("application/problem+json"));
        JsonNode body = mapper.readTree(refused.getContentAsString());
        assertEquals(429, body.get("status").asInt(0));
        assertTrue(body.get("detail").asString("").startsWith("Too many analysis requests. Try again in "));
        assertEquals(body.get("detail").asString(""), body.get("message").asString(""));
        assertEquals("/api/stocks/us/analysis", body.get("instance").asString(""));
        // Another address is not affected.
        assertEquals(200, call("POST", "/api/stocks/us/analysis", "203.0.113.6", null).getStatus());
    }

    @Test
    void onlyTheLastForwardedAddressCountsSoWritingAnotherOneDoesNotHelp() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertEquals(200, call("POST", "/api/screener", "1.1.1." + i + ", 203.0.113.5", null).getStatus());
        }

        assertEquals(429, call("POST", "/api/screener", "9.9.9.9, 203.0.113.5", null).getStatus());
    }

    @Test
    void withoutTheHeaderTheConnectionAddressIsUsed() throws Exception {
        for (int i = 0; i < 3; i++) {
            call("POST", "/api/crypto/analysis", null, null);
        }

        assertEquals(429, call("POST", "/api/crypto/analysis", null, null).getStatus());
    }

    @Test
    void aSignedInPersonHasTheirOwnLimitWhateverTheAddress() throws Exception {
        assertEquals(200, call("POST", "/api/stocks/us/analysis", "203.0.113.1", "token-of-7").getStatus());
        assertEquals(200, call("POST", "/api/stocks/us/analysis", "203.0.113.2", "token-of-7").getStatus());

        assertEquals(429, call("POST", "/api/stocks/us/analysis", "203.0.113.3", "token-of-7").getStatus());
        // Someone else, from a fresh address, is fine.
        assertEquals(200, call("POST", "/api/stocks/us/analysis", "203.0.113.4", "token-of-8").getStatus());
        assertEquals(1.0, meters.get("ratelimit.requests").tag("scope", "user").tag("result", "rejected").counter().count());
    }

    @Test
    void aWrongTokenIsNotAnErrorItJustFallsBackToTheAddressLimit() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertEquals(200, call("POST", "/api/stocks/us/analysis", "203.0.113.9", "bad").getStatus());
        }

        assertEquals(429, call("POST", "/api/stocks/us/analysis", "203.0.113.9", "bad").getStatus());
    }

    @Test
    void everyAiEndpointIsLimitedAndNothingElseIs() throws Exception {
        properties.setAiPerAddressPerMinute(1);
        String[] limited = {"/api/crypto/analysis", "/api/etf-types/US/analysis", "/api/etfs/india/analysis", "/api/etfs/us/splits/analysis",
            "/api/ipo/us/ABC1/analysis", "/api/mutual-funds/analysis", "/api/screener", "/api/stocks/india/analysis",
            "/api/research/sectors/3/analyses", "/api/research/sectors/3/industries/4/analyses"};
        int address = 0;
        for (String path : limited) {
            String from = "198.51.100." + address++;
            assertEquals(200, call("POST", path, from, null).getStatus(), path);
            assertEquals(429, call("POST", path, from, null).getStatus(), path);
        }

        // Reads, saved screens and the other calls pass however often they come.
        for (int i = 0; i < 10; i++) {
            assertEquals(200, call("GET", "/api/stocks/us/analysis", "198.51.100.200", null).getStatus());
            assertEquals(200, call("POST", "/api/screener/saved", "198.51.100.200", null).getStatus());
            assertEquals(200, call("POST", "/api/research/sectors", "198.51.100.200", null).getStatus());
            assertEquals(200, call("GET", "/api/etfs/us/analysis", "198.51.100.200", null).getStatus());
        }
    }

    @Test
    void aLimitOfZeroAndTheMasterSwitchTurnTheLimitOff() throws Exception {
        properties.setAiPerAddressPerMinute(0);
        for (int i = 0; i < 20; i++) {
            assertEquals(200, call("POST", "/api/screener", "203.0.113.7", null).getStatus());
        }
        properties.setAiPerAddressPerMinute(1);
        properties.setEnabled(false);
        for (int i = 0; i < 5; i++) {
            assertEquals(200, call("POST", "/api/screener", "203.0.113.8", null).getStatus());
        }
        assertNotNull(meters);
    }
}
