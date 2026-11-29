package com.stocknews.us.market;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.config.FmpProperties;
import com.stocknews.dto.MarketValue;
import com.stocknews.dto.UsCompanyProfile;
import com.stocknews.dto.UsMarketRow;
import com.stocknews.model.FinnhubMarketData;
import com.stocknews.model.FmpStockProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.function.Function;

/**
 * The one place that decides which provider a US value comes from.
 *
 * <ul>
 * <li>Price, change and previous close: the more recently saved of Finnhub and FMP; Finnhub when equal.</li>
 * <li>Open, day high and low: Finnhub only. Volume, sector, description, country, ETF flag: FMP only.</li>
 * <li>P/E, EPS, beta: Finnhub, else FMP. 52-week range: Finnhub only.</li>
 * <li>Market cap and company texts: FMP, else Finnhub. Other company facts: FMP only.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class UsMarketDataMerger {
    static final String FINNHUB = "Finnhub";
    static final String FMP = "FMP";

    private final FmpProperties fmpProperties;
    private final ObjectMapper objectMapper;

    /** Either row may be null, but not both. */
    public UsMarketRow merge(String symbol, FinnhubMarketData finnhub, FmpStockProfile fmp) {
        Provider<FinnhubMarketData> live = new Provider<>(finnhub, FINNHUB,
                finnhub == null ? null : instant(finnhub.getUpdatedDate(), ZoneId.systemDefault()));
        Provider<FinnhubMarketData> ratios = new Provider<>(finnhub, FINNHUB,
                finnhub == null ? null : instant(finnhub.getDetailsUpdatedDate(), ZoneId.systemDefault()));
        // FMP rows are stamped in the zone that decides how old they are.
        Provider<FmpStockProfile> profile = new Provider<>(fmp, FMP, fmp == null ? null
                : instant(fmp.getUpdatedDate(), ZoneId.of(fmpProperties.getProfileRefreshTimeZone())));
        boolean fmpPriceIsNewer = fmp != null && fmp.getPrice() != null && isAfter(profile.asOf, live.asOf);
        boolean useFinnhubPrice = finnhub != null && finnhub.getPrice() != null && !fmpPriceIsNewer;

        return UsMarketRow.builder()
                .symbol(symbol)
                .price(useFinnhubPrice ? live.value(FinnhubMarketData::getPrice)
                        : profile.value(FmpStockProfile::getPrice))
                .change(useFinnhubPrice ? live.value(FinnhubMarketData::getChange)
                        : profile.value(FmpStockProfile::getChange))
                .changePercentage(useFinnhubPrice ? live.value(FinnhubMarketData::getChangePercentage)
                        : profile.value(FmpStockProfile::getChangePercentage))
                .previousClose(useFinnhubPrice ? live.value(FinnhubMarketData::getPreviousClose) : null)
                .open(useFinnhubPrice ? live.value(FinnhubMarketData::getOpen) : null)
                .dayHigh(useFinnhubPrice ? live.value(FinnhubMarketData::getDayHigh) : null)
                .dayLow(useFinnhubPrice ? live.value(FinnhubMarketData::getDayLow) : null)
                .volume(profile.value(FmpStockProfile::getVolume))
                .marketCap(first(profile.value(FmpStockProfile::getMarketCap),
                        ratios.value(FinnhubMarketData::getMarketCap)))
                .peRatio(first(ratios.value(FinnhubMarketData::getPeRatio),
                        profile.value(FmpStockProfile::getPeRatio)))
                .eps(first(ratios.value(FinnhubMarketData::getEps), profile.value(FmpStockProfile::getEps)))
                .beta(first(ratios.value(FinnhubMarketData::getBeta), profile.value(FmpStockProfile::getBeta)))
                .week52High(ratios.value(FinnhubMarketData::getWeek52High))
                .week52Low(ratios.value(FinnhubMarketData::getWeek52Low))
                .companyName(first(profile.value(FmpStockProfile::getCompanyName),
                        ratios.value(FinnhubMarketData::getCompanyName)))
                .sector(profile.value(FmpStockProfile::getSector))
                .industry(first(profile.value(FmpStockProfile::getIndustry),
                        ratios.value(FinnhubMarketData::getIndustry)))
                .exchange(first(profile.value(FmpStockProfile::getExchange),
                        ratios.value(FinnhubMarketData::getExchange)))
                .country(profile.value(FmpStockProfile::getCountry))
                .website(first(profile.value(FmpStockProfile::getWebsite),
                        ratios.value(FinnhubMarketData::getWebsite)))
                .description(profile.value(FmpStockProfile::getDescription))
                .etf(profile.value(FmpStockProfile::getEtf))
                .company(profile.value(row -> company(row, profile.asOf)))
                .build();
    }

    private UsCompanyProfile company(FmpStockProfile profile, Instant updatedAt) {
        JsonNode raw = rawPayload(profile);
        return UsCompanyProfile.builder()
                .profileId(profile.getId())
                .currency(profile.getCurrency())
                .exchangeShortName(profile.getExchangeShortName())
                .exchangeFullName(raw.path("exchangeFullName").asText(null))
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
                .image(raw.path("image").asText(null))
                .priceRange(profile.getPriceRange())
                .lastDividend(profile.getLastDividend())
                // Rows saved by earlier versions have the average volume only in the payload.
                .averageVolume(profile.getAverageVolume() != null ? profile.getAverageVolume()
                        : raw.hasNonNull("averageVolume") ? raw.path("averageVolume").asLong() : null)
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
        } catch (JsonProcessingException exception) {
            log.warn("Saved FMP payload for {} is not readable", profile.getSymbol());
            return objectMapper.createObjectNode();
        }
    }

    private static <T> MarketValue<T> first(MarketValue<T> preferred, MarketValue<T> fallback) {
        return preferred != null ? preferred : fallback;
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
