package com.stocknews.common.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * In-memory caches (Caffeine) for reads that every page asks for and that change rarely. A cache holds plain records,
 * never JPA entities. Each entry also expires after its time to live, so a change made by another instance, or straight
 * in the database, shows up within that time even when no eviction reached this instance. Hit and miss counts are
 * reported as {@code cache.gets} (Prometheus {@code cache_gets_total}, tag {@code cache}) because statistics are recorded.
 */
@Configuration
// Outside the transaction proxy (the default order is the same as the transaction advice's, which is a tie): a
// @CacheEvict then runs after the commit, so no request can load the old rows between the eviction and the commit.
@EnableCaching(order = Ordered.LOWEST_PRECEDENCE - 1)
public class CacheConfig {
    /** The sector lists, {@code SectorService.findAll} and {@code findByMarket}. */
    public static final String SECTORS = "sectors";
    /** The stock symbol lists of all sectors and of one sector, {@code StockService.find}. */
    public static final String STOCK_SYMBOLS = "stockSymbols";
    /** The list of every listed mutual fund with its categories and fund houses, {@code MutualFundCatalogSnapshot.get}. */
    public static final String MUTUAL_FUND_CATALOG = "mutualFundCatalog";
    /** Every listed security of a market, {@code ListedSymbolService.findSymbols}. */
    public static final String LISTED_SYMBOLS = "listedSymbols";
    /** Every past NAV of one mutual fund plan, {@code NavHistoryService.getHistory}. */
    public static final String NAV_HISTORY = "navHistory";
    /** The market value of every company listed in India by name, {@code CompanyMarketCapService.findMarketCaps}. */
    public static final String COMPANY_MARKET_CAPS = "companyMarketCaps";
    /** The SEC's fund number of every US fund by ticker, {@code SecEdgarClient.fetchSeriesBySymbol}. */
    public static final String SEC_FUND_SERIES = "secFundSeries";
    /** The symbol of every US company by its name, {@code UsCompanySymbols.findByNameKey}. */
    public static final String US_COMPANY_SYMBOLS = "usCompanySymbols";
    public static final String ANALYSIS_NEWS = "analysisNews";

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager manager = new CaffeineCacheManager();
        manager.registerCustomCache(SECTORS, build(Duration.ofMinutes(10), 10));
        manager.registerCustomCache(STOCK_SYMBOLS, build(Duration.ofMinutes(10), 200));
        // Changes only when a sync finishes, which clears it; the hour is the safety net.
        manager.registerCustomCache(MUTUAL_FUND_CATALOG, build(Duration.ofHours(1), 1));
        // Changes only when a symbol sync finishes, which clears it.
        manager.registerCustomCache(LISTED_SYMBOLS, build(Duration.ofHours(1), 2));
        // One NAV a day is added. A history is up to a few thousand small records.
        manager.registerCustomCache(NAV_HISTORY, build(Duration.ofHours(6), 100));
        // NSE publishes new values once a day, in the evening.
        manager.registerCustomCache(COMPANY_MARKET_CAPS, build(Duration.ofHours(1), 1));
        // New funds are added now and then.
        manager.registerCustomCache(SEC_FUND_SERIES, build(Duration.ofDays(1), 1));
        // Follows the symbol lists, which change once a day at most.
        manager.registerCustomCache(US_COMPANY_SYMBOLS, build(Duration.ofHours(1), 1));
        manager.registerCustomCache(ANALYSIS_NEWS, build(Duration.ofMinutes(30), 300));
        manager.setAllowNullValues(false);
        return manager;
    }

    private static com.github.benmanes.caffeine.cache.Cache<Object, Object> build(Duration timeToLive, long maximumSize) {
        return Caffeine.newBuilder().expireAfterWrite(timeToLive).maximumSize(maximumSize).recordStats().build();
    }
}
