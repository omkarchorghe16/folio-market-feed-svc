package com.stocknews.india.upstox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.config.UpstoxProperties;
import com.stocknews.dto.IndiaIpoDetail;
import com.stocknews.dto.IpoListing;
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
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** India IPO lists and details from Upstox (`/v2/ipos`), read with the same token as the quotes. */
@Component
@RequiredArgsConstructor
@Slf4j
public class UpstoxIpoClient {
    /** The most Upstox answers for one page. */
    static final int PAGE_SIZE = 30;
    private static final BigDecimal CRORE = BigDecimal.valueOf(10_000_000);

    private final RestClient restClient;
    private final UpstoxProperties upstoxProperties;
    private final ObjectMapper objectMapper;

    /** The IPOs with this status (upcoming, open, closed or listed), at most {@code maxPages} pages of 30. */
    public List<IpoListing> fetchIpos(String status, String issueType, int maxPages) {
        List<IpoListing> listings = new ArrayList<>();
        int totalPages = 1;
        for (int page = 1; page <= Math.min(totalPages, maxPages); page++) {
            UriComponentsBuilder builder = base().path("/v2/ipos").queryParam("status", status)
                    .queryParam("page_number", page).queryParam("records_per_page", PAGE_SIZE);
            if (issueType != null) {
                builder.queryParam("issue_type", issueType);
            }
            JsonNode body = get(builder.encode().build().toUri(), "IPO list");
            body.path("data").forEach(row -> listings.add(toListing(row)));
            totalPages = body.path("meta_data").path("page").path("total_pages").asInt(1);
        }
        return listings;
    }

    /** One IPO with its timeline, lot size, documents and registrar. */
    public IndiaIpoDetail fetchIpo(String id) {
        JsonNode row = get(base().pathSegment("v2", "ipos", id).encode().build().toUri(), "IPO detail").path("data");
        if (row.isMissingNode() || row.isNull()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No IPO " + id);
        }
        JsonNode timeline = row.path("timeline");
        JsonNode registrar = row.path("registrar_info");
        List<IndiaIpoDetail.Investor> investors = new ArrayList<>();
        row.path("investors").forEach(investor -> investors.add(
                new IndiaIpoDetail.Investor(text(investor.path("category")), text(investor.path("description")))));
        return new IndiaIpoDetail(toListing(row),
                row.path("lot_size").isNumber() ? row.path("lot_size").asInt() : null,
                row.path("minimum_quantity").isNumber() ? row.path("minimum_quantity").asInt() : null,
                decimal(row.path("face_value")), decimal(row.path("cut_off_price")), decimal(row.path("listing_price")),
                text(row.path("listing_exchange")), text(row.path("daily_start_time")), text(row.path("daily_end_time")),
                webAddress(row.path("rhp_url")), webAddress(row.path("drhp_url")),
                new IndiaIpoDetail.Timeline(date(timeline.path("pre_apply_start_date")),
                        date(timeline.path("application_start_date")), date(timeline.path("application_end_date")),
                        date(timeline.path("allotment_start_date")), date(timeline.path("allotment_date")),
                        date(timeline.path("refund_initiation_date")), date(timeline.path("listing_date"))),
                new IndiaIpoDetail.Registrar(text(registrar.path("name")), text(registrar.path("email")),
                        text(registrar.path("contact_name")), text(registrar.path("contact_number")),
                        webAddress(registrar.path("website"))),
                investors, null);
    }

    private static IpoListing toListing(JsonNode row) {
        BigDecimal issueSizeCrore = decimal(row.path("issue_size"));
        return new IpoListing("India", text(row.path("id")), text(row.path("symbol")), cleanName(text(row.path("name"))),
                lower(text(row.path("status"))), null, text(row.path("industry")), lower(text(row.path("issue_type"))),
                date(row.path("bidding_start_date")), date(row.path("bidding_end_date")),
                decimal(row.path("minimum_price")), decimal(row.path("maximum_price")), null,
                issueSizeCrore == null ? null : issueSizeCrore.multiply(CRORE).setScale(0, java.math.RoundingMode.HALF_UP), "INR",
                decimal(row.path("total_subscription")), text(row.path("isin")));
    }

    /** Upstox names end in " IPO" and sometimes have a stray space ("BoAt IPO "). */
    static String cleanName(String name) {
        return name == null ? null : name.replaceFirst("\\s+IPO\\s*$", "").trim();
    }

    private UriComponentsBuilder base() {
        return UriComponentsBuilder.fromUriString(upstoxProperties.getBaseUrl());
    }

    private JsonNode get(URI uri, String what) {
        String token = upstoxProperties.getAccessToken();
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Upstox access token is not configured");
        }
        try {
            return objectMapper.readTree(restClient.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .accept(MediaType.APPLICATION_JSON).retrieve().body(String.class));
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            log.error("Upstox {} request failed with HTTP {}", what, status);
            if (status == HttpStatus.NOT_FOUND.value()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Upstox has no such IPO", exception);
            }
            if (status == HttpStatus.UNAUTHORIZED.value() || status == HttpStatus.FORBIDDEN.value()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Upstox rejected the access token (expired or invalid)", exception);
            }
            if (status == HttpStatus.TOO_MANY_REQUESTS.value()) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Upstox rate limit reached", exception);
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Upstox " + what + " request failed", exception);
        } catch (RestClientException | com.fasterxml.jackson.core.JsonProcessingException exception) {
            log.error("Upstox {} request failed: {}", what, exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Upstox " + what + " request failed", exception);
        }
    }

    private static BigDecimal decimal(JsonNode value) {
        if (value.isNumber()) {
            return value.decimalValue();
        }
        // total_subscription arrives as text such as "3.04".
        try {
            return value.isTextual() && !value.asText().isBlank() ? new BigDecimal(value.asText().trim()) : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static String text(JsonNode value) {
        return value.isTextual() && !value.asText().isBlank() ? value.asText().trim() : null;
    }

    private static String lower(String value) {
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }

    /** Only http(s) addresses are passed on, so the page never links to another kind of address. */
    private static String webAddress(JsonNode value) {
        String text = text(value);
        return text != null && text.matches("(?i)https?://\\S+") ? text : null;
    }

    private static LocalDate date(JsonNode value) {
        try {
            return value.isTextual() ? LocalDate.parse(value.asText()) : null;
        } catch (DateTimeParseException exception) {
            return null;
        }
    }
}
