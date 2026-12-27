package com.stocknews.marketdata.india.market;

import com.stocknews.marketdata.MarketValue;
import com.stocknews.marketdata.india.nse.NseDailyStats;
import com.stocknews.marketdata.india.upstox.UpstoxStockFundamentals;
import com.stocknews.marketdata.india.upstox.UpstoxStockQuote;
import com.stocknews.marketdata.india.market.TapetideProfileReader.TapetideProfile;
import com.stocknews.marketdata.symbols.ListedSymbolRow;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.function.Function;

/**
 * The one place that decides which provider an India value comes from.
 *
 * <ul>
 * <li>Price, change, open/high/low, previous close and volume: the newer of the Upstox quote and the Tapetide
 *     profile's price; Tapetide when equal.</li>
 * <li>P/E, P/B, ROE, ROA and ROCE: Upstox when it was saved after the Tapetide profile, else Tapetide; either fills
 *     a value the other lacks.</li>
 * <li>Company name, industry and description: Tapetide, else Upstox. Sector and every other company figure:
 *     Tapetide only.</li>
 * <li>NSE's daily file is the reserve: its closing price when it is newer than both others (so when Upstox is down),
 *     and its P/E, market cap and 52-week range when no other provider has one or theirs is over a week older.</li>
 * <li>Name and asset type of a symbol that no provider describes: the exchange's symbol list.</li>
 * </ul>
 */
@Component
public class IndiaMarketDataMerger {
    static final String TAPETIDE = "Tapetide";
    static final String UPSTOX = "Upstox";
    static final String NSE = "NSE";
    /** A provider's figure this much older than NSE's is no longer preferred. */
    private static final Duration OUTDATED = Duration.ofDays(7);
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final LocalTime MARKET_CLOSE = LocalTime.of(15, 30);

    /** Any of the providers' rows may be null, but not all; {@code listed} may be null too. */
    public IndiaMarketRow merge(String symbol, TapetideProfile tapetide, UpstoxStockQuote quote,
                                UpstoxStockFundamentals fundamentals, NseDailyStats daily, ListedSymbolRow listed) {
        Provider<TapetideProfile> profile = new Provider<>(tapetide, TAPETIDE,
                tapetide == null ? null : tapetide.savedAt());
        Provider<TapetideProfile> profilePrice = new Provider<>(tapetide, TAPETIDE,
                tapetide == null ? null : tapetide.priceTime());
        Provider<UpstoxStockQuote> live = new Provider<>(quote, UPSTOX, quote == null ? null : quoteTime(quote));
        Provider<UpstoxStockFundamentals> ratios = new Provider<>(fundamentals, UPSTOX,
                fundamentals == null ? null : instant(fundamentals.getUpdatedDate()));
        Provider<NseDailyStats> reserve = new Provider<>(daily, NSE,
                daily == null ? null : daily.getTradeDate().atTime(MARKET_CLOSE).atZone(INDIA).toInstant());
        Provider<ListedSymbolRow> symbolList = new Provider<>(listed, listed == null ? null : listed.exchange(), null);

        boolean useQuote = quote != null && quote.getLastPrice() != null
                && (profilePrice.asOf == null || isAfter(live.asOf, profilePrice.asOf));
        boolean upstoxRatiosFirst = tapetide == null || isAfter(ratios.asOf, profile.asOf);
        boolean hasOtherPrice = useQuote || tapetide != null && tapetide.price() != null;
        boolean useReservePrice = daily != null && daily.getClose() != null
                && (!hasOtherPrice || isAfter(reserve.asOf, useQuote ? live.asOf : profilePrice.asOf));
        IndiaMarketRow.IndiaMarketRowBuilder row = IndiaMarketRow.builder().symbol(symbol);

        if (useReservePrice) {
            row.price(reserve.value(NseDailyStats::getClose))
                    .change(reserve.value(source -> change(source.getClose(), source.getPreviousClose())))
                    .changePercentage(reserve.value(source -> percentage(
                            change(source.getClose(), source.getPreviousClose()), source.getPreviousClose())))
                    .previousClose(reserve.value(NseDailyStats::getPreviousClose))
                    .open(reserve.value(NseDailyStats::getOpen))
                    .dayHigh(reserve.value(NseDailyStats::getDayHigh))
                    .dayLow(reserve.value(NseDailyStats::getDayLow))
                    .volume(reserve.value(source -> source.getVolume() == null ? null
                            : BigDecimal.valueOf(source.getVolume())));
        } else if (useQuote) {
            BigDecimal previousClose = previousClose(quote);
            row.price(live.value(UpstoxStockQuote::getLastPrice))
                    .change(live.value(UpstoxStockQuote::getNetChange))
                    .changePercentage(live.value(source -> percentage(source.getNetChange(), previousClose)))
                    .previousClose(live.value(source -> previousClose))
                    .open(live.value(UpstoxStockQuote::getOpen))
                    .dayHigh(live.value(UpstoxStockQuote::getHigh))
                    .dayLow(live.value(UpstoxStockQuote::getLow))
                    .volume(live.value(source -> source.getVolume() == null ? null
                            : BigDecimal.valueOf(source.getVolume())));
        } else {
            row.price(profilePrice.value(TapetideProfile::price))
                    .change(profilePrice.value(TapetideProfile::change))
                    .changePercentage(profilePrice.value(TapetideProfile::changePercentage))
                    .previousClose(profilePrice.value(TapetideProfile::previousClose))
                    .open(profilePrice.value(TapetideProfile::open))
                    .dayHigh(profilePrice.value(TapetideProfile::dayHigh))
                    .dayLow(profilePrice.value(TapetideProfile::dayLow))
                    .volume(profilePrice.value(TapetideProfile::volume));
        }

        return row
                .marketCap(current(profile.value(source -> source.company().marketCap()),
                        reserve.value(NseDailyStats::getMarketCap)))
                .week52High(current(profile.value(source -> source.company().week52High()),
                        reserve.value(NseDailyStats::getWeek52High)))
                .week52Low(current(profile.value(source -> source.company().week52Low()),
                        reserve.value(NseDailyStats::getWeek52Low)))
                .peRatio(current(ratio(upstoxRatiosFirst, ratios.value(UpstoxStockFundamentals::getPeRatio),
                        profile.value(TapetideProfile::peRatio)), reserve.value(NseDailyStats::getPeRatio)))
                .priceToBook(ratio(upstoxRatiosFirst, ratios.value(UpstoxStockFundamentals::getPriceToBook),
                        profile.value(TapetideProfile::priceToBook)))
                .roe(ratio(upstoxRatiosFirst, ratios.value(UpstoxStockFundamentals::getRoe),
                        profile.value(TapetideProfile::roe)))
                .roa(ratio(upstoxRatiosFirst, ratios.value(UpstoxStockFundamentals::getRoa),
                        profile.value(TapetideProfile::roa)))
                .roce(ratio(upstoxRatiosFirst, ratios.value(UpstoxStockFundamentals::getRoce),
                        profile.value(TapetideProfile::roce)))
                .companyName(first(first(profile.value(TapetideProfile::companyName),
                        live.value(UpstoxStockQuote::getName)), symbolList.value(ListedSymbolRow::name)))
                .sector(profile.value(TapetideProfile::sector))
                .industry(first(profile.value(TapetideProfile::industry),
                        ratios.value(UpstoxStockFundamentals::getSector)))
                .description(first(profile.value(TapetideProfile::description),
                        ratios.value(UpstoxStockFundamentals::getCompanyProfile)))
                .assetType(first(profile.value(TapetideProfile::assetType),
                        symbolList.value(source -> source.etf() ? "ETF" : "Equity")))
                .company(profile.value(TapetideProfile::company))
                .build();
    }

    private static <T> MarketValue<T> ratio(boolean upstoxFirst, MarketValue<T> upstox, MarketValue<T> tapetide) {
        return upstoxFirst ? first(upstox, tapetide) : first(tapetide, upstox);
    }

    /** The provider's value, unless it is missing or much older than the reserve's. */
    private static <T> MarketValue<T> current(MarketValue<T> preferred, MarketValue<T> reserve) {
        if (preferred == null || reserve == null) {
            return first(preferred, reserve);
        }
        boolean outdated = preferred.asOf() == null || preferred.asOf().isBefore(reserve.asOf().minus(OUTDATED));
        return outdated ? reserve : preferred;
    }

    private static <T> MarketValue<T> first(MarketValue<T> preferred, MarketValue<T> fallback) {
        return preferred != null ? preferred : fallback;
    }

    /** Upstox's net change is measured from the previous close. */
    private static BigDecimal previousClose(UpstoxStockQuote quote) {
        return quote.getNetChange() == null ? null : quote.getLastPrice().subtract(quote.getNetChange());
    }

    private static BigDecimal change(BigDecimal price, BigDecimal previousClose) {
        return previousClose == null ? null : price.subtract(previousClose);
    }

    private static BigDecimal percentage(BigDecimal change, BigDecimal previousClose) {
        if (change == null || previousClose == null || previousClose.signum() == 0) {
            return null;
        }
        return change.multiply(BigDecimal.valueOf(100)).divide(previousClose, MathContext.DECIMAL64);
    }

    /** The exchange time of the quote, or when it was saved if Upstox sent no readable time. */
    private static Instant quoteTime(UpstoxStockQuote quote) {
        Instant exchangeTime = quote.getQuoteTimestamp() == null ? null
                : TapetideProfileReader.parseTime(quote.getQuoteTimestamp());
        return exchangeTime != null ? exchangeTime : instant(quote.getUpdatedDate());
    }

    private static boolean isAfter(Instant time, Instant other) {
        return time != null && (other == null || time.isAfter(other));
    }

    private static Instant instant(LocalDateTime time) {
        return time == null ? null : time.atZone(ZoneId.systemDefault()).toInstant();
    }

    private record Provider<R>(R row, String source, Instant asOf) {
        /** Null when this provider has no row, or no such value. */
        private <T> MarketValue<T> value(Function<R, T> field) {
            T value = row == null ? null : field.apply(row);
            if (value == null || value instanceof String text && text.isBlank()) {
                return null;
            }
            return new MarketValue<>(value, source, asOf);
        }
    }
}
