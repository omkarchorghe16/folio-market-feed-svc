package com.stocknews.marketdata.prices;

import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.india.nse.NseDailyStats;
import com.stocknews.marketdata.india.nse.NseDailyStatsRepository;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketData;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The last saved prices of many symbols, for overviews. Unlike the combined market data it never starts a refresh, so a page
 * can ask for hundreds of symbols without using a provider's quota. India: NSE's daily file; US: the saved Finnhub quotes.
 */
@Service
@RequiredArgsConstructor
public class SavedPriceService {
    private static final ZoneId US_EXCHANGE_ZONE = ZoneId.of("America/New_York");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final FinnhubMarketDataRepository finnhubMarketDataRepository;
    private final NseDailyStatsRepository nseDailyStatsRepository;

    /** Symbols without a saved price are left out. */
    public List<SavedPrice> listSavedPrices(SectorMarket market, List<String> requestedSymbols) {
        List<String> symbols = requestedSymbols.stream().map(symbol -> symbol.toUpperCase(Locale.ROOT)).distinct().toList();
        return market == SectorMarket.INDIA
                ? nseDailyStatsRepository.findAllById(symbols).stream()
                        .map(SavedPriceService::toSavedPrice).filter(Objects::nonNull).toList()
                : finnhubMarketDataRepository.findAllBySymbolIn(symbols).stream()
                        .map(SavedPriceService::toSavedPrice).filter(Objects::nonNull).toList();
    }

    private static SavedPrice toSavedPrice(NseDailyStats stats) {
        if (stats.getClose() == null) {
            return null;
        }
        BigDecimal previous = stats.getPreviousClose();
        BigDecimal change = previous == null || previous.signum() <= 0 ? null
                : stats.getClose().subtract(previous).multiply(HUNDRED).divide(previous, 2, RoundingMode.HALF_UP);
        return new SavedPrice(stats.getSymbol(), stats.getClose(), change, stats.getTradeDate());
    }

    /** A quote without its exchange time is left out: its day would be a guess. */
    private static SavedPrice toSavedPrice(FinnhubMarketData quote) {
        if (quote.getPrice() == null || quote.getPrice().signum() <= 0 || quote.getQuoteTime() == null) {
            return null;
        }
        LocalDate day = Instant.ofEpochSecond(quote.getQuoteTime()).atZone(US_EXCHANGE_ZONE).toLocalDate();
        return new SavedPrice(quote.getSymbol(), quote.getPrice(), quote.getChangePercentage(), day);
    }
}
