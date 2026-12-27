package com.stocknews.marketdata.symbols;

import com.stocknews.common.config.CacheConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The downloaded symbol lists in PostgreSQL, table {@code listed_symbols}. */
@Service
@RequiredArgsConstructor
public class ListedSymbolService {
    private static final int BATCH = 1000;
    private static final String INSERT = "INSERT INTO listed_symbols "
            + "(source, symbol, name, etf, exchange, series, isin, synced_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

    private final ListedSymbolRepository listedSymbolRepository;
    private final JdbcTemplate jdbcTemplate;

    /** Every security of the market once, ordered by list and then symbol. Kept in memory until a list is replaced. */
    @Cacheable(cacheNames = CacheConfig.LISTED_SYMBOLS, unless = "#result.isEmpty()")
    @Transactional(readOnly = true)
    public List<ListedSymbolRow> findSymbols(SymbolMarket market) {
        Map<String, ListedSymbolRow> rowsBySymbol = new LinkedHashMap<>();
        Set<String> isins = new HashSet<>();
        for (SymbolSource source : SymbolSource.of(market)) {
            // An ISIN seen in an earlier list is the same security, perhaps under another symbol on the other exchange.
            List<ListedSymbolRow> rows = listedSymbolRepository.findAllBySourceOrderBySymbol(source).stream()
                    .map(ListedSymbol::toRow)
                    .filter(row -> row.isin() == null || !isins.contains(row.isin()))
                    .toList();
            for (ListedSymbolRow row : rows) {
                rowsBySymbol.putIfAbsent(row.symbol(), row);
                if (row.isin() != null) {
                    isins.add(row.isin());
                }
            }
        }
        return List.copyOf(rowsBySymbol.values());
    }

    @Transactional(readOnly = true)
    public boolean hasEveryList(SymbolMarket market) {
        return SymbolSource.of(market).stream().allMatch(listedSymbolRepository::existsBySource);
    }

    /** Replaces the given lists, all or none; other lists stay as they are. */
    @CacheEvict(cacheNames = CacheConfig.LISTED_SYMBOLS, allEntries = true)
    @Transactional
    public void replaceLists(Map<SymbolSource, List<ListedSymbolRow>> lists) {
        Timestamp now = Timestamp.from(Instant.now());
        lists.forEach((source, rows) -> {
            jdbcTemplate.update("DELETE FROM listed_symbols WHERE source = ?", source.name());
            jdbcTemplate.batchUpdate(INSERT, distinctBySymbol(rows), BATCH, (statement, row) -> {
                statement.setString(1, source.name());
                statement.setString(2, row.symbol());
                statement.setString(3, shorten(row.name()));
                statement.setBoolean(4, row.etf());
                statement.setString(5, row.exchange());
                statement.setString(6, row.series());
                statement.setString(7, row.isin());
                statement.setTimestamp(8, now);
            });
        });
    }

    private static Collection<ListedSymbolRow> distinctBySymbol(List<ListedSymbolRow> rows) {
        Map<String, ListedSymbolRow> rowsBySymbol = new LinkedHashMap<>();
        rows.forEach(row -> rowsBySymbol.putIfAbsent(row.symbol(), row));
        return rowsBySymbol.values();
    }

    private static String shorten(String name) {
        return name == null || name.length() <= ListedSymbol.NAME_LENGTH ? name
                : name.substring(0, ListedSymbol.NAME_LENGTH);
    }
}
