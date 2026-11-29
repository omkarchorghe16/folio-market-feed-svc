package com.stocknews.india.market;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.dto.IndiaCompanyProfile;
import com.stocknews.model.TapetideStockDataset;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Reads the fields the app shows from a saved Tapetide company profile. Tapetide reports money in ₹ crore. */
@Component
@RequiredArgsConstructor
@Slf4j
public class TapetideProfileReader {
    private static final BigDecimal RUPEES_PER_CRORE = BigDecimal.valueOf(10_000_000);

    private final ObjectMapper objectMapper;

    /** The profile's values; {@code priceTime} is null when the profile has no price. */
    public record TapetideProfile(BigDecimal price, BigDecimal change, BigDecimal changePercentage, BigDecimal open,
                                  BigDecimal dayHigh, BigDecimal dayLow, BigDecimal previousClose,
                                  BigDecimal volume, Instant priceTime, Instant savedAt, BigDecimal peRatio,
                                  BigDecimal priceToBook, BigDecimal roe, BigDecimal roa, BigDecimal roce,
                                  String companyName, String sector, String industry, String description,
                                  String assetType, IndiaCompanyProfile company) {
    }

    /** Empty when the saved payload cannot be read or has no data. */
    public Optional<TapetideProfile> read(TapetideStockDataset saved) {
        JsonNode payload;
        try {
            payload = objectMapper.readTree(saved.getPayload());
        } catch (JsonProcessingException exception) {
            log.warn("Saved Tapetide profile for {} is not readable", saved.getSymbol());
            return Optional.empty();
        }
        JsonNode data = payload.path("data");
        if (!data.isObject() || data.isEmpty()) {
            return Optional.empty();
        }
        JsonNode company = data.path("company");
        JsonNode fundamentals = data.path("fundamentals");
        JsonNode priceMetrics = data.path("price_metrics");
        JsonNode quote = data.path("quote");
        JsonNode peers = payload.path("peers").path("data");
        JsonNode self = ownPeerRow(peers.path("rows"), saved.getSymbol());

        Instant savedAt = saved.getUpdatedDate() == null ? null
                : saved.getUpdatedDate().atZone(ZoneId.systemDefault()).toInstant();
        BigDecimal price = number(quote.path("price"), priceMetrics.path("price"));
        Instant priceTime = price == null ? null : firstTime(savedAt,
                quote.path("updated_at"), priceMetrics.path("as_of"));
        String stockType = text(company.path("stock_type"));

        return Optional.of(new TapetideProfile(
                price,
                number(quote.path("change")),
                number(quote.path("change_pct")),
                number(quote.path("open")),
                number(quote.path("high")),
                number(quote.path("low")),
                number(quote.path("prev_close")),
                number(quote.path("volume"), fundamentals.path("volume")),
                priceTime,
                savedAt,
                number(fundamentals.path("stock_pe"), priceMetrics.path("pe_ttm")),
                number(fundamentals.path("price_to_book"), priceMetrics.path("pb")),
                number(fundamentals.path("roe")),
                number(self.path("roa")),
                number(fundamentals.path("roce")),
                text(company.path("name"), company.path("display_name")),
                text(company.path("sector")),
                text(company.path("industry")),
                text(company.path("about")),
                stockType == null ? null
                        : stockType.substring(0, 1).toUpperCase() + stockType.substring(1).toLowerCase(),
                company(payload, self)));
    }

    private IndiaCompanyProfile company(JsonNode payload, JsonNode self) {
        JsonNode data = payload.path("data");
        JsonNode company = data.path("company");
        JsonNode fundamentals = data.path("fundamentals");
        JsonNode priceMetrics = data.path("price_metrics");
        JsonNode quarterly = data.path("quarterly_growth");
        JsonNode growth = data.path("growth_metrics");
        JsonNode unified = data.path("unified_growth_rates");
        JsonNode ratings = payload.path("ratings").path("data");
        String chiefExecutive = text(company.path("ceo"));

        return IndiaCompanyProfile.builder()
                .exchange(text(company.path("exchange")))
                .isin(text(company.path("isin")))
                .website(text(company.path("website")))
                .ceo(chiefExecutive == null ? null : chiefExecutive.replaceAll("\\s+", " "))
                .fullTimeEmployees(number(company.path("employees")))
                .ipoDate(text(company.path("listing_date")))
                .activelyTrading(flag(company.path("is_active")))
                .updatedAt(text(data.path("quote").path("updated_at"), priceMetrics.path("as_of"),
                        company.path("updated_at")))
                .marketCap(rupees(number(fundamentals.path("market_cap"), priceMetrics.path("market_cap"))))
                .eps(number(fundamentals.path("eps"), priceMetrics.path("eps_ttm")))
                .dividendYield(number(fundamentals.path("dividend_yield")))
                .debtToEquity(number(fundamentals.path("debt_to_equity")))
                .revenueGrowth(number(fundamentals.path("revenue_growth_1y"),
                        unified.path("revenue_growth").path("1Y")))
                .earningsGrowth(number(unified.path("net_income_growth").path("1Y")))
                .week52High(number(fundamentals.path("high_52w"), priceMetrics.path("high_52w")))
                .week52Low(number(fundamentals.path("low_52w"), priceMetrics.path("low_52w")))
                .rsi14(number(fundamentals.path("day_rsi14")))
                .nseSymbol(text(company.path("nse_symbol"), company.path("symbol")))
                .bseCode(text(company.path("bse_code")))
                .basicIndustry(text(company.path("basic_industry")))
                .macroSector(text(company.path("macro_sector")))
                .marketCapCategory(text(fundamentals.path("company_classification")))
                .fnoListed(flag(company.path("is_fno")))
                .faceValue(number(company.path("face_value")))
                .bookValue(number(fundamentals.path("book_value"), priceMetrics.path("book_value")))
                .sharesOutstanding(number(priceMetrics.path("shares_outstanding")))
                .promoterHolding(number(self.path("promoter_holding")))
                .salesTtm(rupees(number(self.path("sales_ttm"))))
                .netProfitTtm(rupees(number(self.path("net_profit_ttm"))))
                .peerMedianPE(number(payload.path("peers").path("data").path("median").path("pe")))
                .latestQuarter(text(quarterly.path("latest_quarter")))
                .salesGrowthQoQ(number(quarterly.path("sales_qoq")))
                .salesGrowthYoY(number(quarterly.path("sales_yoy")))
                .profitGrowthQoQ(number(quarterly.path("net_profit_qoq")))
                .profitGrowthYoY(number(quarterly.path("net_profit_yoy"),
                        fundamentals.path("yoy_quarterly_profit_growth")))
                .salesCagr3y(number(growth.path("Compounded Sales Growth").path("3 Years")))
                .salesCagr5y(number(growth.path("Compounded Sales Growth").path("5 Years")))
                .profitCagr3y(number(growth.path("Compounded Profit Growth").path("3 Years")))
                .profitCagr5y(number(growth.path("Compounded Profit Growth").path("5 Years")))
                .roe3y(number(growth.path("Return on Equity").path("3 Years")))
                .priceCagr1y(number(growth.path("Stock Price CAGR").path("1 Year")))
                .priceCagr3y(number(growth.path("Stock Price CAGR").path("3 Years")))
                .priceCagr5y(number(growth.path("Stock Price CAGR").path("5 Years")))
                .analystRatings(ratingsSummary(ratings))
                .analystBuyPercent(number(ratings.path("percent_buy")))
                .analystCount(number(ratings.path("total_ratings")))
                .pros(joined(company.path("pros")))
                .cons(joined(company.path("cons")))
                .build();
    }

    private static JsonNode ownPeerRow(JsonNode rows, String symbol) {
        for (JsonNode row : rows) {
            if (row.path("is_self").asBoolean(false)) {
                return row;
            }
        }
        for (JsonNode row : rows) {
            if (symbol.equalsIgnoreCase(row.path("symbol").asText())) {
                return row;
            }
        }
        return rows.path(-1);
    }

    private static String ratingsSummary(JsonNode ratings) {
        if (ratings.path("total_ratings").asInt(0) == 0) {
            return null;
        }
        return "%d Buy / %d Hold / %d Sell".formatted(ratings.path("buy").asInt(0), ratings.path("hold").asInt(0),
                ratings.path("sell").asInt(0));
    }

    private static String joined(JsonNode list) {
        List<String> entries = new ArrayList<>();
        list.forEach(entry -> entries.add(entry.asText()));
        return entries.isEmpty() ? null : String.join(" • ", entries);
    }

    /** The first node that is a number, or text holding one (a trailing % is ignored). */
    private static BigDecimal number(JsonNode... candidates) {
        for (JsonNode node : candidates) {
            if (node.isNumber()) {
                return node.decimalValue();
            }
            if (node.isTextual()) {
                try {
                    return new BigDecimal(node.asText().replace("%", "").trim());
                } catch (NumberFormatException exception) {
                    // Text such as "-" means Tapetide has no figure; try the next field.
                }
            }
        }
        return null;
    }

    private static String text(JsonNode... candidates) {
        for (JsonNode node : candidates) {
            if (node.isTextual() && !node.asText().isBlank()) {
                return node.asText();
            }
        }
        return null;
    }

    private static Boolean flag(JsonNode node) {
        return node.isBoolean() ? node.asBoolean() : null;
    }

    private static BigDecimal rupees(BigDecimal crore) {
        return crore == null ? null : crore.multiply(RUPEES_PER_CRORE);
    }

    private static Instant firstTime(Instant fallback, JsonNode... candidates) {
        for (JsonNode node : candidates) {
            Instant time = parseTime(node.asText(""));
            if (time != null) {
                return time;
            }
        }
        return fallback;
    }

    /** An ISO date-time with or without an offset; null when it is neither. */
    static Instant parseTime(String value) {
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException notOffset) {
            try {
                return LocalDateTime.parse(value).atZone(ZoneId.systemDefault()).toInstant();
            } catch (DateTimeParseException notLocal) {
                return null;
            }
        }
    }
}
