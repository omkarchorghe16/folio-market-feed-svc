package com.stocknews.marketdata.dates;

import com.stocknews.marketdata.dates.StockDate.Kind;
import com.stocknews.marketdata.india.nse.NseProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class NseDatesClientTest {
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final NseDatesClient client = new NseDatesClient(builder.build(), new NseProperties(), JsonMapper.builder().build());

    @Test
    void readsMeetingsAndCorporateActionsOfEveryCompany() {
        server.expect(requestTo(containsString("event-calendar"))).andRespond(withSuccess("""
                [{"symbol":"AAA","purpose":"Financial Results/Dividend","date":"02-Jan-2027"},
                 {"symbol":"BBB","purpose":"Fund Raising","date":"05-Jan-2027"},{"symbol":"CCC","purpose":"x","date":"-"}]""",
                MediaType.APPLICATION_JSON));
        server.expect(requestTo(containsString("corporateActions"))).andRespond(withSuccess("""
                [{"symbol":"AAA","subject":"Interim Dividend - Rs 6/- Per Share","exDate":"08-Jan-2027"}]""",
                MediaType.APPLICATION_JSON));

        var dates = client.fetchAll();

        assertThat(dates).containsOnlyKeys("AAA", "BBB");
        assertThat(dates.get("AAA")).containsExactly(
                new StockDate(Kind.RESULTS, LocalDate.of(2027, 1, 2), "Financial Results/Dividend", false),
                new StockDate(Kind.EX_DIVIDEND, LocalDate.of(2027, 1, 8), "Interim Dividend - Rs 6/- Per Share", false));
        assertThat(dates.get("BBB").getFirst().kind()).isEqualTo(Kind.MEETING);
        assertThat(NseDatesClient.kindOf("Bonus 1:1")).isEqualTo(Kind.BONUS);
        assertThat(NseDatesClient.kindOf("Face Value Split (Sub-Division)")).isEqualTo(Kind.SPLIT);
    }

    @Test
    void failsInsteadOfSayingThatNothingIsAnnounced() {
        server.expect(requestTo(containsString("event-calendar"))).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(client::fetchAll).isInstanceOf(ResponseStatusException.class);
    }
}
