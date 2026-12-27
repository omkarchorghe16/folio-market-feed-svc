package com.stocknews.marketdata.india.nse;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Downloads NSE's free daily files. No API key is needed. */
@Component
public class NseDailyFileClient {
    private static final DateTimeFormatter LONG_YEAR = DateTimeFormatter.ofPattern("ddMMyyyy", Locale.ROOT);
    private static final DateTimeFormatter SHORT_YEAR = DateTimeFormatter.ofPattern("ddMMyy", Locale.ROOT);
    /** The market cap file is about 500 KB; anything far larger is not that file. */
    private static final int MAX_ENTRY_BYTES = 10_000_000;

    private final RestClient restClient;
    private final NseProperties properties;

    public NseDailyFileClient(@Qualifier("nseRestClient") RestClient restClient, NseProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * The CSV text of one file. Empty when NSE has none for that day. For a holiday NSE can answer with an earlier
     * day's file, so take the day from its content.
     */
    public Optional<String> fetch(NseDailyFile file, LocalDate date) throws IOException {
        String template = switch (file) {
            case PRICES -> properties.getDailyPricesUrl();
            case PE -> properties.getDailyPeUrl();
            case WEEK_52 -> properties.getDailyWeek52Url();
            case MARKET_CAP -> properties.getDailyZipUrl();
        };
        String url = template.replace("{ddMMyyyy}", LONG_YEAR.format(date)).replace("{ddMMyy}", SHORT_YEAR.format(date));
        Optional<byte[]> body = download(file, url);
        if (body.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(file == NseDailyFile.MARKET_CAP ? unzipMarketCaps(body.get())
                : new String(body.get(), StandardCharsets.UTF_8));
    }

    private Optional<byte[]> download(NseDailyFile file, String url) throws IOException {
        try {
            byte[] body = restClient.get().uri(url)
                    .header(HttpHeaders.USER_AGENT, properties.getUserAgent())
                    .header(HttpHeaders.ACCEPT, "*/*")
                    .exchange((request, response) -> {
                        if (response.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                            return new byte[0];
                        }
                        if (response.getStatusCode().isError()) {
                            throw new IOException("HTTP " + response.getStatusCode().value()
                                    + " downloading the NSE daily file " + file);
                        }
                        return response.getBody().readAllBytes();
                    });
            return body == null || body.length == 0 ? Optional.empty() : Optional.of(body);
        } catch (RestClientException exception) {
            throw new IOException("Could not download the NSE daily file " + file + ": " + exception.getMessage(),
                    exception);
        }
    }

    private static String unzipMarketCaps(byte[] zip) throws IOException {
        try (ZipInputStream entries = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = entries.getNextEntry(); entry != null; entry = entries.getNextEntry()) {
                if (entry.getName().toLowerCase(Locale.ROOT).startsWith("mcap")) {
                    byte[] content = entries.readNBytes(MAX_ENTRY_BYTES + 1);
                    if (content.length > MAX_ENTRY_BYTES) {
                        throw new IOException("The NSE market cap file is unexpectedly large");
                    }
                    return new String(content, StandardCharsets.UTF_8);
                }
            }
        }
        throw new IOException("The NSE daily zip file has no market cap file");
    }
}
