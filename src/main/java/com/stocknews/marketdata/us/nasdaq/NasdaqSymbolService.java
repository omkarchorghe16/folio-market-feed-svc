package com.stocknews.marketdata.us.nasdaq;

import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.symbols.ListedSymbolService;
import com.stocknews.marketdata.symbols.SymbolMarket;
import com.stocknews.marketdata.symbols.SymbolSearch;
import com.stocknews.marketdata.symbols.SymbolSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The US symbol list for type-ahead dropdowns, from Nasdaq Trader's symbol directory and stored in PostgreSQL.
 * {@link #refreshSymbolLists()} replaces both lists only after both downloads parse, so a failed or partial download never
 * removes the previous ones.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NasdaqSymbolService {
    public record SyncResult(int equities, int etfs, Instant syncedAt) {
    }

    private final NasdaqSymbolListClient nasdaqSymbolListClient;
    private final ListedSymbolService listedSymbolService;

    /** Downloads both Nasdaq Trader files and replaces the stored lists. */
    public synchronized SyncResult refreshSymbolLists() {
        Map<SymbolSource, List<ListedSymbolRow>> lists = new EnumMap<>(SymbolSource.class);
        try {
            for (NasdaqSymbolFile file : NasdaqSymbolFile.values()) {
                lists.put(sourceOf(file), NasdaqSymbolFileParser.parse(nasdaqSymbolListClient.fetchSymbolList(file), file));
            }
        } catch (IOException | IllegalArgumentException exception) {
            log.error("Nasdaq symbol sync failed; keeping the previously stored lists: {}", exception.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not download the Nasdaq symbol lists; previous lists were kept", exception);
        }
        listedSymbolService.replaceLists(lists);

        List<ListedSymbolRow> symbols = listedSymbolService.findSymbols(SymbolMarket.US);
        int etfs = (int) symbols.stream().filter(ListedSymbolRow::etf).count();
        int equities = symbols.size() - etfs;
        log.info("Nasdaq symbol sync saved {} equities and {} ETFs", equities, etfs);
        return new SyncResult(equities, etfs, Instant.now());
    }

    public boolean hasStoredSymbolLists() {
        return listedSymbolService.hasEveryList(SymbolMarket.US);
    }

    /**
     * Symbols whose ticker or name matches {@code query}, best matches first (see {@link SymbolSearch}).
     *
     * @param query optional search text; blank returns every symbol ordered by ticker
     * @param type  optional EQUITY or ETF filter; null returns both
     * @param limit optional maximum number of results; null returns all matches
     */
    public List<NasdaqSymbol> search(String query, NasdaqSymbolType type, Integer limit) {
        List<ListedSymbolRow> symbols = listedSymbolService.findSymbols(SymbolMarket.US);
        if (symbols.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Nasdaq symbol lists are not downloaded yet; call POST /api/us/nasdaq/sync");
        }
        return SymbolSearch.search(symbols.stream().filter(row -> type == null || type == typeOf(row)), query, limit)
                .stream()
                .map(row -> new NasdaqSymbol(row.symbol(), row.name(), typeOf(row), row.exchange()))
                .toList();
    }

    private static SymbolSource sourceOf(NasdaqSymbolFile file) {
        return switch (file) {
            case NASDAQ_LISTED -> SymbolSource.NASDAQ_LISTED;
            case OTHER_LISTED -> SymbolSource.OTHER_LISTED;
        };
    }

    private static NasdaqSymbolType typeOf(ListedSymbolRow row) {
        return row.etf() ? NasdaqSymbolType.ETF : NasdaqSymbolType.EQUITY;
    }
}
