package com.stocknews.india.groww;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.config.GrowwProperties;
import com.stocknews.mutualfund.MutualFundSourceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GrowwMutualFundClientTest {
    private static final String DETAIL = "https://groww.in/v1/api/data/mf/web/v2/scheme/search/";

    private MockRestServiceServer server;
    private GrowwMutualFundClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        GrowwProperties properties = new GrowwProperties();
        properties.setRequestIntervalMillis(0);
        client = new GrowwMutualFundClient(builder.build(), properties, new ObjectMapper());
    }

    private static String fixture(String name) throws IOException {
        return new ClassPathResource("groww/" + name).getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void readsAListPageWithABrowserUserAgent() throws IOException {
        server.expect(requestTo("https://groww.in/v1/api/search/v1/derived/scheme?available_for_investment=true"
                        + "&doc_type=scheme&page=2&size=100&sort_by=3"))
                .andExpect(header(HttpHeaders.USER_AGENT, new GrowwProperties().getUserAgent()))
                .andRespond(withSuccess(fixture("scheme-list.json"), MediaType.APPLICATION_JSON));

        assertEquals(3, client.fetchListPage(2, 100).funds().size());
        server.verify();
    }

    @Test
    void followsTheRedirectOfAnOldPageId() throws IOException {
        server.expect(requestTo(DETAIL + "old-regular-growth")).andRespond(withStatus(HttpStatus.PERMANENT_REDIRECT)
                .header(HttpHeaders.LOCATION, "/v1/api/data/mf/web/v2/scheme/search/new-regular-growth"));
        server.expect(requestTo(DETAIL + "new-regular-growth"))
                .andRespond(withSuccess(fixture("scheme-detail-regular.json"), MediaType.APPLICATION_JSON));

        assertEquals("122640", client.fetchDetail("old-regular-growth").orElseThrow().schemeCode());
        server.verify();
    }

    @Test
    void followsTheSearchIdOfA308WithoutLocationAsGrowwSendsIt() throws IOException {
        server.expect(requestTo(DETAIL + "parag-parikh-long-term-value-fund-regular-growth"))
                .andRespond(withStatus(HttpStatus.PERMANENT_REDIRECT).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"scheme_code\":null,\"search_id\":\"parag-parikh-flexi-cap-fund-regular-growth\"}"));
        server.expect(requestTo(DETAIL + "parag-parikh-flexi-cap-fund-regular-growth"))
                .andRespond(withSuccess(fixture("scheme-detail-regular.json"), MediaType.APPLICATION_JSON));

        assertEquals("122640", client.fetchDetail("parag-parikh-long-term-value-fund-regular-growth").orElseThrow()
                .schemeCode());
        server.verify();
    }

    @Test
    void a308ThatNamesNoPageIsAFailure() {
        server.expect(requestTo(DETAIL + "gone")).andRespond(withStatus(HttpStatus.PERMANENT_REDIRECT)
                .contentType(MediaType.APPLICATION_JSON).body("{\"search_id\":null}"));

        assertThrows(MutualFundSourceException.class, () -> client.fetchDetail("gone"));
    }

    @Test
    void neverRetriesA429AndPassesOnTheWait() {
        server.expect(ExpectedCount.once(), requestTo(DETAIL + "some-fund"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "120"));

        MutualFundSourceException limit = assertThrows(MutualFundSourceException.class,
                () -> client.fetchDetail("some-fund"));

        assertTrue(limit.isRateLimited());
        assertEquals(Duration.ofSeconds(120), limit.getRetryAfter().orElseThrow());
        server.verify();
    }

    @Test
    void retriesAServerErrorOnceThenGivesUp() {
        server.expect(ExpectedCount.twice(), requestTo(DETAIL + "some-fund"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        MutualFundSourceException failure = assertThrows(MutualFundSourceException.class,
                () -> client.fetchDetail("some-fund"));

        assertTrue(!failure.isRateLimited());
        server.verify();
    }

    @Test
    void anUnknownPageIsEmptyAndSlugsAreEncoded() {
        server.expect(requestTo(DETAIL + "sbi-children%E2%80%99s-fund")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertTrue(client.fetchDetail("sbi-children’s-fund").isEmpty());
        server.verify();
    }
}
