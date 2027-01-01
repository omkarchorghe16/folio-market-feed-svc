package com.stocknews.marketdata.dates;

import com.stocknews.common.config.AppProperties;
import com.stocknews.marketdata.dates.StockDate.Kind;
import com.stocknews.marketdata.us.finnhub.FinnhubRateLimiter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** When US companies publish their results, from Finnhub's earnings calendar, one call a symbol. */
@Component
@RequiredArgsConstructor
class FinnhubEarningsClient {
    private final RestClient restClient;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final FinnhubRateLimiter rateLimiter;

    List<StockDate> fetch(String symbol, LocalDate from, LocalDate to) {
        String apiKey = appProperties.getApis().getFinnhubKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Finnhub API key is not configured");
        }
        URI uri = UriComponentsBuilder.fromUriString(appProperties.getApis().getFinnhubBaseUrl())
                .path("/calendar/earnings").queryParam("symbol", symbol).queryParam("from", from).queryParam("to", to)
                .encode().build().toUri();
        rateLimiter.awaitNextCall();
        try {
            JsonNode body = objectMapper.readTree(
                    restClient.get().uri(uri).header("X-Finnhub-Token", apiKey).retrieve().body(String.class));
            List<StockDate> dates = new ArrayList<>();
            for (JsonNode row : body.path("earningsCalendar")) {
                StockDates.parse(row.path("date").asString(""), StockDates.ISO)
                        .ifPresent(date -> dates.add(new StockDate(Kind.RESULTS, date, null, false)));
            }
            return dates;
        } catch (RestClientException | JacksonException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Finnhub earnings calendar request failed", exception);
        }
    }
}
