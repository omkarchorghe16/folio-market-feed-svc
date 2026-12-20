package com.stocknews.marketdata.india.groww;

import com.stocknews.mutualfund.MutualFundDetail;
import com.stocknews.mutualfund.MutualFundListPage;
import com.stocknews.mutualfund.MutualFundSource;
import com.stocknews.mutualfund.MutualFundSourceException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/**
 * Groww's internal mutual fund API: the explore list (every fund Groww offers, Direct Growth plans) and the page data of
 * one plan. A 429 is never retried: it is passed on so the sync stops. A server error or timeout is retried once.
 */
@Component
@Slf4j
public class GrowwMutualFundClient implements MutualFundSource {
    private static final String LIST_PATH = "/v1/api/search/v1/derived/scheme";
    private static final String DETAIL_PATH = "/v1/api/data/mf/web/v2/scheme/search/{slug}";
    /**
     * An old page id answers 308. Groww sends no Location header: the body (all other fields null) names the current page
     * in search_id. One hop is enough.
     */
    private static final int MAX_REDIRECTS = 2;

    private record Answer(int status, String location, String retryAfter, String body) {
    }

    private final RestClient restClient;
    private final GrowwProperties properties;
    private final ObjectMapper objectMapper;

    public GrowwMutualFundClient(@Qualifier("growwRestClient") RestClient restClient, GrowwProperties properties,
            ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public String name() {
        return "Groww";
    }

    @Override
    public MutualFundListPage fetchListPage(int page, int size) {
        URI uri = UriComponentsBuilder.fromUriString(properties.getBaseUrl()).path(LIST_PATH)
                .queryParam("available_for_investment", true)
                .queryParam("doc_type", "scheme")
                .queryParam("page", page)
                .queryParam("size", size)
                .queryParam("sort_by", 3)
                .encode().build().toUri();
        Answer answer = getWithOneRetry(uri);
        if (answer.status() != 200) {
            throw new MutualFundSourceException("Groww's fund list answered " + answer.status(), null);
        }
        return GrowwMutualFundMapper.toListPage(read(answer.body()));
    }

    @Override
    public Optional<MutualFundDetail> fetchDetail(String slug) {
        URI uri = UriComponentsBuilder.fromUriString(properties.getBaseUrl()).path(DETAIL_PATH)
                .buildAndExpand(slug).encode().toUri();
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            Answer answer = getWithOneRetry(uri);
            if (answer.status() >= 300 && answer.status() < 400) {
                Optional<URI> next = redirectTarget(uri, answer);
                if (next.isEmpty()) {
                    throw new MutualFundSourceException("Groww's fund page answered " + answer.status()
                            + " without saying where to", null);
                }
                uri = next.get();
                continue;
            }
            if (answer.status() == 404) {
                return Optional.empty();
            }
            if (answer.status() != 200) {
                throw new MutualFundSourceException("Groww's fund page answered " + answer.status(), null);
            }
            return GrowwMutualFundMapper.toDetail(read(answer.body()));
        }
        throw new MutualFundSourceException("Groww redirected the fund page too often", null);
    }

    /** The Location header when there is one, else the page named by search_id in the body; empty when neither. */
    private Optional<URI> redirectTarget(URI current, Answer answer) {
        if (answer.location() != null && !answer.location().isBlank()) {
            return Optional.of(current.resolve(answer.location()));
        }
        String slug;
        try {
            slug = GrowwMutualFundMapper.searchId(read(answer.body()));
        } catch (MutualFundSourceException exception) {
            return Optional.empty();
        }
        if (slug == null) {
            return Optional.empty();
        }
        URI next = UriComponentsBuilder.fromUriString(properties.getBaseUrl()).path(DETAIL_PATH)
                .buildAndExpand(slug).encode().toUri();
        return next.equals(current) ? Optional.empty() : Optional.of(next);
    }

    private Answer getWithOneRetry(URI uri) {
        try {
            Answer answer = get(uri);
            if (answer.status() < 500) {
                return answer;
            }
            log.warn("Groww server error, retrying once: status={}", answer.status());
        } catch (MutualFundSourceException exception) {
            if (exception.isRateLimited()) {
                throw exception;
            }
            log.warn("Groww call failed, retrying once: reason={}", exception.getMessage());
        }
        pause();
        Answer second = get(uri);
        if (second.status() >= 500) {
            throw new MutualFundSourceException("Groww answered " + second.status(), null);
        }
        return second;
    }

    /** @throws MutualFundSourceException for a 429 (rate limited) and when Groww cannot be reached */
    private Answer get(URI uri) {
        Answer answer;
        try {
            answer = restClient.get().uri(uri)
                    .header(HttpHeaders.USER_AGENT, properties.getUserAgent())
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((request, response) -> new Answer(response.getStatusCode().value(),
                            response.getHeaders().getFirst(HttpHeaders.LOCATION),
                            response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER),
                            readBody(response.getBody().readAllBytes())));
        } catch (RestClientException exception) {
            throw new MutualFundSourceException("Groww could not be reached", exception);
        }
        answer = com.stocknews.common.model.Nullables.required(answer, "Groww answer");
        if (answer.status() == 429) {
            throw MutualFundSourceException.rateLimit("Groww answered 429 Too Many Requests",
                    retryAfter(answer.retryAfter()));
        }
        return answer;
    }

    private static String readBody(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private JsonNode read(String body) {
        try {
            return objectMapper.readTree(body);
        } catch (JsonProcessingException exception) {
            // The cause is dropped: Jackson messages quote the answer.
            throw new MutualFundSourceException("Groww's answer was not valid JSON", null);
        }
    }

    /** Seconds only; an HTTP date is rare and then the configured pause applies. */
    static Duration retryAfter(String header) {
        if (header == null) {
            return null;
        }
        try {
            long seconds = Long.parseLong(header.trim());
            return seconds > 0 ? Duration.ofSeconds(seconds) : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private void pause() {
        try {
            Thread.sleep(properties.getRequestIntervalMillis() * 2);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new MutualFundSourceException("The Groww call was interrupted", exception);
        }
    }
}
