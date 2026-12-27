package com.stocknews.marketdata.india.nse;

import com.stocknews.marketdata.india.upstox.UpstoxInstrumentRegistry;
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
import java.util.Set;

/**
 * The India symbol list for type-ahead dropdowns: NSE's own lists (main board, small companies, ETFs), and from Upstox's public
 * instrument files what NSE's lists leave out (REITs and trusts) and the companies that are only on BSE. Stored in PostgreSQL.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NseSymbolService {
    private static final String NSE = "NSE";
    private static final String BSE = "BSE";
    private static final String COMPANY_ISIN_PREFIX = "INE";
    /** Characters 8 and 9 of an ISIN say what it is: 01 equity share, 23 infrastructure trust, 25 REIT; bonds have others. */
    private static final Set<String> SHARE_AND_TRUST_CODES = Set.of("01", "23", "25");

    public record SyncResult(int equities, int etfs, Instant syncedAt) {
    }

    @FunctionalInterface
    private interface Download {
        List<ListedSymbolRow> fetch() throws IOException;
    }

    private final NseSymbolListClient nseSymbolListClient;
    private final UpstoxInstrumentRegistry upstoxInstrumentRegistry;
    private final ListedSymbolService listedSymbolService;

    /**
     * Downloads every list and replaces the stored ones. When NSE's main or ETF list fails nothing changes; when one of the
     * other lists fails, its stored rows stay and the rest is still replaced.
     */
    public synchronized SyncResult refreshSymbolLists() {
        Map<SymbolSource, List<ListedSymbolRow>> lists = new EnumMap<>(SymbolSource.class);
        try {
            lists.put(SymbolSource.NSE_EQUITY, fetchNseList(NseSymbolFile.EQUITY));
            lists.put(SymbolSource.NSE_ETF, fetchNseList(NseSymbolFile.ETF));
        } catch (IOException | IllegalArgumentException exception) {
            log.error("NSE symbol sync failed; keeping the previously stored lists: {}", exception.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not download the NSE symbol lists; previous lists were kept", exception);
        }
        addIfAvailable(lists, SymbolSource.NSE_SME, () -> fetchNseList(NseSymbolFile.SME));
        addIfAvailable(lists, SymbolSource.NSE_OTHER, () -> fetchUpstoxList(NSE));
        addIfAvailable(lists, SymbolSource.BSE_EQUITY, () -> fetchUpstoxList(BSE));
        listedSymbolService.replaceLists(lists);

        List<ListedSymbolRow> symbols = listedSymbolService.findSymbols(SymbolMarket.INDIA);
        int etfs = (int) symbols.stream().filter(ListedSymbolRow::etf).count();
        int equities = symbols.size() - etfs;
        log.info("India symbol sync saved {} lists: {} equities and {} ETFs", lists.size(), equities, etfs);
        return new SyncResult(equities, etfs, Instant.now());
    }

    public boolean hasStoredSymbolLists() {
        return listedSymbolService.hasEveryList(SymbolMarket.INDIA);
    }

    /**
     * Symbols whose ticker or name matches {@code query}, best matches first (see {@link SymbolSearch}).
     *
     * @param query optional search text; blank returns every symbol ordered by ticker
     * @param type  optional EQUITY or ETF filter; null returns both
     * @param limit optional maximum number of results; null returns all matches
     */
    public List<NseSymbol> search(String query, NseSymbolType type, Integer limit) {
        List<ListedSymbolRow> symbols = listedSymbolService.findSymbols(SymbolMarket.INDIA);
        if (symbols.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "NSE symbol lists are not downloaded yet; call POST /api/india/nse/sync");
        }
        return SymbolSearch.search(symbols.stream().filter(row -> type == null || type == typeOf(row)), query, limit)
                .stream()
                .map(row -> new NseSymbol(row.symbol(), row.name(), typeOf(row), row.series(), row.isin(), row.exchange()))
                .toList();
    }

    private List<ListedSymbolRow> fetchNseList(NseSymbolFile file) throws IOException {
        return NseSymbolCsvParser.parse(nseSymbolListClient.fetchSymbolList(file), file);
    }

    private List<ListedSymbolRow> fetchUpstoxList(String exchange) {
        List<ListedSymbolRow> rows = upstoxInstrumentRegistry.listInstruments(exchange).stream()
                .filter(instrument -> isShareOrTrust(instrument.isin()))
                .map(instrument -> new ListedSymbolRow(instrument.tradingSymbol(), instrument.name(), false, exchange,
                        instrument.series(), instrument.isin()))
                .toList();
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Upstox " + exchange + " list has no shares");
        }
        return rows;
    }

    private static void addIfAvailable(Map<SymbolSource, List<ListedSymbolRow>> lists, SymbolSource source,
                                       Download download) {
        try {
            lists.put(source, download.fetch());
        } catch (IOException | IllegalArgumentException | ResponseStatusException exception) {
            log.warn("Symbol list {} not refreshed; keeping its stored rows: {}", source, exception.getMessage());
        }
    }

    private static boolean isShareOrTrust(String isin) {
        return isin != null && isin.length() == 12 && isin.startsWith(COMPANY_ISIN_PREFIX)
                && SHARE_AND_TRUST_CODES.contains(isin.substring(7, 9));
    }

    private static NseSymbolType typeOf(ListedSymbolRow row) {
        return row.etf() ? NseSymbolType.ETF : NseSymbolType.EQUITY;
    }
}
