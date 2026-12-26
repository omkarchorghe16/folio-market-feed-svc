package com.stocknews.marketdata;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.ObjectMapper;
import com.stocknews.marketdata.india.tapetide.TapetideStockDataset;
import com.stocknews.marketdata.india.tapetide.TapetideStockDatasetResponse;
import com.stocknews.marketdata.india.tapetide.TapetideStockQuote;
import com.stocknews.marketdata.india.tapetide.TapetideStockQuoteResponse;
import com.stocknews.marketdata.india.upstox.UpstoxStockCandle;
import com.stocknews.marketdata.india.upstox.UpstoxStockCandleResponse;
import com.stocknews.marketdata.india.upstox.UpstoxStockFundamentals;
import com.stocknews.marketdata.india.upstox.UpstoxStockFundamentalsResponse;
import com.stocknews.marketdata.india.upstox.UpstoxStockQuote;
import com.stocknews.marketdata.india.upstox.UpstoxStockQuoteResponse;
import com.stocknews.marketdata.us.alphavantage.AlphaVantageOverview;
import com.stocknews.marketdata.us.alphavantage.AlphaVantageOverviewResponse;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketData;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataResponse;
import com.stocknews.marketdata.us.finnhub.FinnhubStockProfile;
import com.stocknews.marketdata.us.finnhub.FinnhubStockProfileResponse;
import com.stocknews.marketdata.us.fmp.FmpStockProfile;
import com.stocknews.marketdata.us.fmp.FmpStockProfileResponse;
import com.stocknews.marketdata.us.yahoo.YahooStockProfile;
import com.stocknews.marketdata.us.yahoo.YahooStockProfileResponse;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;

/**
 * The market data controllers answer with a Response record built from the saved row. Their JSON must stay what the web and
 * iOS apps read today, which was the JSON of the entity itself: every field of each entity is filled with a sample value, and
 * the entity and its Response must serialise to the same JSON. A column added to an entity fails here until it is added to
 * the Response on purpose (or this test says it is left out).
 */
class MarketDataResponseContractTest {
    // Built as Spring Boot builds its own: dates as ISO text, the same modules.
    private final ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults()
            .addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class).build();

    private <E, R> void sameJson(Class<E> entityType, Class<R> responseType, Function<E, R> mapping) throws Exception {
        E entity = entityType.getDeclaredConstructor().newInstance();
        int index = 1;
        for (Class<?> type = entityType; type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                field.setAccessible(true);
                field.set(entity, sample(field, index++));
            }
        }
        JsonNode fromEntity = mapper.readTree(mapper.writeValueAsString(entity));
        JsonNode fromResponse = mapper.readTree(mapper.writeValueAsString(mapping.apply(entity)));

        assertThat(fromResponse).as(responseType.getSimpleName() + " against " + entityType.getSimpleName())
                .isEqualTo(fromEntity);
        Set<String> components = Arrays.stream(responseType.getRecordComponents()).map(RecordComponent::getName)
                .collect(Collectors.toSet());
        assertThat(components).as("every field of the response is in the JSON").containsAll(fieldNames(fromResponse));
        assertThat(fromResponse.size()).as("no field is dropped").isGreaterThan(5);
    }

    private static Set<String> fieldNames(JsonNode node) {
        return new java.util.HashSet<>(node.propertyNames());
    }

    /** A value of the field's type that is never null, and valid JSON for the fields written raw. */
    private static Object sample(Field field, int index) {
        Class<?> type = field.getType();
        if (field.isAnnotationPresent(com.fasterxml.jackson.annotation.JsonRawValue.class)) {
            return "{\"n\":" + index + "}";
        }
        if (type == String.class) {
            return "text" + index;
        }
        if (type == BigDecimal.class) {
            return new BigDecimal(index + ".25");
        }
        if (type == Long.class || type == long.class) {
            return (long) index;
        }
        if (type == Integer.class || type == int.class) {
            return index;
        }
        if (type == Double.class || type == double.class) {
            return index + 0.5;
        }
        if (type == Boolean.class || type == boolean.class) {
            return true;
        }
        if (type == LocalDate.class) {
            return LocalDate.of(2026, 12, 1).plusDays(index);
        }
        if (type == LocalDateTime.class) {
            return LocalDateTime.of(2026, 12, 1, 10, 0).plusMinutes(index);
        }
        if (type == OffsetDateTime.class) {
            return OffsetDateTime.of(2026, 12, 1, 10, 0, 0, 0, ZoneOffset.UTC).plusMinutes(index);
        }
        if (type == Instant.class) {
            return Instant.parse("2026-12-01T10:00:00Z").plusSeconds(index);
        }
        throw new IllegalStateException("No sample for " + type + " of " + field.getName());
    }

    @Test
    void tapetide() throws Exception {
        sameJson(TapetideStockQuote.class, TapetideStockQuoteResponse.class, TapetideStockQuoteResponse::from);
        sameJson(TapetideStockDataset.class, TapetideStockDatasetResponse.class, TapetideStockDatasetResponse::from);
    }

    @Test
    void upstox() throws Exception {
        sameJson(UpstoxStockQuote.class, UpstoxStockQuoteResponse.class, UpstoxStockQuoteResponse::from);
        sameJson(UpstoxStockFundamentals.class, UpstoxStockFundamentalsResponse.class, UpstoxStockFundamentalsResponse::from);
        sameJson(UpstoxStockCandle.class, UpstoxStockCandleResponse.class, UpstoxStockCandleResponse::from);
    }

    @Test
    void unitedStates() throws Exception {
        sameJson(FinnhubStockProfile.class, FinnhubStockProfileResponse.class, FinnhubStockProfileResponse::from);
        sameJson(YahooStockProfile.class, YahooStockProfileResponse.class, YahooStockProfileResponse::from);
        sameJson(AlphaVantageOverview.class, AlphaVantageOverviewResponse.class, AlphaVantageOverviewResponse::from);
        sameJson(FinnhubMarketData.class, FinnhubMarketDataResponse.class, FinnhubMarketDataResponse::from);
        sameJson(FmpStockProfile.class, FmpStockProfileResponse.class, FmpStockProfileResponse::from);
    }
}
