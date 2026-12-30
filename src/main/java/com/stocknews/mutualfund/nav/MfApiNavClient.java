package com.stocknews.mutualfund.nav;

import com.stocknews.mutualfund.MutualFundSourceException;
import com.stocknews.mutualfund.nav.NavHistory.NavPoint;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Reads every daily NAV of one plan from mfapi.in. Only the scheme code leaves this service. */
@Component
public class MfApiNavClient implements NavHistorySource {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final RestClient restClient;
    private final MfApiProperties properties;

    public MfApiNavClient(@Qualifier("mfApiRestClient") RestClient restClient, MfApiProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    @Override
    public NavHistory fetchHistory(String schemeCode) {
        JsonNode answer;
        try {
            answer = restClient.get()
                    .uri(UriComponentsBuilder.fromUriString(properties.getBaseUrl()).path("/mf/{code}")
                            .buildAndExpand(schemeCode).encode().toUri())
                    .retrieve().body(JsonNode.class);
        } catch (RestClientException exception) {
            throw new MutualFundSourceException("mfapi.in gave no usable answer", exception);
        }
        List<NavPoint> points = new ArrayList<>();
        if (answer != null) {
            for (JsonNode row : answer.path("data")) {
                addPoint(points, row);
            }
        }
        if (points.isEmpty()) {
            throw new MutualFundSourceException("mfapi.in has no NAVs for this plan", null);
        }
        points.sort(Comparator.comparing(NavPoint::date));
        return new NavHistory(List.copyOf(points));
    }

    /** A row that cannot be read, or with a NAV of 0 (some old days have one), is left out. */
    private static void addPoint(List<NavPoint> points, JsonNode row) {
        try {
            BigDecimal nav = new BigDecimal(row.path("nav").asString(""));
            if (nav.signum() > 0) {
                points.add(new NavPoint(LocalDate.parse(row.path("date").asString(""), DATE), nav));
            }
        } catch (NumberFormatException | DateTimeException exception) {
            // Left out: one bad day must not hide the others.
        }
    }
}
