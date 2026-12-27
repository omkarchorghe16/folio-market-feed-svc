package com.stocknews.marketdata.india.nse;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Downloads NSE's public symbol-list CSV files. No API key is needed. */
@Component
public class NseSymbolListClient {
    private final RestClient restClient;
    private final NseProperties nseProperties;

    public NseSymbolListClient(@Qualifier("nseRestClient") RestClient restClient, NseProperties nseProperties) {
        this.restClient = restClient;
        this.nseProperties = nseProperties;
    }

    public String fetchSymbolList(NseSymbolFile file) throws IOException {
        String url = switch (file) {
            case EQUITY -> nseProperties.getEquityListUrl();
            case SME -> nseProperties.getSmeListUrl();
            case ETF -> nseProperties.getEtfListUrl();
        };
        try {
            byte[] body = restClient.get().uri(url)
                    .header(HttpHeaders.USER_AGENT, nseProperties.getUserAgent())
                    .header(HttpHeaders.ACCEPT, "text/csv,*/*")
                    .exchange((request, response) -> {
                        if (response.getStatusCode().isError()) {
                            throw new IOException("HTTP " + response.getStatusCode().value()
                                    + " downloading NSE " + file + " list");
                        }
                        return response.getBody().readAllBytes();
                    });
            if (body == null || body.length == 0) {
                throw new IOException("Empty response downloading NSE " + file + " list");
            }
            return new String(body, StandardCharsets.UTF_8);
        } catch (RestClientException exception) {
            throw new IOException("Could not download NSE " + file + " list: " + exception.getMessage(), exception);
        }
    }
}
