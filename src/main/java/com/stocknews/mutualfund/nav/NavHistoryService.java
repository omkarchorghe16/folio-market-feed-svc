package com.stocknews.mutualfund.nav;

import com.stocknews.common.config.CacheConfig;
import com.stocknews.mutualfund.MutualFundSourceException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/** Keeps the NAV histories in memory for some hours, as a day adds one NAV. A failure is not kept. */
@Service
@RequiredArgsConstructor
public class NavHistoryService {
    private final NavHistorySource navHistorySource;

    /** @throws MutualFundSourceException when the history cannot be read */
    @Cacheable(cacheNames = CacheConfig.NAV_HISTORY, sync = true)
    public NavHistory getHistory(String schemeCode) {
        return navHistorySource.fetchHistory(schemeCode);
    }
}
