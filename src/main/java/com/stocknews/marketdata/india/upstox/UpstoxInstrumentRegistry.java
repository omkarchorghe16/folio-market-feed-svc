package com.stocknews.marketdata.india.upstox;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/**
 * Maps trading symbols (RELIANCE) to Upstox instrument keys (NSE_EQ|INE002A01018) using Upstox's
 * public daily instrument files. Only cash-equity rows are kept; the list is reloaded once per day.
 */
@Component
@Slf4j
public class UpstoxInstrumentRegistry {
    public record Instrument(String tradingSymbol, String name, String exchange, String isin, String instrumentKey,
                             String series) {
    }

    private record Snapshot(LocalDate loadedOn, Map<String, Instrument> bySymbol) {
    }

    private final RestClient restClient;
    private final UpstoxProperties upstoxProperties;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final Map<String, Snapshot> snapshots = new ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    public UpstoxInstrumentRegistry(RestClient restClient, UpstoxProperties upstoxProperties,
                                    ObjectMapper objectMapper) {
        this(restClient, upstoxProperties, objectMapper, Clock.system(ZoneId.of(upstoxProperties.getTimeZone())));
    }

    UpstoxInstrumentRegistry(RestClient restClient, UpstoxProperties upstoxProperties, ObjectMapper objectMapper,
                             Clock clock) {
        this.restClient = restClient;
        this.upstoxProperties = upstoxProperties;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public Optional<Instrument> find(String exchange, String symbol) {
        return Optional.ofNullable(load(exchange).get(symbol.trim().toUpperCase(Locale.ROOT)));
    }

    /** Every cash-segment instrument of the exchange, bonds included. */
    public List<Instrument> listInstruments(String exchange) {
        return List.copyOf(load(exchange).values());
    }

    private Map<String, Instrument> load(String exchange) {
        LocalDate today = LocalDate.now(clock);
        Snapshot current = snapshots.get(exchange);
        if (current != null && current.loadedOn().equals(today)) {
            return current.bySymbol();
        }
        synchronized (this) {
            current = snapshots.get(exchange);
            if (current != null && current.loadedOn().equals(today)) {
                return current.bySymbol();
            }
            try {
                Map<String, Instrument> loaded = download(exchange);
                snapshots.put(exchange, new Snapshot(today, loaded));
                log.info("Loaded {} Upstox {} equity instruments", loaded.size(), exchange);
                return loaded;
            } catch (RuntimeException | IOException exception) {
                if (current != null) {
                    log.error("Could not refresh Upstox {} instruments; using list from {}: {}",
                            exchange, current.loadedOn(), exception.getMessage());
                    return current.bySymbol();
                }
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Could not load Upstox " + exchange + " instrument list", exception);
            }
        }
    }

    private Map<String, Instrument> download(String exchange) throws IOException {
        String url = upstoxProperties.getInstrumentsUrl().replace("{exchange}", exchange);
        String equitySegment = exchange + "_EQ";
        try {
            return restClient.get().uri(url).exchange((request, response) -> {
                if (response.getStatusCode().isError()) {
                    throw new IOException("HTTP " + response.getStatusCode().value() + " from " + url);
                }
                return parse(response.getBody(), equitySegment);
            });
        } catch (RestClientException exception) {
            throw new IOException(exception.getMessage(), exception);
        }
    }

    /** Streams the gzipped JSON array so the full file (including F&O rows) is never held in memory. */
    Map<String, Instrument> parse(InputStream gzipped, String equitySegment) throws IOException {
        Map<String, Instrument> bySymbol = new HashMap<>();
        try (InputStream in = new GZIPInputStream(gzipped);
             JsonParser parser = objectMapper.createParser(in)) {
            if (parser.nextToken() != JsonToken.START_ARRAY) {
                throw new IOException("Upstox instrument file is not a JSON array");
            }
            while (parser.nextToken() == JsonToken.START_OBJECT) {
                JsonNode row = objectMapper.readTree(parser);
                if (!equitySegment.equals(row.path("segment").asString(""))) {
                    continue;
                }
                String symbol = row.path("trading_symbol").asString("").toUpperCase(Locale.ROOT);
                String key = row.path("instrument_key").asString(null);
                if (symbol.isEmpty() || key == null) {
                    continue;
                }
                bySymbol.putIfAbsent(symbol, new Instrument(symbol, row.path("name").asString(null),
                        row.path("exchange").asString(null), row.path("isin").asString(null), key,
                        row.path("instrument_type").asString(null)));
            }
        }
        return bySymbol;
    }
}
