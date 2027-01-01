package com.stocknews.marketdata.dates;

import com.stocknews.marketdata.dates.StockDate.Kind;
import com.stocknews.marketdata.india.nse.NseProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The coming board meetings and corporate actions of every NSE company, as the exchange publishes them: two calls for all. */
@Component
class NseDatesClient {
    private static final int LONGEST_DETAIL = 200;

    private final RestClient restClient;
    private final NseProperties properties;
    private final ObjectMapper objectMapper;

    NseDatesClient(@Qualifier("nseRestClient") RestClient restClient, NseProperties properties, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    /** By symbol; a company with nothing announced is not in it. */
    Map<String, List<StockDate>> fetchAll() {
        Map<String, List<StockDate>> bySymbol = new HashMap<>();
        for (JsonNode meeting : get(properties.getEventCalendarUrl())) {
            String purpose = meeting.path("purpose").asString("");
            boolean isResults = purpose.toLowerCase(Locale.ROOT).contains("result");
            add(bySymbol, meeting, "date", isResults ? Kind.RESULTS : Kind.MEETING, purpose);
        }
        for (JsonNode action : get(properties.getCorporateActionsUrl())) {
            String subject = action.path("subject").asString("");
            add(bySymbol, action, "exDate", kindOf(subject), subject);
        }
        return bySymbol;
    }

    static Kind kindOf(String subject) {
        String text = subject.toLowerCase(Locale.ROOT);
        if (text.contains("dividend")) {
            return Kind.EX_DIVIDEND;
        }
        if (text.contains("bonus")) {
            return Kind.BONUS;
        }
        return text.contains("split") || text.contains("sub-division") ? Kind.SPLIT : Kind.OTHER;
    }

    private static void add(Map<String, List<StockDate>> bySymbol, JsonNode row, String dateField, Kind kind, String detail) {
        String text = detail.isBlank() ? null : detail.strip().substring(0, Math.min(detail.strip().length(), LONGEST_DETAIL));
        StockDates.parse(row.path(dateField).asString(""), StockDates.NSE).ifPresent(date ->
                bySymbol.computeIfAbsent(row.path("symbol").asString("").toUpperCase(Locale.ROOT), symbol -> new ArrayList<>())
                        .add(new StockDate(kind, date, text, false)));
    }

    private JsonNode get(String url) {
        try {
            JsonNode rows = objectMapper.readTree(restClient.get().uri(url)
                    .header(HttpHeaders.USER_AGENT, properties.getUserAgent()).accept(MediaType.APPLICATION_JSON)
                    .retrieve().body(String.class));
            if (!rows.isArray()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "NSE answered with something else than a list");
            }
            return rows;
        } catch (RestClientException | JacksonException | IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "NSE dates request failed", exception);
        }
    }
}
