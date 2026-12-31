package com.stocknews.marketdata.us.sec;

import com.stocknews.common.config.CacheConfig;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Reads fund portfolios from EDGAR. Only fund numbers and the contact address leave this service, never who asked. */
@Component
public class SecEdgarClient {
    private static final int SERIES_COLUMN = 1;
    private static final int SYMBOL_COLUMN = 3;

    private final RestClient restClient;
    private final SecProperties properties;
    private final SecFundReportParser parser;

    public SecEdgarClient(@Qualifier("secRestClient") RestClient restClient, SecProperties properties,
                          SecFundReportParser parser) {
        this.restClient = restClient;
        this.properties = properties;
        this.parser = parser;
    }

    /** The SEC's fund number (series) of every US fund by ticker. */
    @Cacheable(cacheNames = CacheConfig.SEC_FUND_SERIES, sync = true)
    public Map<String, String> fetchSeriesBySymbol() {
        JsonNode answer = get(uri("/files/company_tickers_mf.json").build().toUri(), JsonNode.class);
        Map<String, String> series = new HashMap<>();
        for (JsonNode row : answer.path("data")) {
            String symbol = row.path(SYMBOL_COLUMN).asString("");
            String number = row.path(SERIES_COLUMN).asString("");
            if (!symbol.isBlank() && !number.isBlank()) {
                series.put(symbol, number);
            }
        }
        if (series.isEmpty()) {
            throw new SecSourceException("The SEC's list of funds is empty", null);
        }
        return Map.copyOf(series);
    }

    /** The fund's newest report; {@link FundPortfolio#NONE} when it has filed none. */
    public FundPortfolio fetchPortfolio(String series) {
        URI filings = uri("/cgi-bin/browse-edgar").queryParam("action", "getcompany").queryParam("CIK", series)
                .queryParam("type", "NPORT-P").queryParam("count", "10").queryParam("output", "atom").build().toUri();
        Optional<String> folder = parser.findNewestFolder(get(filings, byte[].class));
        return folder.map(path -> parser.parsePortfolio(get(uri(path + "primary_doc.xml").build().toUri(), byte[].class)))
                .orElse(FundPortfolio.NONE);
    }

    private UriComponentsBuilder uri(String path) {
        return UriComponentsBuilder.fromUriString(properties.getBaseUrl()).path(path);
    }

    private <T> T get(URI uri, Class<T> type) {
        try {
            T answer = restClient.get().uri(uri)
                    .header(HttpHeaders.USER_AGENT, "portfolio-app " + properties.getContactEmail().trim())
                    .retrieve().body(type);
            if (answer == null) {
                throw new SecSourceException("The SEC gave an empty answer", null);
            }
            return answer;
        } catch (RestClientException exception) {
            throw new SecSourceException("The SEC gave no usable answer", exception);
        }
    }
}
