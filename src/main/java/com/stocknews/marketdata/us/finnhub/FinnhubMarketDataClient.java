package com.stocknews.marketdata.us.finnhub;

import com.stocknews.common.config.AppProperties;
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

import java.net.URI;
import java.util.Optional;

/** Quote, company profile and basic metrics from Finnhub. The key is sent in a header, never in the URL. */
@Component
@RequiredArgsConstructor
public class FinnhubMarketDataClient {
    private static final String TOKEN_HEADER = "X-Finnhub-Token";

    private final RestClient restClient;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;

    /** Empty when Finnhub has no price for the symbol. */
    public Optional<JsonNode> fetchQuote(String symbol) {
        // An unknown symbol answers 200 with zeros.
        return get("/quote", symbol).filter(quote -> quote.path("c").asDouble() > 0);
    }

    public Optional<JsonNode> fetchProfile(String symbol) {
        return get("/stock/profile2", symbol).filter(profile -> !profile.isEmpty());
    }

    public Optional<JsonNode> fetchMetrics(String symbol) {
        return get("/stock/metric", symbol).map(body -> body.path("metric")).filter(metric -> !metric.isEmpty());
    }

    private Optional<JsonNode> get(String path, String symbol) {
        String apiKey = appProperties.getApis().getFinnhubKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Finnhub API key is not configured");
        }
        UriComponentsBuilder builder = UriComponentsBuilder
                .fromUriString(appProperties.getApis().getFinnhubBaseUrl())
                .path(path)
                .queryParam("symbol", symbol);
        if (path.endsWith("/metric")) {
            builder.queryParam("metric", "all");
        }
        URI uri = builder.encode().build().toUri();
        try {
            String body = restClient.get()
                    .uri(uri)
                    .header(TOKEN_HEADER, apiKey)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(String.class);
            return Optional.of(objectMapper.readTree(body));
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            if (status == HttpStatus.FORBIDDEN.value()) {
                // The plan does not cover this symbol; other symbols still work.
                return Optional.empty();
            }
            if (status == HttpStatus.TOO_MANY_REQUESTS.value()) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Finnhub rate limit reached", exception);
            }
            if (status == HttpStatus.UNAUTHORIZED.value()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Finnhub rejected the API key", exception);
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Finnhub request failed (HTTP " + status + ")", exception);
        } catch (RestClientException | com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Finnhub request failed", exception);
        }
    }
}
