package com.stocknews.mutualfund;

import com.stocknews.dto.MutualFundCatalogDtos.AmcInfo;
import com.stocknews.dto.MutualFundCatalogDtos.AmcRow;
import com.stocknews.dto.MutualFundCatalogDtos.CategoryInfo;
import com.stocknews.dto.MutualFundCatalogDtos.CategoryRow;
import com.stocknews.dto.MutualFundCatalogDtos.FundDetail;
import com.stocknews.dto.MutualFundCatalogDtos.FundPage;
import com.stocknews.dto.MutualFundCatalogDtos.FundRow;
import com.stocknews.dto.MutualFundCatalogDtos.Group;
import com.stocknews.dto.MutualFundCatalogDtos.GroupsResponse;
import com.stocknews.dto.MutualFundCatalogDtos.Holding;
import com.stocknews.dto.MutualFundCatalogDtos.Manager;
import com.stocknews.dto.MutualFundCatalogDtos.Plan;
import com.stocknews.dto.MutualFundCatalogDtos.Returns;
import com.stocknews.exception.ResourceNotFoundException;
import com.stocknews.model.MfAmc;
import com.stocknews.model.MfCategory;
import com.stocknews.model.MfFund;
import com.stocknews.model.MfFundReturn;
import com.stocknews.model.MfHolding;
import com.stocknews.repository.MfAmcRepository;
import com.stocknews.repository.MfFundManagementRepository;
import com.stocknews.repository.MfFundPlanRepository;
import com.stocknews.repository.MfFundRepository;
import com.stocknews.repository.MfFundReturnRepository;
import com.stocknews.repository.MfHoldingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reads the mutual fund catalog for the app. The list of every fund (a few thousand rows) is kept in memory and built
 * again after each sync; a fund's details are read from the tables each time.
 */
@Service
@RequiredArgsConstructor
public class MutualFundCatalogService {
    /** Groups in this order; any other group follows, A to Z. */
    private static final List<String> GROUP_ORDER = List.of("Equity", "Debt", "Hybrid", "Commodities", "Other");

    /** What a fund list can be sorted by. */
    public enum SortKey { AUM, RETURN_1Y, RETURN_3Y, RETURN_5Y, EXPENSE_RATIO, NAME }

    private record Snapshot(List<FundRow> rows, List<MfCategory> categories, List<MfAmc> amcs) {
    }

    private final MfFundRepository fundRepository;
    private final MfFundReturnRepository returnRepository;
    private final MfAmcRepository amcRepository;
    private final MfFundPlanRepository planRepository;
    private final MfFundManagementRepository managementRepository;
    private final MfHoldingRepository holdingRepository;
    private volatile Snapshot snapshot;

    public void clearCache() {
        snapshot = null;
    }

    public GroupsResponse getGroups() {
        Snapshot data = snapshot();
        Map<String, List<FundRow>> byCategory = data.rows().stream().collect(Collectors.groupingBy(FundRow::categoryKey));
        Map<String, List<CategoryRow>> byGroup = data.categories().stream()
                .filter(category -> byCategory.containsKey(category.getCategoryKey()))
                .map(category -> {
                    List<FundRow> funds = byCategory.get(category.getCategoryKey());
                    return new CategoryRow(category.getCategoryKey(), category.getGroupName(), category.getName(),
                            category.getHelperText(), funds.size(), sum(funds.stream().map(FundRow::aumCrore).toList()));
                })
                .collect(Collectors.groupingBy(CategoryRow::group));
        List<Group> groups = byGroup.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<String, List<CategoryRow>> entry) -> groupRank(entry.getKey()))
                        .thenComparing(Map.Entry::getKey))
                .map(entry -> new Group(entry.getKey(), entry.getValue().stream().mapToInt(CategoryRow::fundCount).sum(),
                        entry.getValue().stream().sorted(Comparator.comparing(CategoryRow::name)).toList()))
                .toList();
        LocalDate asOf = data.rows().stream().map(FundRow::navDate).filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(null);
        return new GroupsResponse(groups, data.rows().size(), asOf);
    }

    /**
     * Funds of a category (or all), matching a search in the name or fund house and a fund house code, sorted
     * (missing values last) and cut into pages counted from 0. schemeCodes, when not empty, keeps only those funds.
     */
    public FundPage findFunds(String categoryKey, String query, String amcCode, Collection<String> schemeCodes,
            SortKey sort, boolean ascending, int page, int size) {
        Set<String> codes = schemeCodes == null ? Set.of() : Set.copyOf(schemeCodes);
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<FundRow> matching = snapshot().rows().stream()
                .filter(row -> categoryKey == null || categoryKey.equals(row.categoryKey()))
                .filter(row -> amcCode == null || amcCode.equalsIgnoreCase(row.amcCode()))
                .filter(row -> codes.isEmpty() || codes.contains(row.schemeCode()))
                .filter(row -> needle.isEmpty() || contains(row.name(), needle) || contains(row.amcName(), needle))
                .sorted(comparator(sort, ascending))
                .toList();
        int from = Math.min(page * size, matching.size());
        return new FundPage(matching.subList(from, Math.min(from + size, matching.size())), page, size, matching.size());
    }

    /** The largest funds by assets. */
    public List<FundRow> getTopFunds(int limit) {
        return snapshot().rows().stream().sorted(comparator(SortKey.AUM, false)).limit(limit).toList();
    }

    /** Fund houses with at least one fund, the largest first. */
    public List<AmcRow> getAmcs(int limit) {
        Snapshot data = snapshot();
        Map<String, Long> counts = data.rows().stream().collect(Collectors.groupingBy(FundRow::amcCode, Collectors.counting()));
        return data.amcs().stream()
                .filter(amc -> counts.containsKey(amc.getCode()))
                .map(amc -> new AmcRow(amc.getCode(), amc.getName(), amc.getAumCrore(), amc.getRank(),
                        counts.get(amc.getCode()).intValue()))
                .sorted(Comparator.comparing(AmcRow::aumCrore, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(AmcRow::name))
                .limit(limit)
                .toList();
    }

    /** One fund's row for the list, as the cache has it. */
    public FundRow getFundRow(String schemeCode) {
        return snapshot().rows().stream().filter(row -> row.schemeCode().equals(schemeCode)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("No mutual fund with scheme code " + schemeCode));
    }

    @Transactional(readOnly = true)
    public FundDetail getFund(String schemeCode) {
        MfFund fund = fundRepository.findBySchemeCode(schemeCode)
                .orElseThrow(() -> new ResourceNotFoundException("No mutual fund with scheme code " + schemeCode));
        MfFundReturn returns = returnRepository.findById(fund.getId()).orElseGet(MfFundReturn::new);
        List<MfHolding> holdings = holdingRepository.findByFundIdOrderByWeightPercentDesc(fund.getId());
        MfAmc amc = fund.getAmc();
        MfCategory category = fund.getCategory();
        int amcFunds = (int) snapshot().rows().stream().filter(row -> amc.getCode().equals(row.amcCode())).count();
        return new FundDetail(fund.getSchemeCode(), fund.getSlug(), fund.getSchemeName(), fund.getFundName(),
                fund.getIsin(), fund.getPlanType(), fund.getSchemeType(),
                new AmcInfo(amc.getCode(), amc.getName(), amc.getAumCrore(), amc.getRank(), amc.getLaunchDate(),
                        amc.getWebsite(), amc.getDescription(), amcFunds),
                new CategoryInfo(category.getCategoryKey(), category.getGroupName(), category.getName(),
                        category.getHelperText(), category.getDescription(), category.getTaxImpact()),
                fund.getNav(), fund.getNavDate(), fund.getAumCrore(), fund.getExpenseRatio(),
                fund.getPortfolioTurnover(), fund.getBenchmark(), fund.getBenchmarkName(), fund.getRisk(),
                fund.getRiskRating(), fund.getRating(), fund.getLaunchDate(), fund.getExitLoad(), fund.getMinLumpsum(),
                fund.getMinSip(), fund.getLockIn(), fund.getDescription(), fund.isAvailableForInvestment(),
                fund.isClosed(), toReturns(returns),
                managementRepository.findByFundIdOrderByManagingSinceAsc(fund.getId()).stream()
                        .map(link -> new Manager(link.getManager().getName(), link.getManager().getEducation(),
                                link.getManager().getExperience(), link.getManagingSince()))
                        .toList(),
                planRepository.findByFundIdOrderByPlanTypeAsc(fund.getId()).stream()
                        .map(plan -> new Plan(plan.getPlanType(), plan.getSchemeType(), plan.getSchemeCode(),
                                plan.getNav(), plan.getNavDate(), plan.getExpenseRatio(), plan.getReturn1y(),
                                plan.getReturn3y(), plan.getReturn5y(), plan.getSinceLaunch(),
                                plan.isAvailableForInvestment()))
                        .toList(),
                holdings.stream().map(holding -> new Holding(holding.getCompanyName(), holding.getSectorName(),
                        holding.getInstrumentName(), HoldingAllocations.assetClassOf(holding.getNatureName()),
                        holding.getRating(), holding.getWeightPercent(), holding.getMarketValueCrore())).toList(),
                HoldingAllocations.bySector(holdings), HoldingAllocations.byAssetClass(holdings),
                holdings.stream().map(MfHolding::getPortfolioDate).filter(Objects::nonNull)
                        .max(Comparator.naturalOrder()).orElse(null),
                fund.getDetailSyncedAt());
    }

    // ---- Cache ----

    private Snapshot snapshot() {
        Snapshot current = snapshot;
        if (current == null) {
            current = load();
            snapshot = current;
        }
        return current;
    }

    /** Funds come with their fund house and category (one query), so no session is needed afterwards. */
    private Snapshot load() {
        Map<Integer, MfFundReturn> returns = returnRepository.findAll().stream()
                .collect(Collectors.toMap(MfFundReturn::getFundId, Function.identity()));
        List<MfFund> funds = fundRepository.findByListedTrue();
        List<FundRow> rows = funds.stream().map(fund -> toRow(fund, returns.get(fund.getId()))).toList();
        List<MfCategory> categories = funds.stream().map(MfFund::getCategory).distinct().toList();
        return new Snapshot(rows, categories, amcRepository.findAll());
    }

    private static FundRow toRow(MfFund fund, MfFundReturn returns) {
        MfFundReturn values = returns == null ? new MfFundReturn() : returns;
        return new FundRow(fund.getSchemeCode(), fund.getSchemeName(), fund.getFundName(), fund.getAmc().getCode(),
                fund.getAmc().getName(), fund.getCategory().getCategoryKey(), fund.getCategory().getName(),
                fund.getCategory().getGroupName(), fund.getAumCrore(), fund.getExpenseRatio(), values.getReturn1y(),
                values.getReturn3y(), values.getReturn5y(), fund.getRisk(), fund.getRiskRating(), fund.getRating(),
                fund.getNav(), fund.getNavDate(), fund.getLogoUrl());
    }

    private static Returns toReturns(MfFundReturn r) {
        return new Returns(r.getReturn1d(), r.getReturn1w(), r.getReturn1m(), r.getReturn3m(), r.getReturn6m(),
                r.getReturn1y(), r.getReturn3y(), r.getReturn5y(), r.getReturn10y(), r.getSinceLaunch(),
                r.getCategoryReturn1y(), r.getCategoryReturn3y(), r.getCategoryReturn5y(), r.getSharpeRatio(),
                r.getSortinoRatio(), r.getAlpha(), r.getBeta(), r.getStandardDeviation(), r.getRank1y(),
                r.getRank3y(), r.getRank5y(), r.getRankCount1y(), r.getRankCount3y(), r.getRankCount5y());
    }

    static Comparator<FundRow> comparator(SortKey sort, boolean ascending) {
        if (sort == SortKey.NAME) {
            Comparator<FundRow> byName = Comparator.comparing(row -> row.name().toLowerCase(Locale.ROOT));
            return ascending ? byName : byName.reversed();
        }
        Function<FundRow, BigDecimal> value = switch (sort) {
            case RETURN_1Y -> FundRow::return1y;
            case RETURN_3Y -> FundRow::return3y;
            case RETURN_5Y -> FundRow::return5y;
            case EXPENSE_RATIO -> FundRow::expenseRatio;
            default -> FundRow::aumCrore;
        };
        Comparator<BigDecimal> order = ascending ? Comparator.naturalOrder() : Comparator.reverseOrder();
        return Comparator.comparing(value, Comparator.nullsLast(order)).thenComparing(FundRow::name);
    }

    private static int groupRank(String group) {
        int index = GROUP_ORDER.indexOf(group);
        return index < 0 ? GROUP_ORDER.size() : index;
    }

    private static boolean contains(String text, String needle) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(needle);
    }

    private static BigDecimal sum(List<BigDecimal> values) {
        return values.stream().filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
