package com.stocknews.marketdata.us.twelvedata;

import com.stocknews.common.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Quotes of US stocks and ETFs from Twelve Data; each symbol of a call costs one credit. */
@Component
@RequiredArgsConstructor
public class TwelveDataQuoteClient {
    private final RestClient restClient;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;

    /**
     * The quotes Twelve Data has; a symbol it does not know, or that is not priced in US dollars, is left out.
     *
     * @throws TwelveDataLimitException when the credits are used up
     * @throws ResponseStatusException  for every other failure; 503 when the key is refused
     */
    public List<TwelveDataQuote> fetchQuotes(List<String> symbols) {
        JsonNode root = get(symbols);
        checkError(root);
        List<TwelveDataQuote> quotes = new ArrayList<>();
        for (String symbol : symbols) {
            // One symbol is answered as the quote itself, several as an object by symbol.
            JsonNode quote = symbols.size() == 1 ? root : root.path(symbol);
            if (quote.hasNonNull("close") && "USD".equals(quote.path("currency").asString(""))) {
                quotes.add(read(symbol, quote));
            }
        }
        return quotes;
    }

    private JsonNode get(List<String> symbols) {
        try {
            byte[] body = restClient.get()
                    .uri(UriComponentsBuilder.fromUriString(appProperties.getApis().getTwelveDataBaseUrl())
                            .pathSegment("quote")
                            .queryParam("symbol", String.join(",", symbols))
                            .build()
                            .encode()
                            .toUri())
                    // In a header, so that the key is in no logged address.
                    .header(HttpHeaders.AUTHORIZATION, "apikey " + appProperties.getApis().getTwelveDataKey())
                    // Errors have the same JSON form with and without an error status.
                    .exchange((request, response) -> response.getBody().readAllBytes());
            return objectMapper.readTree(new String(body == null ? new byte[0] : body, StandardCharsets.UTF_8));
        } catch (RestClientException | JacksonException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Twelve Data request failed", exception);
        }
    }

    private static void checkError(JsonNode root) {
        int code = root.path("code").asInt(0);
        // An unknown symbol is not a failure.
        if (code == 0 || code == HttpStatus.NOT_FOUND.value()) {
            return;
        }
        if (code == HttpStatus.TOO_MANY_REQUESTS.value()) {
            throw new TwelveDataLimitException(
                    root.path("message").asString("").toLowerCase(Locale.ROOT).contains("day"));
        }
        if (code == HttpStatus.UNAUTHORIZED.value() || code == HttpStatus.FORBIDDEN.value()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Twelve Data refused the API key");
        }
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Twelve Data answered with error " + code);
    }

    private static TwelveDataQuote read(String symbol, JsonNode data) {
        TwelveDataQuote quote = new TwelveDataQuote();
        quote.setSymbol(symbol);
        quote.setName(data.path("name").asString(null));
        quote.setExchange(data.path("exchange").asString(null));
        quote.setPrice(decimal(data.path("close")));
        quote.setChange(decimal(data.path("change")));
        quote.setChangePercentage(decimal(data.path("percent_change")));
        quote.setOpen(decimal(data.path("open")));
        quote.setDayHigh(decimal(data.path("high")));
        quote.setDayLow(decimal(data.path("low")));
        quote.setPreviousClose(decimal(data.path("previous_close")));
        BigDecimal volume = decimal(data.path("volume"));
        quote.setVolume(volume == null ? null : volume.longValue());
        quote.setWeek52High(decimal(data.path("fifty_two_week").path("high")));
        quote.setWeek52Low(decimal(data.path("fifty_two_week").path("low")));
        return quote;
    }

    /** Twelve Data writes numbers as text. */
    private static BigDecimal decimal(JsonNode value) {
        try {
            return new BigDecimal(value.asString(""));
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
