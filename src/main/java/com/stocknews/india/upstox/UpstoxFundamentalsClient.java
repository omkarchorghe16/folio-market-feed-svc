package com.stocknews.india.upstox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.config.UpstoxProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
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
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Company profile and key ratios from Upstox's fundamentals API, addressed by ISIN. */
@Component
@RequiredArgsConstructor
@Slf4j
public class UpstoxFundamentalsClient {
    private final RestClient restClient;
    private final UpstoxProperties upstoxProperties;
    private final ObjectMapper objectMapper;

    public record CompanyProfile(String sector, String description) {
    }

    /** Ratio values by Upstox's names (P/E, P/B, ROE, ROA, ROCE, EV/EBITDA, Quick Ratio); percentages without %. */
    public record KeyRatios(Map<String, BigDecimal> values) {
    }

    /** Empty when Upstox has nothing for this ISIN. */
    public Optional<CompanyProfile> fetchProfile(String isin) {
        return get(isin, "profile").map(data -> new CompanyProfile(
                data.path("sector").asText(null), data.path("company_profile").asText(null)));
    }

    /** Empty when Upstox has nothing for this ISIN. */
    public Optional<KeyRatios> fetchKeyRatios(String isin) {
        return get(isin, "key-ratios").map(data -> {
            Map<String, BigDecimal> values = new HashMap<>();
            for (JsonNode ratio : data) {
                number(ratio.path("company_value").asText(""))
                        .ifPresent(value -> values.put(ratio.path("name").asText(), value));
            }
            return new KeyRatios(values);
        });
    }

    private Optional<JsonNode> get(String isin, String resource) {
        String token = upstoxProperties.getAccessToken();
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Upstox access token is not configured");
        }
        URI uri = UriComponentsBuilder.fromUriString(upstoxProperties.getBaseUrl())
                .pathSegment("v2", "fundamentals", isin, resource)
                .build()
                .toUri();
        try {
            String body = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(String.class);
            JsonNode data = objectMapper.readTree(body).path("data");
            return data.isEmpty() ? Optional.empty() : Optional.of(data);
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            if (status == HttpStatus.BAD_REQUEST.value() || status == HttpStatus.NOT_FOUND.value()) {
                return Optional.empty();
            }
            if (status == HttpStatus.TOO_MANY_REQUESTS.value()) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Upstox rate limit reached", exception);
            }
            if (status == HttpStatus.UNAUTHORIZED.value() || status == HttpStatus.FORBIDDEN.value()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Upstox refused fundamentals (HTTP " + status + "): check the token and plan", exception);
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Upstox " + resource + " request failed (HTTP " + status + ")", exception);
        } catch (RestClientException | com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Upstox " + resource + " request failed", exception);
        }
    }

    private static Optional<BigDecimal> number(String text) {
        String cleaned = text.replace("%", "").replace(",", "").trim();
        try {
            return Optional.of(new BigDecimal(cleaned));
        } catch (NumberFormatException exception) {
            // Upstox sends text such as "-" for a ratio it does not have.
            return Optional.empty();
        }
    }
}
