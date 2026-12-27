package com.stocknews.marketdata.us.market;

import com.stocknews.marketdata.MarketValue;
import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.us.alphavantage.AlphaVantageOverview;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketData;
import com.stocknews.marketdata.us.fmp.FmpProperties;
import com.stocknews.marketdata.us.fmp.FmpStockProfile;
import com.stocknews.marketdata.us.twelvedata.TwelveDataQuote;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The one place that decides which provider a US value comes from.
 *
 * <ul>
 * <li>Price, change and previous close: the more recently saved of Finnhub and FMP; Finnhub when equal.</li>
 * <li>Open, day high and low: Finnhub only. Volume, sector, description, country, ETF flag: FMP.</li>
 * <li>P/E, EPS, beta and 52-week range: Finnhub, else FMP.</li>
 * <li>Market cap and company texts: FMP, else Finnhub. Other company facts: FMP only.</li>
 * <li>Reserve of the price, the day's values and the volume: Twelve Data, when the others have none or one that is
 *     hours older. It also fills a missing 52-week range.</li>
 * <li>Reserve of a company's figures and texts: Alpha Vantage, only where the others have none.</li>
 * <li>Name and ETF flag of a symbol that no provider describes: Nasdaq Trader's symbol list.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class UsMarketDataMerger {
    static final String FINNHUB = "Finnhub";
    static final String FMP = "FMP";
    static final String TWELVE_DATA = "Twelve Data";
    static final String ALPHA_VANTAGE = "Alpha Vantage";
    static final String SYMBOL_LIST = "Nasdaq Trader";

    private final FmpProperties fmpProperties;
    private final ObjectMapper objectMapper;

    /** At least one provider must have a row. */
    public UsMarketRow merge(String symbol, UsSavedMarketData saved) {
        FinnhubMarketData finnhub = saved.finnhub();
        FmpStockProfile fmp = saved.fmp();
        Provider<FinnhubMarketData> live = new Provider<>(finnhub, FINNHUB,
                finnhub == null ? null : instant(finnhub.getUpdatedDate(), ZoneId.systemDefault()));
        Provider<FinnhubMarketData> ratios = new Provider<>(finnhub, FINNHUB,
                finnhub == null ? null : instant(finnhub.getDetailsUpdatedDate(), ZoneId.systemDefault()));
        // FMP rows are stamped in the zone that decides how old they are.
        Provider<FmpStockProfile> profile = new Provider<>(fmp, FMP, fmp == null ? null
                : instant(fmp.getUpdatedDate(), ZoneId.of(fmpProperties.getProfileRefreshTimeZone())));
        TwelveDataQuote quote = saved.twelveData();
        Provider<TwelveDataQuote> reserve = new Provider<>(quote, TWELVE_DATA,
                quote == null ? null : instant(quote.getUpdatedDate(), ZoneId.systemDefault()));
        AlphaVantageOverview alphaVantage = saved.alphaVantage();
        Provider<AlphaVantageOverview> overview = new Provider<>(alphaVantage, ALPHA_VANTAGE,
                alphaVantage == null ? null : instant(alphaVantage.getUpdatedAt(), ZoneId.systemDefault()));
        // The price is in US dollars, so amounts in another currency would not fit it.
        Provider<AlphaVantageOverview> amounts =
                alphaVantage != null && "USD".equals(alphaVantage.getCurrency()) ? overview
                        : new Provider<>(null, ALPHA_VANTAGE, null);
        Provider<ListedSymbolRow> symbolList = new Provider<>(saved.listed(), SYMBOL_LIST, null);
        boolean fmpPriceIsNewer = fmp != null && fmp.getPrice() != null && isAfter(profile.asOf, live.asOf);
        boolean useFinnhubPrice = finnhub != null && finnhub.getPrice() != null && !fmpPriceIsNewer;

        MarketValue<BigDecimal> mainPrice = useFinnhubPrice ? live.value(FinnhubMarketData::getPrice)
                : profile.value(FmpStockProfile::getPrice);
        UsMarketRow.UsMarketRowBuilder row = UsMarketRow.builder().symbol(symbol);
        if (quote != null && quote.getPrice() != null && isOutdated(mainPrice, reserve.asOf)) {
            row.price(reserve.value(TwelveDataQuote::getPrice))
                    .change(reserve.value(TwelveDataQuote::getChange))
                    .changePercentage(reserve.value(TwelveDataQuote::getChangePercentage))
                    .previousClose(reserve.value(TwelveDataQuote::getPreviousClose))
                    .open(reserve.value(TwelveDataQuote::getOpen))
                    .dayHigh(reserve.value(TwelveDataQuote::getDayHigh))
                    .dayLow(reserve.value(TwelveDataQuote::getDayLow));
        } else {
            row.price(mainPrice)
                .change(useFinnhubPrice ? live.value(FinnhubMarketData::getChange)
                        : profile.value(FmpStockProfile::getChange))
                .changePercentage(useFinnhubPrice ? live.value(FinnhubMarketData::getChangePercentage)
                        : profile.value(FmpStockProfile::getChangePercentage))
                .previousClose(useFinnhubPrice ? live.value(FinnhubMarketData::getPreviousClose) : null)
                .open(useFinnhubPrice ? live.value(FinnhubMarketData::getOpen) : null)
                .dayHigh(useFinnhubPrice ? live.value(FinnhubMarketData::getDayHigh) : null)
                .dayLow(useFinnhubPrice ? live.value(FinnhubMarketData::getDayLow) : null);
        }
        MarketValue<Long> volume = profile.value(FmpStockProfile::getVolume);
        MarketValue<Long> reserveVolume = reserve.value(TwelveDataQuote::getVolume);

        return row
                .volume(reserveVolume != null && isOutdated(volume, reserve.asOf) ? reserveVolume : volume)
                .marketCap(first(profile.value(FmpStockProfile::getMarketCap),
                        ratios.value(FinnhubMarketData::getMarketCap),
                        amounts.value(AlphaVantageOverview::getMarketCapitalization)))
                .peRatio(first(ratios.value(FinnhubMarketData::getPeRatio),
                        profile.value(FmpStockProfile::getPeRatio),
                        overview.value(AlphaVantageOverview::getPeRatio)))
                .eps(first(ratios.value(FinnhubMarketData::getEps), profile.value(FmpStockProfile::getEps),
                        amounts.value(AlphaVantageOverview::getEps)))
                .beta(first(ratios.value(FinnhubMarketData::getBeta), profile.value(FmpStockProfile::getBeta),
                        overview.value(AlphaVantageOverview::getBeta)))
                .week52High(first(ratios.value(FinnhubMarketData::getWeek52High),
                        profile.value(source -> rangeEnd(source, 1)), reserve.value(TwelveDataQuote::getWeek52High),
                        amounts.value(AlphaVantageOverview::getWeek52High)))
                .week52Low(first(ratios.value(FinnhubMarketData::getWeek52Low),
                        profile.value(source -> rangeEnd(source, 0)), reserve.value(TwelveDataQuote::getWeek52Low),
                        amounts.value(AlphaVantageOverview::getWeek52Low)))
                .companyName(first(profile.value(FmpStockProfile::getCompanyName),
                        ratios.value(FinnhubMarketData::getCompanyName),
                        overview.value(AlphaVantageOverview::getName), reserve.value(TwelveDataQuote::getName),
                        symbolList.value(ListedSymbolRow::name)))
                .sector(first(profile.value(FmpStockProfile::getSector),
                        overview.value(source -> titleCase(source.getSector()))))
                .industry(first(profile.value(FmpStockProfile::getIndustry),
                        ratios.value(FinnhubMarketData::getIndustry),
                        overview.value(source -> titleCase(source.getIndustry()))))
                .exchange(first(profile.value(FmpStockProfile::getExchange),
                        ratios.value(FinnhubMarketData::getExchange),
                        overview.value(AlphaVantageOverview::getExchange), reserve.value(TwelveDataQuote::getExchange)))
                .country(first(profile.value(FmpStockProfile::getCountry),
                        overview.value(source -> "USA".equals(source.getCountry()) ? "US" : source.getCountry())))
                .website(first(profile.value(FmpStockProfile::getWebsite),
                        ratios.value(FinnhubMarketData::getWebsite)))
                .description(first(profile.value(FmpStockProfile::getDescription),
                        overview.value(AlphaVantageOverview::getDescription)))
                .etf(first(profile.value(FmpStockProfile::getEtf), symbolList.value(ListedSymbolRow::etf)))
                .company(profile.value(source -> company(source, profile.asOf)))
                .build();
    }

    private UsCompanyProfile company(FmpStockProfile profile, Instant updatedAt) {
        JsonNode raw = rawPayload(profile);
        return UsCompanyProfile.builder()
                .profileId(profile.getId())
                .currency(profile.getCurrency())
                .exchangeShortName(profile.getExchangeShortName())
                .exchangeFullName(raw.path("exchangeFullName").asString(null))
                .cik(profile.getCik())
                .isin(profile.getIsin())
                .cusip(profile.getCusip())
                .ceo(profile.getCeo())
                .ipoDate(profile.getIpoDate())
                .fullTimeEmployees(profile.getFullTimeEmployees())
                .phone(profile.getPhone())
                .address(profile.getAddress())
                .city(profile.getCity())
                .state(profile.getState())
                .zip(profile.getZip())
                .image(raw.path("image").asString(null))
                .priceRange(profile.getPriceRange())
                .lastDividend(profile.getLastDividend())
                // Rows saved by earlier versions have the average volume only in the payload.
                .averageVolume(profile.getAverageVolume() != null ? profile.getAverageVolume()
                        : raw.hasNonNull("averageVolume") ? raw.path("averageVolume").asLong(0) : null)
                .activelyTrading(profile.getActivelyTrading())
                .fund(profile.getFund())
                .adr(profile.getAdr())
                .delisted(profile.getDelisted())
                .updatedAt(updatedAt)
                .build();
    }

    /** FMP's saved response, or an empty node when there is none or it cannot be read. */
    private JsonNode rawPayload(FmpStockProfile profile) {
        if (profile.getRawPayload() == null) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(profile.getRawPayload());
        } catch (JacksonException exception) {
            log.warn("Saved FMP payload for {} is not readable", profile.getSymbol());
            return objectMapper.createObjectNode();
        }
    }

    /** The first value there is, or null. */
    @SafeVarargs
    private static <T> MarketValue<T> first(MarketValue<T>... values) {
        return Arrays.stream(values).filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** Whether there is no value, or it is so much older than the reserve's that its provider does not answer. */
    private static boolean isOutdated(MarketValue<?> value, Instant reserveTime) {
        return value == null
                || reserveTime != null && isAfter(reserveTime.minus(UsReserveService.PRICE_OUTDATED), value.asOf());
    }

    /** The low (0) or high (1) of FMP's 52-week range, such as "59.63-95.2"; null when it is not readable. */
    private static BigDecimal rangeEnd(FmpStockProfile profile, int end) {
        String[] ends = profile.getPriceRange() == null ? new String[0] : profile.getPriceRange().split("-");
        if (ends.length != 2) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(ends[end].trim());
            return value.signum() > 0 ? value : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /** Alpha Vantage writes sectors and industries in capitals. */
    private static String titleCase(String text) {
        return text == null ? null : Arrays.stream(text.toLowerCase(Locale.ROOT).split(" "))
                .filter(word -> !word.isEmpty())
                .map(word -> word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1))
                .collect(Collectors.joining(" "));
    }

    private static boolean isAfter(Instant time, Instant other) {
        return time != null && (other == null || time.isAfter(other));
    }

    private static Instant instant(LocalDateTime time, ZoneId zone) {
        return time == null ? null : time.atZone(zone).toInstant();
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
