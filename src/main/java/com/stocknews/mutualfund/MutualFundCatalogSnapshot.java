package com.stocknews.mutualfund;

import com.stocknews.common.config.CacheConfig;
import com.stocknews.mutualfund.MutualFundCatalogDtos.FundRow;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The list of every listed fund (a few thousand rows) with its categories and fund houses, kept in the
 * {@link CacheConfig#MUTUAL_FUND_CATALOG} cache as plain records, never JPA entities. A sync clears it ({@link #clear()}) and
 * the cache expires it on its own too, so the next read builds it again. A separate bean because a cache annotation only
 * works on a call that crosses a bean boundary.
 */
@Component
@RequiredArgsConstructor
public class MutualFundCatalogSnapshot {

    /** A category that has funds. */
    public record CategoryRef(String key, String group, String name, String helperText) {
    }

    /** A fund house. */
    public record AmcRef(String code, String name, BigDecimal aumCrore, Integer rank) {
    }

    /** Everything the list pages need. */
    public record Data(List<FundRow> rows, List<CategoryRef> categories, List<AmcRef> amcs) {
    }

    private final MfFundRepository fundRepository;
    private final MfFundReturnRepository returnRepository;
    private final MfAmcRepository amcRepository;

    /** Funds come with their fund house and category (one query), so no session is needed afterwards. */
    @Cacheable(CacheConfig.MUTUAL_FUND_CATALOG)
    public Data get() {
        Map<Integer, MfFundReturn> returns = returnRepository.findAll().stream()
                .collect(Collectors.toMap(MfFundReturn::getFundId, Function.identity()));
        List<MfFund> funds = fundRepository.findByListedTrue();
        List<FundRow> rows = funds.stream().map(fund -> toRow(fund, returns.get(fund.getId()))).toList();
        List<CategoryRef> categories = funds.stream().map(MfFund::getCategory).distinct()
                .map(category -> new CategoryRef(category.getCategoryKey(), category.getGroupName(), category.getName(),
                        category.getHelperText()))
                .toList();
        List<AmcRef> amcs = amcRepository.findAll().stream()
                .map(amc -> new AmcRef(amc.getCode(), amc.getName(), amc.getAumCrore(), amc.getRank())).toList();
        return new Data(rows, categories, amcs);
    }

    /** Called after a sync changed the funds. */
    @CacheEvict(value = CacheConfig.MUTUAL_FUND_CATALOG, allEntries = true)
    public void clear() {
    }

    private static FundRow toRow(MfFund fund, MfFundReturn returns) {
        MfFundReturn values = returns == null ? new MfFundReturn() : returns;
        return new FundRow(fund.getSchemeCode(), fund.getSchemeName(), fund.getFundName(), fund.getAmc().getCode(),
                fund.getAmc().getName(), fund.getCategory().getCategoryKey(), fund.getCategory().getName(),
                fund.getCategory().getGroupName(), fund.getAumCrore(), fund.getExpenseRatio(), values.getReturn1y(),
                values.getReturn3y(), values.getReturn5y(), fund.getRisk(), fund.getRiskRating(), fund.getRating(),
                fund.getNav(), fund.getNavDate(), fund.getLogoUrl());
    }
}
