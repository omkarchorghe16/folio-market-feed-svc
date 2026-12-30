package com.stocknews.mutualfund.nav;

import com.stocknews.mutualfund.MutualFundSourceException;
import com.stocknews.mutualfund.nav.NavHistory.NavPoint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MfApiNavClientTest {
    private MockRestServiceServer server;
    private MfApiNavClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new MfApiNavClient(builder.build(), new MfApiProperties());
    }

    @Test
    void readsTheNavsOldestFirstAndLeavesOutUnusableDays() {
        server.expect(requestTo("https://api.mfapi.in/mf/122639")).andRespond(withSuccess("""
                {"meta":{"scheme_code":122639},"status":"SUCCESS","data":[
                 {"date":"24-12-2026","nav":"95.64310"},{"date":"23-12-2026","nav":"0.00000"},
                 {"date":"22-12-2026","nav":"N.A."},{"date":"21-12-2026","nav":"96.10000"}]}""",
                MediaType.APPLICATION_JSON));

        NavHistory history = client.fetchHistory("122639");

        assertThat(history.points()).containsExactly(
                new NavPoint(LocalDate.of(2026, 12, 21), new BigDecimal("96.10000")),
                new NavPoint(LocalDate.of(2026, 12, 24), new BigDecimal("95.64310")));
    }

    @Test
    void failsWithoutNavsAndOnAServerError() {
        server.expect(requestTo("https://api.mfapi.in/mf/1")).andRespond(withSuccess(
                "{\"meta\":{},\"data\":[],\"status\":\"SUCCESS\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.mfapi.in/mf/2")).andRespond(withServerError());

        assertThatThrownBy(() -> client.fetchHistory("1")).isInstanceOf(MutualFundSourceException.class);
        assertThatThrownBy(() -> client.fetchHistory("2")).isInstanceOf(MutualFundSourceException.class);
    }
}
