package com.stocknews.mutualfund;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.stocknews.common.config.CacheConfig;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/** The fund list is built once and reused until a sync clears it; the cache holds plain records, not entities. */
@SpringJUnitConfig
class MutualFundCatalogCacheTest {

    @Configuration
    @Import({CacheConfig.class, MutualFundCatalogSnapshot.class})
    static class Config {
        @Bean
        MfFundRepository fundRepository() {
            return mock(MfFundRepository.class);
        }

        @Bean
        MfFundReturnRepository returnRepository() {
            return mock(MfFundReturnRepository.class);
        }

        @Bean
        MfAmcRepository amcRepository() {
            return mock(MfAmcRepository.class);
        }
    }

    @Autowired
    private MutualFundCatalogSnapshot snapshot;

    @Autowired
    private MfFundRepository fundRepository;

    @Autowired
    private CacheManager caches;

    @BeforeEach
    void start() {
        caches.getCache(CacheConfig.MUTUAL_FUND_CATALOG).clear();
        reset(fundRepository);
    }

    @Test
    void theListIsBuiltOnceAndAgainAfterAClear() {
        MutualFundCatalogSnapshot.Data first = snapshot.get();

        assertSame(first, snapshot.get());
        verify(fundRepository, times(1)).findByListedTrue();

        snapshot.clear();
        MutualFundCatalogSnapshot.Data second = snapshot.get();

        assertNotSame(first, second);
        verify(fundRepository, times(2)).findByListedTrue();
        assertEquals(List.of(), second.rows());
    }
}
