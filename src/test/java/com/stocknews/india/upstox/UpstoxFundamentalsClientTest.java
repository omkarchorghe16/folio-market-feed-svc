package com.stocknews.india.upstox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.config.UpstoxProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class UpstoxFundamentalsClientTest {
    private static final String RATIOS_URL = "https://api.upstox.com/v2/fundamentals/INE002A01018/key-ratios";

    private MockRestServiceServer server;
    private UpstoxFundamentalsClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        UpstoxProperties properties = new UpstoxProperties();
        properties.setAccessToken("analytics-token");
        client = new UpstoxFundamentalsClient(builder.build(), properties, new ObjectMapper());
    }

    @Test
    void parsesRatiosAndLeavesOutMissingValues() {
        server.expect(requestTo(RATIOS_URL))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer analytics-token"))
                .andRespond(withSuccess("""
                        {"status":"success","data":[
                          {"name":"P/E","company_value":"19.53","sector_value":"17.3"},
                          {"name":"ROE","company_value":"8.69%","sector_value":"16.96%"},
                          {"name":"ROCE","company_value":"-","sector_value":"-"}]}
                        """, MediaType.APPLICATION_JSON));

        var values = client.fetchKeyRatios("INE002A01018").orElseThrow().values();

        assertEquals(new BigDecimal("19.53"), values.get("P/E"));
        assertEquals(new BigDecimal("8.69"), values.get("ROE"));
        assertFalse(values.containsKey("ROCE"));
        server.verify();
    }

    @Test
    void treatsAnUnknownIsinAsNoData() {
        server.expect(requestTo(RATIOS_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertTrue(client.fetchKeyRatios("INE002A01018").isEmpty());
    }

    @Test
    void reportsARateLimitAs429() {
        server.expect(requestTo(RATIOS_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> client.fetchKeyRatios("INE002A01018"));

        assertEquals(429, exception.getStatusCode().value());
    }
}
