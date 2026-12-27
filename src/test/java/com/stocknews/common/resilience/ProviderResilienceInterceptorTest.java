package com.stocknews.common.resilience;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;

class ProviderResilienceInterceptorTest {
    private SimpleMeterRegistry meters;
    private ProviderResilience resilience;
    private ProviderResilienceInterceptor interceptor;

    /** What the fake provider answers, in order: a Integer is a status, an IOException is thrown. */
    private final Deque<Object> script = new ArrayDeque<>();
    private final List<String> calls = new ArrayList<>();

    @BeforeEach
    void setUp() {
        ResilienceProperties properties = new ResilienceProperties();
        properties.setWindowSize(4);
        properties.setMinimumCalls(4);
        properties.setFailureRatePercent(50);
        properties.setOpenSeconds(60);
        properties.setRetryAttempts(2);
        properties.setRetryWaitMillis(1);
        meters = new SimpleMeterRegistry();
        resilience = new ProviderResilience(properties, meters);
        interceptor = new ProviderResilienceInterceptor(resilience, meters);
    }

    private ClientHttpRequestExecution fake() {
        return (request, body) -> {
            calls.add(request.getMethod() + " " + request.getURI().getHost());
            Object next = script.isEmpty() ? 200 : script.poll();
            if (next instanceof IOException failure) {
                throw failure;
            }
            return new MockClientHttpResponse(new byte[0], HttpStatus.valueOf((Integer) next));
        };
    }

    private ClientHttpResponse call(HttpMethod method, String host) throws IOException {
        return interceptor.intercept(new MockClientHttpRequest(method, URI.create("https://" + host + "/x")), new byte[0], fake());
    }

    @Test
    void aModelThatKeepsFailingDoesNotStopTheOtherModelsOfTheSameHost() throws IOException {
        for (int i = 0; i < 4; i++) {
            script.add(503);
            post("busy-model");
        }
        assertThrows(ProviderUnavailableException.class, () -> post("busy-model"));

        assertEquals(200, post("other-model").getStatusCode().value());
    }

    private ClientHttpResponse post(String model) throws IOException {
        URI uri = URI.create("https://ai.example.com/v1/models/" + model + ":generateContent");
        return interceptor.intercept(new MockClientHttpRequest(HttpMethod.POST, uri), new byte[0], fake());
    }

    @Test
    void aGetIsTriedAgainAfterABadGatewayAndAnswersWithTheSecondTry() throws IOException {
        script.add(503);
        script.add(200);

        assertEquals(200, call(HttpMethod.GET, "api.example.com").getStatusCode().value());
        assertEquals(2, calls.size());
        assertEquals(1.0, meters.get("provider.call.retries").tag("host", "api.example.com").counter().count());
    }

    @Test
    void aGetIsTriedAgainAfterAFailedConnectionButNotAfterAReadTimeout() throws IOException {
        script.add(new ConnectException("refused"));
        script.add(200);
        assertEquals(200, call(HttpMethod.GET, "api.example.com").getStatusCode().value());
        assertEquals(2, calls.size());

        calls.clear();
        script.add(new SocketTimeoutException("Read timed out"));
        assertThrows(SocketTimeoutException.class, () -> call(HttpMethod.GET, "api.example.com"));
        assertEquals(1, calls.size());
    }

    @Test
    void aTooManyRequestsAnswerAndAPostAreNeverTriedAgain() throws IOException {
        script.add(429);
        assertEquals(429, call(HttpMethod.GET, "api.example.com").getStatusCode().value());
        assertEquals(1, calls.size());

        calls.clear();
        script.add(503);
        assertEquals(503, call(HttpMethod.POST, "api.example.com").getStatusCode().value());
        assertEquals(1, calls.size());
    }

    @Test
    void theLastAnswerIsReturnedWhenEveryTryFails() throws IOException {
        script.add(502);
        script.add(502);

        assertEquals(502, call(HttpMethod.GET, "api.example.com").getStatusCode().value());
        assertEquals(2, calls.size());
    }

    @Test
    void repeatedServerErrorsOpenTheCircuitSoLaterCallsFailAtOnceWithoutAProviderCall() throws IOException {
        for (int i = 0; i < 4; i++) {
            script.add(500);
            assertEquals(500, call(HttpMethod.POST, "down.example.com").getStatusCode().value());
        }
        calls.clear();

        assertThrows(ProviderUnavailableException.class, () -> call(HttpMethod.POST, "down.example.com"));
        assertThrows(ProviderUnavailableException.class, () -> call(HttpMethod.GET, "down.example.com"));
        assertEquals(0, calls.size());
        assertEquals(CircuitBreaker.State.OPEN, resilience.breakerFor("down.example.com").getState());
    }

    @Test
    void aProviderThatKeepsAnsweringTooManyRequestsOrClientErrorsIsNotCountedAsDown() throws IOException {
        for (int i = 0; i < 10; i++) {
            script.add(i % 2 == 0 ? 429 : 404);
            call(HttpMethod.GET, "quota.example.com");
        }

        assertEquals(CircuitBreaker.State.CLOSED, resilience.breakerFor("quota.example.com").getState());
    }

    @Test
    void eachHostHasItsOwnCircuit() throws IOException {
        for (int i = 0; i < 4; i++) {
            script.add(new ConnectException("refused"));
            assertThrows(ConnectException.class, () -> call(HttpMethod.POST, "down.example.com"));
        }

        assertEquals(CircuitBreaker.State.OPEN, resilience.breakerFor("down.example.com").getState());
        assertEquals(200, call(HttpMethod.GET, "fine.example.com").getStatusCode().value());
        assertEquals(CircuitBreaker.State.CLOSED, resilience.breakerFor("fine.example.com").getState());
    }

    @Test
    void theCircuitIsReportedAsMetricsNamedByHostOnly() throws IOException {
        call(HttpMethod.GET, "api.example.com");

        assertFalse(meters.find("resilience4j.circuitbreaker.state").tag("name", "api.example.com").gauges().isEmpty());
    }
}
