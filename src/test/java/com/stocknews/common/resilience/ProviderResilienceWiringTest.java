package com.stocknews.common.resilience;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/** The application's own RestClient beans really go through the circuit breaker and the retry, against a real local server. */
@SpringBootTest
@TestPropertySource(properties = {
        "app.notifications.slack.webhook-url=",
        "app.notifications.telegram.bot-token=",
        "app.notifications.telegram.chat-id=",
        "app.apis.finnhub-key=",
        "app.apis.newsapi-key=",
        "resilience.retry-wait-millis=1",
        "resilience.window-size=4",
        "resilience.minimum-calls=4"
})
class ProviderResilienceWiringTest {
    private HttpServer server;
    private final AtomicInteger requests = new AtomicInteger();
    private volatile int status = 200;

    @Autowired
    private RestClient restClient;

    @BeforeEach
    void startProvider() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopProvider() {
        server.stop(0);
    }

    private int get() {
        return restClient.get().uri("http://127.0.0.1:" + server.getAddress().getPort() + "/x")
                .exchange((request, response) -> response.getStatusCode().value());
    }

    @Test
    void aGetThatGetsABadGatewayIsTriedOnceMoreAndRepeatedFailuresOpenTheCircuit() {
        status = 503;
        assertEquals(503, get());
        assertEquals(2, requests.get(), "one try and one retry");

        assertEquals(503, get());
        assertEquals(4, requests.get());

        // Four failures in the window of four: the circuit is open, so the provider is not called again.
        assertThrows(ResourceAccessException.class, this::get);
        assertEquals(4, requests.get());
    }
}
