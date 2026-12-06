package com.stocknews.india.upstox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.config.UpstoxProperties;
import com.stocknews.dto.IndiaIpoDetail;
import com.stocknews.dto.IpoListing;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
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

class UpstoxIpoClientTest {
    private static final String PAGE_1 = "https://api.upstox.com/v2/ipos"
            + "?status=upcoming&page_number=1&records_per_page=30&issue_type=regular";
    private static final String PAGE_2 = PAGE_1.replace("page_number=1", "page_number=2");

    private MockRestServiceServer server;
    private UpstoxProperties properties;
    private UpstoxIpoClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        properties = new UpstoxProperties();
        properties.setAccessToken("analytics-token");
        client = new UpstoxIpoClient(builder.build(), properties, new ObjectMapper());
    }

    private static String page(int number, int totalPages, String name) {
        return """
                {"status":"success","data":[{"id":"%1$s-ipo","symbol":null,"name":"%1$s IPO ","status":"upcoming",
                 "isin":null,"issue_type":"regular","issue_size":153.0,"industry":"Engineering",
                 "minimum_price":225.0,"maximum_price":240.0,"bidding_start_date":"2026-12-08",
                 "bidding_end_date":"2026-12-10","total_subscription":"1.85"}],
                 "meta_data":{"page":{"page_number":%2$d,"total_pages":%3$d}}}
                """.formatted(name, number, totalPages);
    }

    @Test
    void readsEveryPageUpToTheLimitAndConvertsCroresToRupees() {
        server.expect(requestTo(PAGE_1)).andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer analytics-token"))
                .andRespond(withSuccess(page(1, 2, "Mehta"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(PAGE_2)).andRespond(withSuccess(page(2, 2, "Milestone"), MediaType.APPLICATION_JSON));

        List<IpoListing> listings = client.fetchIpos("upcoming", "regular", 3);

        assertEquals(2, listings.size());
        IpoListing first = listings.get(0);
        assertEquals("Mehta", first.name());
        assertEquals("upcoming", first.status());
        assertEquals(new BigDecimal("1530000000"), first.offerSize());
        assertEquals("INR", first.currency());
        assertEquals(LocalDate.of(2026, 12, 8), first.date());
        assertEquals(LocalDate.of(2026, 12, 10), first.endDate());
        assertEquals(new BigDecimal("1.85"), first.subscription());
        assertNull(first.symbol());
    }

    @Test
    void stopsAtTheMaximumNumberOfPages() {
        server.expect(requestTo(PAGE_1)).andRespond(withSuccess(page(1, 6, "Mehta"), MediaType.APPLICATION_JSON));

        assertEquals(1, client.fetchIpos("upcoming", "regular", 1).size());
        server.verify();
    }

    @Test
    void readsOneIpoWithItsTimelineAndOnlyWebLinks() {
        server.expect(requestTo("https://api.upstox.com/v2/ipos/foodlink-ipo")).andRespond(withSuccess("""
                {"status":"success","data":{"id":"foodlink-ipo","symbol":"FOODLINK","name":"Foodlink IPO",
                 "status":"listed","issue_type":"regular","issue_size":360.0,"minimum_price":181.0,
                 "maximum_price":191.0,"bidding_start_date":"2026-11-26","bidding_end_date":"2026-11-30",
                 "lot_size":78,"minimum_quantity":78,"face_value":2.0,"cut_off_price":191.0,"listing_price":192.0,
                 "listing_exchange":"BSE,NSE","rhp_url":"https://example.test/rhp.pdf","drhp_url":"javascript:alert(1)",
                 "timeline":{"allotment_date":"2026-12-02","listing_date":"2026-12-03"},
                 "registrar_info":{"name":"MUFG","website":"https://in.mpms.mufg.com/"},
                 "investors":[{"category":"IND","description":null}]}}
                """, MediaType.APPLICATION_JSON));

        IndiaIpoDetail detail = client.fetchIpo("foodlink-ipo");

        assertEquals("FOODLINK", detail.listing().symbol());
        assertEquals(78, detail.lotSize());
        assertEquals(new BigDecimal("192.0"), detail.listingPrice());
        assertEquals("https://example.test/rhp.pdf", detail.rhpUrl());
        assertNull(detail.drhpUrl());
        assertEquals(LocalDate.of(2026, 12, 3), detail.timeline().listingDate());
        assertEquals("MUFG", detail.registrar().name());
        assertEquals("IND", detail.investors().get(0).category());
    }

    @Test
    void mapsProviderFailures() {
        server.expect(requestTo(PAGE_1)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(ResponseStatusException.class,
                () -> client.fetchIpos("upcoming", "regular", 3)).getStatusCode());

        server.reset();
        server.expect(requestTo("https://api.upstox.com/v2/ipos/nope")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class, () -> client.fetchIpo("nope")).getStatusCode());

        properties.setAccessToken("");
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(ResponseStatusException.class,
                () -> client.fetchIpos("upcoming", "regular", 3)).getStatusCode());
    }

    @Test
    void dropsTheIpoSuffixFromNames() {
        assertEquals("BoAt", UpstoxIpoClient.cleanName("BoAt IPO "));
        assertEquals("IPO Holdings Ltd", UpstoxIpoClient.cleanName("IPO Holdings Ltd"));
    }
}
