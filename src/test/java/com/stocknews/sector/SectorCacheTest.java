package com.stocknews.sector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.github.benmanes.caffeine.cache.stats.CacheStats;
import com.stocknews.common.config.CacheConfig;
import com.stocknews.common.model.SectorMarket;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.context.annotation.Import;

/** The sector and symbol lists come from the cache until a write to their own table drops them. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({SectorService.class, StockService.class, CacheConfig.class})
class SectorCacheTest {

    @Autowired
    private SectorService sectors;

    @Autowired
    private StockService stocks;

    @Autowired
    private CacheManager caches;

    // The cache outlives the test's rolled-back transaction, so each test starts and leaves it empty.
    @BeforeEach
    @AfterEach
    void emptyTheCaches() {
        caches.getCache(CacheConfig.SECTORS).clear();
        caches.getCache(CacheConfig.STOCK_SYMBOLS).clear();
    }

    private CacheStats stats(String name) {
        return ((CaffeineCache) caches.getCache(name)).getNativeCache().stats();
    }

    @Test
    void aSecondReadOfASectorListComesFromTheCacheAndEachMarketHasItsOwnEntry() {
        sectors.create(new SectorRequest("Cement", SectorMarket.INDIA));
        List<SectorResponse> first = sectors.findByMarket(SectorMarket.INDIA);
        long hits = stats(CacheConfig.SECTORS).hitCount();

        assertSame(first, sectors.findByMarket(SectorMarket.INDIA));
        assertEquals(hits + 1, stats(CacheConfig.SECTORS).hitCount());
        assertEquals(List.of(), sectors.findByMarket(SectorMarket.US));
    }

    @Test
    void everySectorWriteIsVisibleOnTheNextRead() {
        assertEquals(0, sectors.findAll().size());
        SectorResponse created = sectors.create(new SectorRequest("Cement", SectorMarket.INDIA));
        assertEquals(1, sectors.findAll().size());
        assertEquals(1, sectors.findByMarket(SectorMarket.INDIA).size());

        sectors.update(created.id(), new SectorRequest("Cements", SectorMarket.INDIA));
        assertEquals("Cements", sectors.findByMarket(SectorMarket.INDIA).get(0).sectorName());

        sectors.delete(created.id());
        assertEquals(0, sectors.findAll().size());
        assertEquals(0, sectors.findByMarket(SectorMarket.INDIA).size());
    }

    @Test
    void stockListsAreCachedPerSectorAndEveryStockWriteIsVisibleOnTheNextRead() {
        SectorResponse sector = sectors.create(new SectorRequest("Cement", SectorMarket.INDIA));
        assertEquals(0, stocks.find(sector.id(), null).size());
        assertEquals(0, stocks.find(null, null).size());

        StockResponse stock = stocks.create(new StockRequest("ULTRACEMCO", sector.id()));
        assertEquals(1, stocks.find(sector.id(), null).size());
        assertEquals(1, stocks.find(null, null).size());

        long hits = stats(CacheConfig.STOCK_SYMBOLS).hitCount();
        stocks.find(sector.id(), null);
        assertEquals(hits + 1, stats(CacheConfig.STOCK_SYMBOLS).hitCount());

        // A search by ticker is never cached: no hit is counted and nothing is stored.
        long gets = stats(CacheConfig.STOCK_SYMBOLS).requestCount();
        assertEquals(1, stocks.find(null, "ultracemco").size());
        assertEquals(gets, stats(CacheConfig.STOCK_SYMBOLS).requestCount());

        stocks.delete(stock.id());
        assertEquals(0, stocks.find(sector.id(), null).size());
        assertEquals(0, stocks.find(null, null).size());
    }
}
