package com.stocknews.marketdata.us.finnhub;

import com.stocknews.common.config.AppProperties;
import com.stocknews.ipo.IpoListing;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class FinnhubIpoClientTest {
    private static final String URL = "https://finnhub.io/api/v1/calendar/ipo?from=2026-12-01&to=2027-01-31";
    private static final LocalDate FROM = LocalDate.of(2026, 12, 1);
    private static final LocalDate TO = LocalDate.of(2027, 1, 31);

    private MockRestServiceServer server;
    private AppProperties properties;
    private FinnhubIpoClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        properties = new AppProperties();
        properties.getApis().setFinnhubKey("test-key");
        client = new FinnhubIpoClient(builder.build(), properties, JsonMapper.builderWithJackson2Defaults().build());
    }

    @Test
    void mapsTheCalendarAndSendsTheKeyInAHeader() {
        server.expect(requestTo(URL)).andExpect(header("X-Finnhub-Token", "test-key"))
                .andRespond(withSuccess("""
                        {"ipoCalendar":[
                          {"date":"2026-12-04","exchange":"NASDAQ Global","name":"Football Manager SPAC Inc.",
                           "numberOfShares":10000000,"price":"14.00-16.00","status":"expected","symbol":"FBLLU",
                           "totalSharesValue":115000000},
                          {"date":"2026-12-03","exchange":null,"name":"KINGTITAN TECHNOLOGY Ltd","numberOfShares":null,
                           "price":null,"status":"withdrawn","symbol":null,"totalSharesValue":null},
                          {"date":null,"name":"No date","status":"filed"}]}
                        """, MediaType.APPLICATION_JSON));

        List<IpoListing> listings = client.fetchCalendar(FROM, TO);

        assertEquals(2, listings.size());
        IpoListing priced = listings.get(0);
        assertEquals("FBLLU", priced.id());
        assertEquals("expected", priced.status());
        assertEquals(new BigDecimal("14.00"), priced.priceLow());
        assertEquals(new BigDecimal("16.00"), priced.priceHigh());
        assertEquals(10_000_000L, priced.shares());
        assertEquals("USD", priced.currency());
        IpoListing withdrawn = listings.get(1);
        assertNull(withdrawn.symbol());
        assertEquals("kingtitan-technology-ltd-2026-12-03", withdrawn.id());
        assertNull(withdrawn.priceLow());
    }

    @Test
    void readsASinglePriceAsBothEnds() {
        assertEquals(new BigDecimal("10.00"), FinnhubIpoClient.priceRange("10.00")[0]);
        assertEquals(new BigDecimal("10.00"), FinnhubIpoClient.priceRange("10.00")[1]);
        assertNull(FinnhubIpoClient.priceRange("TBD")[0]);
    }

    @Test
    void passesOnARateLimitAndARefusedKey() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS,
                assertThrows(ResponseStatusException.class, () -> client.fetchCalendar(FROM, TO)).getStatusCode());

        server.reset();
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
                assertThrows(ResponseStatusException.class, () -> client.fetchCalendar(FROM, TO)).getStatusCode());
    }

    @Test
    void failsWithoutAKeyAndOnMalformedAnswers() {
        server.expect(requestTo(URL)).andRespond(withSuccess("not json", MediaType.APPLICATION_JSON));
        assertEquals(HttpStatus.BAD_GATEWAY,
                assertThrows(ResponseStatusException.class, () -> client.fetchCalendar(FROM, TO)).getStatusCode());

        properties.getApis().setFinnhubKey(" ");
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
                assertThrows(ResponseStatusException.class, () -> client.fetchCalendar(FROM, TO)).getStatusCode());
    }
}
