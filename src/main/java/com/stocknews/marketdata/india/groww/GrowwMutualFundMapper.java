package com.stocknews.marketdata.india.groww;

import com.stocknews.mutualfund.MutualFundDetail;
import com.stocknews.mutualfund.MutualFundListPage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.stocknews.mutualfund.MutualFundDetail.Amc;
import com.stocknews.mutualfund.MutualFundDetail.Category;
import com.stocknews.mutualfund.MutualFundDetail.Holding;
import com.stocknews.mutualfund.MutualFundDetail.Manager;
import com.stocknews.mutualfund.MutualFundDetail.Returns;
import com.stocknews.mutualfund.MutualFundListPage.Listing;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Turns Groww's mutual fund JSON into provider-neutral records. The field names were read from real answers (see the
 * fixtures under src/test/resources/groww); Groww documents none of them, so every value is optional.
 */
public final class GrowwMutualFundMapper {
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d-MMM-yyyy", Locale.ENGLISH);
    /** The expense history is about 220 KB of a 270 KB answer and is not used, so it is not kept. */
    private static final String UNUSED_HISTORY = "historic_fund_expense";

    private GrowwMutualFundMapper() {
    }

    public static MutualFundListPage toListPage(JsonNode body) {
        List<Listing> funds = new ArrayList<>();
        for (JsonNode row : body.path("content")) {
            String schemeCode = text(row, "scheme_code");
            String slug = text(row, "search_id");
            if (schemeCode == null || slug == null) {
                continue;
            }
            funds.add(new Listing(schemeCode, slug, firstText(row, "scheme_name", "direct_scheme_name"),
                    text(row, "fund_name"), text(row, "amc"), text(row, "fund_house"), text(row, "category"),
                    text(row, "sub_category"), text(row, "plan_type"), text(row, "scheme_type"), decimal(row, "aum"),
                    decimal(row, "return1d"), decimal(row, "return1y"), decimal(row, "return3y"), text(row, "risk"),
                    integer(row, "risk_rating"), integer(row, "groww_rating"), decimal(row, "min_investment_amount"),
                    decimal(row, "min_sip_investment"), text(row, "logo_url"), date(text(row, "launch_date")),
                    isTrue(row.path("available_for_investment"))));
        }
        return new MutualFundListPage(count(body, "total_results"), funds);
    }

    /** Empty for an answer without a scheme code: Groww's way of saying it knows no such plan. */
    public static Optional<MutualFundDetail> toDetail(JsonNode body) {
        String schemeCode = text(body, "scheme_code");
        if (schemeCode == null) {
            return Optional.empty();
        }
        JsonNode returns = body.path("return_stats").path(0);
        return Optional.of(new MutualFundDetail(schemeCode, firstText(body, "direct_scheme_code", "scheme_code"),
                text(body, "search_id"), text(body, "regular_search_id"), text(body, "scheme_name"),
                text(body, "fund_name"), text(body, "plan_type"), text(body, "scheme_type"), text(body, "isin"),
                toAmc(body), toCategory(body), decimal(body, "nav"), date(text(body, "nav_date")),
                decimal(body, "aum"), decimal(body, "expense_ratio"), decimal(body, "base_expense_ratio"),
                decimal(body, "portfolio_turnover"), text(body, "benchmark"), text(body, "benchmark_name"),
                text(returns, "risk"), integer(body, "groww_rating"), date(text(body, "launch_date")),
                text(body, "exit_load"), decimal(body, "min_investment_amount"), decimal(body, "min_sip_investment"),
                lockIn(body.path("lock_in")), text(body, "description"), text(body, "fund_manager"),
                text(body, "logo_url"), isTrue(body.path("available_for_investment")),
                isTrue(body.path("closed_scheme")), toReturns(returns), toManagers(body.path("fund_manager_details")),
                toHoldings(body.path("holdings")), withoutHistory(body)));
    }

    private static Amc toAmc(JsonNode body) {
        JsonNode info = body.path("amc_info");
        return new Amc(optionalText(info, "amc").orElseGet(() -> text(body, "amc")),
                optionalText(info, "name").orElseGet(() -> text(body, "fund_house")), decimal(info, "aum"),
                integer(info, "rank"), date(text(info, "launch_date")), text(info, "vro_website"),
                text(info, "description"));
    }

    private static Category toCategory(JsonNode body) {
        JsonNode info = body.path("category_info");
        return new Category(text(body, "category"), text(body, "sub_category"), text(info, "category_helper_text"),
                text(info, "description"), text(info, "tax_impact"));
    }

    private static Returns toReturns(JsonNode node) {
        return new Returns(decimal(node, "return1d"), decimal(node, "return1w"), decimal(node, "return1m"),
                decimal(node, "return3m"), decimal(node, "return6m"), decimal(node, "return1y"),
                decimal(node, "return3y"), decimal(node, "return5y"), decimal(node, "return10y"),
                decimal(node, "return_since_created"), decimal(node, "cat_return1y"), decimal(node, "cat_return3y"),
                decimal(node, "cat_return5y"), decimal(node, "sharpe_ratio"), decimal(node, "sortino_ratio"),
                decimal(node, "alpha"), decimal(node, "beta"), decimal(node, "standard_deviation"),
                integer(node, "rank1yr"), integer(node, "rank3yr"), integer(node, "rank5yr"),
                integer(node, "rank_count1yr"), integer(node, "rank_count3yr"), integer(node, "rank_count5yr"));
    }

    private static List<Manager> toManagers(JsonNode rows) {
        List<Manager> managers = new ArrayList<>();
        for (JsonNode row : rows) {
            String name = text(row, "person_name");
            if (name != null) {
                managers.add(new Manager(name, text(row, "education"), text(row, "experience"),
                        date(text(row, "date_from"))));
            }
        }
        return managers;
    }

    private static List<Holding> toHoldings(JsonNode rows) {
        List<Holding> holdings = new ArrayList<>();
        for (JsonNode row : rows) {
            String company = text(row, "company_name");
            if (company != null) {
                holdings.add(new Holding(company, text(row, "sector_name"), text(row, "instrument_name"),
                        text(row, "nature_name"), text(row, "rating"), decimal(row, "market_value"),
                        decimal(row, "corpus_per"), date(text(row, "portfolio_date"))));
            }
        }
        return holdings;
    }

    /** "3 years", "1 year 6 months" or null without a lock-in. */
    /** The page id an answer names (search_id), such as the target of a 308; null when missing. */
    static String searchId(JsonNode body) {
        return text(body, "search_id");
    }

    static String lockIn(JsonNode node) {
        List<String> parts = new ArrayList<>();
        for (String unit : List.of("years", "months", "days")) {
            Integer value = integer(node, unit);
            if (value != null && value > 0) {
                parts.add(value + " " + (value == 1 ? unit.substring(0, unit.length() - 1) : unit));
            }
        }
        return parts.isEmpty() ? null : String.join(" ", parts);
    }

    private static String withoutHistory(JsonNode body) {
        JsonNode copy = body.deepCopy();
        if (copy instanceof ObjectNode object) {
            object.remove(UNUSED_HISTORY);
        }
        return copy.toString();
    }

    /**
     * Groww writes days as "11-Dec-2026", "2025-07-03" or an instant such as "2026-11-29T18:30:00.000Z" (midnight in
     * India), so instants are read as Indian dates.
     */
    static LocalDate date(String text) {
        if (text == null) {
            return null;
        }
        try {
            if (text.contains("T")) {
                return Instant.parse(text).atZone(INDIA).toLocalDate();
            }
            return Character.isDigit(text.charAt(2)) || text.charAt(4) == '-'
                    ? LocalDate.parse(text) : LocalDate.parse(text, DAY_MONTH_YEAR);
        } catch (DateTimeParseException | StringIndexOutOfBoundsException exception) {
            return null;
        }
    }

    private static int count(JsonNode node, String field) {
        return node.path(field).asInt(0);
    }

    /** null for a missing value and for Groww's "None", "null" and blank texts. */
    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull() || value.isContainerNode()) {
            return null;
        }
        String text = value.asText().trim();
        return text.isEmpty() || text.equals("None") || text.equals("null") ? null : text;
    }

    private static String firstText(JsonNode node, String first, String second) {
        String text = text(node, first);
        return text != null ? text : text(node, second);
    }

    private static Optional<String> optionalText(JsonNode node, String field) {
        return Optional.ofNullable(text(node, field));
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isNumber()) {
            return value.decimalValue();
        }
        String text = text(node, field);
        if (text == null) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static Integer integer(JsonNode node, String field) {
        BigDecimal value = decimal(node, field);
        return value == null ? null : value.intValue();
    }

    /** Groww writes true, 1 or "true". */
    private static boolean isTrue(JsonNode value) {
        return value.asBoolean(false) || value.asInt(0) == 1;
    }
}
