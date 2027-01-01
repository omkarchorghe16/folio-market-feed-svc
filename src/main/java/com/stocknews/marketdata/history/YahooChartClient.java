package com.stocknews.marketdata.history;

import com.stocknews.common.config.AppProperties;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.history.PriceHistory.Dividend;
import com.stocknews.marketdata.history.PriceHistory.WeekClose;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Weekly prices and dividends from Yahoo Finance's chart data: unofficial, free and without a key. */
@Component
@RequiredArgsConstructor
public class YahooChartClient {
    /** Yahoo answers 429 to a browser's name sent by a program; it accepts the service's own. */
    private static final String USER_AGENT = "folio-market-feed-svc";

    private final RestClient restClient;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;

    /** Empty when Yahoo does not know the symbol. {@link PriceHistoryService#INDEX} is the market's main index. */
    public Optional<PriceHistory> fetch(SectorMarket market, String symbol) {
        for (String name : yahooNames(market, symbol)) {
            Optional<PriceHistory> found = fetch(name);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    /** An Indian company is looked for on NSE, then on BSE. */
    static List<String> yahooNames(SectorMarket market, String symbol) {
        if (PriceHistoryService.INDEX.equals(symbol)) {
            return List.of(market == SectorMarket.US ? "^GSPC" : "^NSEI");
        }
        return market == SectorMarket.US ? List.of(symbol.replace('.', '-')) : List.of(symbol + ".NS", symbol + ".BO");
    }

    private Optional<PriceHistory> fetch(String yahooName) {
        URI uri = UriComponentsBuilder.fromUriString(appProperties.getApis().getYahooBaseUrl())
                .pathSegment("v8", "finance", "chart", yahooName)
                .queryParam("range", "2y").queryParam("interval", "1wk").queryParam("events", "div")
                .encode().build().toUri();
        try {
            JsonNode result = objectMapper.readTree(restClient.get().uri(uri).header(HttpHeaders.USER_AGENT, USER_AGENT)
                    .retrieve().body(String.class)).path("chart").path("result").path(0);
            PriceHistory history = new PriceHistory(closes(result), dividends(result));
            return history.closes().isEmpty() ? Optional.empty() : Optional.of(history);
        } catch (HttpClientErrorException.NotFound exception) {
            return Optional.empty();
        } catch (RestClientException | JacksonException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Yahoo chart request failed", exception);
        }
    }

    private static List<WeekClose> closes(JsonNode result) {
        JsonNode times = result.path("timestamp");
        JsonNode prices = result.path("indicators").path("quote").path(0).path("close");
        List<WeekClose> closes = new ArrayList<>();
        for (int index = 0; index < times.size(); index++) {
            JsonNode price = prices.path(index);
            if (price.isNumber()) {
                closes.add(new WeekClose(dayOf(times.path(index), result), price.decimalValue()));
            }
        }
        return closes;
    }

    private static List<Dividend> dividends(JsonNode result) {
        List<Dividend> dividends = new ArrayList<>();
        result.path("events").path("dividends").forEach(paid -> {
            if (paid.path("date").isNumber() && paid.path("amount").isNumber()) {
                dividends.add(new Dividend(dayOf(paid.path("date"), result), paid.path("amount").decimalValue()));
            }
        });
        dividends.sort(Comparator.comparing(Dividend::date));
        return dividends;
    }

    /** The day at the exchange, not in UTC. */
    private static LocalDate dayOf(JsonNode seconds, JsonNode result) {
        long offset = result.path("meta").path("gmtoffset").asLong(0);
        return Instant.ofEpochSecond(seconds.longValue() + offset).atOffset(ZoneOffset.UTC).toLocalDate();
    }
}
