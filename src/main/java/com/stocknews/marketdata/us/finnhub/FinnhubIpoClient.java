package com.stocknews.marketdata.us.finnhub;

import com.stocknews.common.config.AppProperties;
import com.stocknews.ipo.IpoListing;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The US IPO calendar from Finnhub (`/calendar/ipo`). The key is sent in a header, never in the URL. */
@Component
@RequiredArgsConstructor
public class FinnhubIpoClient {
    private static final String TOKEN_HEADER = "X-Finnhub-Token";

    private final RestClient restClient;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;

    /** Every IPO Finnhub lists from one date to the other, in the order Finnhub gives them. */
    public List<IpoListing> fetchCalendar(LocalDate from, LocalDate to) {
        String apiKey = appProperties.getApis().getFinnhubKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Finnhub API key is not configured");
        }
        URI uri = UriComponentsBuilder.fromUriString(appProperties.getApis().getFinnhubBaseUrl())
                .path("/calendar/ipo")
                .queryParam("from", from)
                .queryParam("to", to)
                .encode().build().toUri();
        JsonNode body;
        try {
            body = objectMapper.readTree(restClient.get().uri(uri).header(TOKEN_HEADER, apiKey)
                    .accept(MediaType.APPLICATION_JSON).retrieve().body(String.class));
        } catch (RestClientResponseException exception) {
            throw translate(exception);
        } catch (RestClientException | com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Finnhub IPO calendar request failed", exception);
        }
        List<IpoListing> listings = new ArrayList<>();
        for (JsonNode row : body.path("ipoCalendar")) {
            toListing(row).ifPresent(listings::add);
        }
        return listings;
    }

    private static java.util.Optional<IpoListing> toListing(JsonNode row) {
        String name = text(row.path("name"));
        LocalDate date = date(row.path("date"));
        if (name == null || date == null) {
            return java.util.Optional.empty();
        }
        String symbol = text(row.path("symbol"));
        BigDecimal[] range = priceRange(text(row.path("price")));
        return java.util.Optional.of(new IpoListing("US", idOf(symbol, name, date), symbol, name,
                lower(text(row.path("status"))), text(row.path("exchange")), null, null, date, null,
                range[0], range[1], row.path("numberOfShares").isNumber() ? row.path("numberOfShares").asLong() : null,
                row.path("totalSharesValue").isNumber() ? row.path("totalSharesValue").decimalValue() : null,
                "USD", null, null));
    }

    /** A symbol identifies the IPO; one that is only filed has none, so its name and date do. */
    static String idOf(String symbol, String name, LocalDate date) {
        return symbol != null ? symbol : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-") + "-" + date;
    }

    /** "10.00" gives a low and a high of 10; "14.00-16.00" gives 14 and 16; anything else gives none. */
    static BigDecimal[] priceRange(String price) {
        if (price == null) {
            return new BigDecimal[]{null, null};
        }
        String[] parts = price.split("-");
        try {
            BigDecimal low = new BigDecimal(parts[0].trim());
            return new BigDecimal[]{low, parts.length > 1 ? new BigDecimal(parts[1].trim()) : low};
        } catch (NumberFormatException exception) {
            return new BigDecimal[]{null, null};
        }
    }

    private static ResponseStatusException translate(RestClientResponseException exception) {
        int status = exception.getStatusCode().value();
        if (status == HttpStatus.TOO_MANY_REQUESTS.value()) {
            return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Finnhub rate limit reached", exception);
        }
        if (status == HttpStatus.UNAUTHORIZED.value() || status == HttpStatus.FORBIDDEN.value()) {
            return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Finnhub rejected the API key or its plan has no IPO calendar", exception);
        }
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                "Finnhub IPO calendar request failed (HTTP " + status + ")", exception);
    }

    private static String text(JsonNode value) {
        return value.isTextual() && !value.asText().isBlank() ? value.asText().trim() : null;
    }

    private static String lower(String value) {
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }

    private static LocalDate date(JsonNode value) {
        try {
            return value.isTextual() ? LocalDate.parse(value.asText()) : null;
        } catch (java.time.format.DateTimeParseException exception) {
            return null;
        }
    }
}
