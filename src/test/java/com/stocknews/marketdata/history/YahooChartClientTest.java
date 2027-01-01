package com.stocknews.marketdata.history;

import com.stocknews.common.config.AppProperties;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.history.PriceHistory.Dividend;
import com.stocknews.marketdata.history.PriceHistory.WeekClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class YahooChartClientTest {
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private YahooChartClient client;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        properties.getApis().setYahooBaseUrl("https://yahoo.test");
        client = new YahooChartClient(builder.build(), properties, JsonMapper.builder().build());
    }

    @Test
    void readsPricesAndDividendsOnTheDayOfTheExchangeAndSkipsWeeksWithoutAPrice() {
        // 1767205800 is 31 Dec 2025 18:30 UTC, already 1 Jan 2026 in India.
        server.expect(requestTo(containsString("/v8/finance/chart/TCS.NS"))).andRespond(withSuccess("""
                {"chart":{"result":[{"meta":{"gmtoffset":19800},"timestamp":[1767205800,1767810600],
                "events":{"dividends":{"2":{"amount":6,"date":1767810600},"1":{"amount":5.5,"date":1767205800}}},
                "indicators":{"quote":[{"close":[100.5,null]}]}}]}}""", MediaType.APPLICATION_JSON));

        PriceHistory history = client.fetch(SectorMarket.INDIA, "TCS").orElseThrow();

        LocalDate first = LocalDate.of(2026, 1, 1);
        assertThat(history.closes()).containsExactly(new WeekClose(first, new BigDecimal("100.5")));
        assertThat(history.dividends()).containsExactly(new Dividend(first, new BigDecimal("5.5")),
                new Dividend(first.plusDays(7), new BigDecimal("6")));
    }

    @Test
    void looksOnBseForACompanyThatNseDoesNotHave() {
        server.expect(requestTo(containsString("/SMALL.NS"))).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(containsString("/SMALL.BO"))).andRespond(withSuccess(
                "{\"chart\":{\"result\":[{\"timestamp\":[1767205800],\"indicators\":{\"quote\":[{\"close\":[7]}]}}]}}",
                MediaType.APPLICATION_JSON));

        assertThat(client.fetch(SectorMarket.INDIA, "SMALL")).isPresent();
        server.verify();
    }

    @Test
    void namesTheIndexAndShareClassesAsYahooDoes() {
        assertThat(YahooChartClient.yahooNames(SectorMarket.US, "INDEX")).containsExactly("^GSPC");
        assertThat(YahooChartClient.yahooNames(SectorMarket.INDIA, "INDEX")).containsExactly("^NSEI");
        assertThat(YahooChartClient.yahooNames(SectorMarket.US, "BRK.B")).containsExactly("BRK-B");
    }

    @Test
    void saysWhenYahooDoesNotAnswer() {
        server.expect(requestTo(containsString("/TEST"))).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThatThrownBy(() -> client.fetch(SectorMarket.US, "TEST")).isInstanceOf(ResponseStatusException.class);
    }
}
