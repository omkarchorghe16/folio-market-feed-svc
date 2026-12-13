package com.stocknews.mutualfund;

import com.stocknews.model.MfAmc;
import com.stocknews.model.MfCategory;
import com.stocknews.model.MfFund;
import com.stocknews.model.MfFundManagement;
import com.stocknews.model.MfFundManager;
import com.stocknews.model.MfFundPlan;
import com.stocknews.model.MfFundRaw;
import com.stocknews.model.MfFundReturn;
import com.stocknews.model.MfHolding;
import com.stocknews.mutualfund.MutualFundDetail.Holding;
import com.stocknews.mutualfund.MutualFundDetail.Manager;
import com.stocknews.mutualfund.MutualFundListPage.Listing;
import com.stocknews.repository.MfAmcRepository;
import com.stocknews.repository.MfCategoryRepository;
import com.stocknews.repository.MfFundManagementRepository;
import com.stocknews.repository.MfFundManagerRepository;
import com.stocknews.repository.MfFundPlanRepository;
import com.stocknews.repository.MfFundRawRepository;
import com.stocknews.repository.MfFundRepository;
import com.stocknews.repository.MfFundReturnRepository;
import com.stocknews.repository.MfHoldingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Writes what the provider gives into the mf_* tables. Each method is one transaction, so a failure leaves earlier
 * funds saved and the sync can go on with the next one.
 */
@Component
@RequiredArgsConstructor
public class MutualFundStore {
    private static final int MAX_TEXT = 1000;

    private final MfAmcRepository amcRepository;
    private final MfCategoryRepository categoryRepository;
    private final MfFundRepository fundRepository;
    private final MfFundReturnRepository returnRepository;
    private final MfFundPlanRepository planRepository;
    private final MfFundManagerRepository managerRepository;
    private final MfFundManagementRepository managementRepository;
    private final MfHoldingRepository holdingRepository;
    private final MfFundRawRepository rawRepository;

    /** Saves the funds of one list page and returns their scheme codes. */
    @Transactional
    public List<String> saveListing(List<Listing> listings, Instant now) {
        for (Listing listing : listings) {
            MfFund fund = fundRepository.findBySchemeCode(listing.schemeCode()).orElseGet(MfFund::new);
            fund.setSchemeCode(listing.schemeCode());
            fund.setSlug(listing.slug());
            fund.setSchemeName(firstNonBlank(listing.schemeName(), listing.fundName(), listing.slug()));
            fund.setFundName(listing.fundName());
            fund.setAmc(amc(listing.amcCode(), listing.amcName(), now));
            fund.setCategory(category(listing.group(), listing.category(), now));
            fund.setPlanType(listing.planType());
            fund.setSchemeType(listing.schemeType());
            fund.setAumCrore(listing.aumCrore());
            fund.setRisk(listing.risk());
            fund.setRiskRating(listing.riskRating());
            fund.setRating(listing.rating());
            fund.setMinLumpsum(listing.minLumpsum());
            fund.setMinSip(listing.minSip());
            fund.setLogoUrl(listing.logoUrl());
            fund.setLaunchDate(listing.launchDate() != null ? listing.launchDate() : fund.getLaunchDate());
            fund.setAvailableForInvestment(listing.availableForInvestment());
            fund.setListed(true);
            fund.setListSyncedAt(now);
            MfFund saved = fundRepository.save(fund);
            MfFundReturn returns = returnRepository.findById(saved.getId()).orElseGet(() -> newReturns(saved.getId()));
            returns.setReturn1d(listing.return1d());
            returns.setReturn1y(listing.return1y());
            returns.setReturn3y(listing.return3y());
            returns.setUpdatedAt(now);
            returnRepository.save(returns);
        }
        return listings.stream().map(Listing::schemeCode).toList();
    }

    /** Marks the funds the provider no longer lists, after a complete list pass. */
    @Transactional
    public int markUnlisted(Set<String> listedSchemeCodes) {
        int count = 0;
        for (MfFund fund : fundRepository.findByListedTrue()) {
            if (!listedSchemeCodes.contains(fund.getSchemeCode())) {
                fund.setListed(false);
                count++;
            }
        }
        return count;
    }

    @Transactional(readOnly = true)
    public Optional<MfFund> findFund(Integer fundId) {
        return fundRepository.findById(fundId);
    }

    /** Saves the full details of a fund's Direct plan: the fund, its returns, managers, holdings and raw answer. */
    @Transactional
    public void saveDirectDetail(Integer fundId, MutualFundDetail detail, String source, Instant now) {
        MfFund fund = fundRepository.findById(fundId).orElseThrow();
        fund.setSlug(detail.slug() != null ? detail.slug() : fund.getSlug());
        fund.setRegularSlug(detail.regularSlug());
        fund.setSchemeName(firstNonBlank(detail.schemeName(), fund.getSchemeName()));
        fund.setFundName(firstNonBlank(detail.fundName(), fund.getFundName()));
        fund.setAmc(amc(detail.amc(), now));
        fund.setCategory(category(detail.category(), now));
        fund.setPlanType(detail.planType());
        fund.setSchemeType(detail.schemeType());
        fund.setIsin(detail.isin());
        fund.setNav(detail.nav());
        fund.setNavDate(detail.navDate());
        fund.setAumCrore(detail.aumCrore() != null ? detail.aumCrore() : fund.getAumCrore());
        fund.setExpenseRatio(detail.expenseRatio());
        fund.setBaseExpenseRatio(detail.baseExpenseRatio());
        fund.setPortfolioTurnover(detail.portfolioTurnover());
        fund.setBenchmark(truncate(detail.benchmark(), 200));
        fund.setBenchmarkName(truncate(detail.benchmarkName(), 250));
        fund.setRisk(detail.risk() != null ? detail.risk() : fund.getRisk());
        fund.setRating(detail.rating() != null ? detail.rating() : fund.getRating());
        fund.setLaunchDate(detail.launchDate() != null ? detail.launchDate() : fund.getLaunchDate());
        fund.setExitLoad(truncate(detail.exitLoad(), MAX_TEXT));
        fund.setMinLumpsum(detail.minLumpsum() != null ? detail.minLumpsum() : fund.getMinLumpsum());
        fund.setMinSip(detail.minSip() != null ? detail.minSip() : fund.getMinSip());
        fund.setLockIn(detail.lockIn());
        fund.setDescription(detail.description());
        fund.setFundManagerNames(truncate(detail.fundManagerNames(), 500));
        fund.setLogoUrl(detail.logoUrl() != null ? detail.logoUrl() : fund.getLogoUrl());
        fund.setAvailableForInvestment(detail.availableForInvestment());
        fund.setClosed(detail.closed());
        fund.setDetailSyncedAt(now);
        fundRepository.save(fund);

        saveReturns(fundId, detail.returns(), now);
        saveManagers(fundId, detail.managers());
        saveHoldings(fundId, detail.holdings());
        savePlan(fundId, detail, now);
        saveRaw(detail, source, now);
    }

    /** Saves another plan (Regular) of a fund. */
    @Transactional
    public void savePlanDetail(Integer fundId, MutualFundDetail detail, String source, Instant now) {
        savePlan(fundId, detail, now);
        saveRaw(detail, source, now);
    }

    private void saveReturns(Integer fundId, MutualFundDetail.Returns source, Instant now) {
        MfFundReturn returns = returnRepository.findById(fundId).orElseGet(() -> newReturns(fundId));
        returns.setReturn1d(source.return1d());
        returns.setReturn1w(source.return1w());
        returns.setReturn1m(source.return1m());
        returns.setReturn3m(source.return3m());
        returns.setReturn6m(source.return6m());
        returns.setReturn1y(source.return1y());
        returns.setReturn3y(source.return3y());
        returns.setReturn5y(source.return5y());
        returns.setReturn10y(source.return10y());
        returns.setSinceLaunch(source.sinceLaunch());
        returns.setCategoryReturn1y(source.categoryReturn1y());
        returns.setCategoryReturn3y(source.categoryReturn3y());
        returns.setCategoryReturn5y(source.categoryReturn5y());
        returns.setSharpeRatio(source.sharpeRatio());
        returns.setSortinoRatio(source.sortinoRatio());
        returns.setAlpha(source.alpha());
        returns.setBeta(source.beta());
        returns.setStandardDeviation(source.standardDeviation());
        returns.setRank1y(source.rank1y());
        returns.setRank3y(source.rank3y());
        returns.setRank5y(source.rank5y());
        returns.setRankCount1y(source.rankCount1y());
        returns.setRankCount3y(source.rankCount3y());
        returns.setRankCount5y(source.rankCount5y());
        returns.setUpdatedAt(now);
        returnRepository.save(returns);
    }

    private void saveManagers(Integer fundId, List<Manager> managers) {
        managementRepository.deleteByFundId(fundId);
        Set<Integer> linked = new HashSet<>();
        for (Manager source : managers) {
            String name = truncate(source.name(), 150);
            MfFundManager manager = managerRepository.findByName(name).orElseGet(MfFundManager::new);
            manager.setName(name);
            manager.setEducation(truncate(source.education(), MAX_TEXT));
            manager.setExperience(source.experience());
            MfFundManager saved = managerRepository.save(manager);
            if (linked.add(saved.getId())) {
                MfFundManagement link = new MfFundManagement();
                link.setFundId(fundId);
                link.setManager(saved);
                link.setManagingSince(source.since());
                managementRepository.save(link);
            }
        }
    }

    private void saveHoldings(Integer fundId, List<Holding> holdings) {
        holdingRepository.deleteByFundId(fundId);
        holdingRepository.saveAll(holdings.stream().map(source -> {
            MfHolding holding = new MfHolding();
            holding.setFundId(fundId);
            holding.setCompanyName(truncate(source.companyName(), 250));
            holding.setSectorName(truncate(source.sectorName(), 120));
            holding.setInstrumentName(truncate(source.instrumentName(), 120));
            holding.setNatureName(truncate(source.natureName(), 60));
            holding.setRating(truncate(source.rating(), 60));
            holding.setMarketValueCrore(source.marketValueCrore());
            holding.setWeightPercent(source.weightPercent());
            holding.setPortfolioDate(source.portfolioDate());
            return holding;
        }).toList());
    }

    private void savePlan(Integer fundId, MutualFundDetail detail, Instant now) {
        MfFundPlan plan = planRepository.findBySchemeCode(detail.schemeCode()).orElseGet(MfFundPlan::new);
        plan.setFundId(fundId);
        plan.setSchemeCode(detail.schemeCode());
        plan.setSlug(detail.slug());
        plan.setPlanType(detail.planType());
        plan.setSchemeType(detail.schemeType());
        plan.setIsin(detail.isin());
        plan.setNav(detail.nav());
        plan.setNavDate(detail.navDate());
        plan.setExpenseRatio(detail.expenseRatio());
        plan.setReturn1y(detail.returns().return1y());
        plan.setReturn3y(detail.returns().return3y());
        plan.setReturn5y(detail.returns().return5y());
        plan.setSinceLaunch(detail.returns().sinceLaunch());
        plan.setAvailableForInvestment(detail.availableForInvestment());
        plan.setSyncedAt(now);
        planRepository.save(plan);
    }

    private void saveRaw(MutualFundDetail detail, String source, Instant now) {
        MfFundRaw raw = rawRepository.findById(detail.schemeCode()).orElseGet(MfFundRaw::new);
        raw.setSchemeCode(detail.schemeCode());
        raw.setSource(source);
        raw.setRawJson(detail.rawJson());
        raw.setFetchedAt(now);
        rawRepository.save(raw);
    }

    private MfAmc amc(MutualFundDetail.Amc source, Instant now) {
        MfAmc amc = amc(source.code(), source.name(), now);
        amc.setAumCrore(source.aumCrore() != null ? source.aumCrore() : amc.getAumCrore());
        amc.setRank(source.rank() != null ? source.rank() : amc.getRank());
        amc.setLaunchDate(source.launchDate() != null ? source.launchDate() : amc.getLaunchDate());
        amc.setWebsite(source.website() != null ? truncate(source.website(), 300) : amc.getWebsite());
        amc.setDescription(source.description() != null ? source.description() : amc.getDescription());
        return amcRepository.save(amc);
    }

    /** Found by code; a fund without a code is put under its fund house's name. */
    private MfAmc amc(String code, String name, Instant now) {
        String key = truncate(firstNonBlank(code, name, "Unknown"), 60);
        MfAmc amc = amcRepository.findByCode(key).orElseGet(MfAmc::new);
        amc.setCode(key);
        amc.setName(truncate(firstNonBlank(name, amc.getName(), key), 150));
        amc.setUpdatedAt(now);
        return amcRepository.save(amc);
    }

    private MfCategory category(MutualFundDetail.Category source, Instant now) {
        MfCategory category = category(source.group(), source.name(), now);
        category.setHelperText(source.helperText() != null ? truncate(source.helperText(), 500) : category.getHelperText());
        category.setDescription(source.description() != null ? source.description() : category.getDescription());
        category.setTaxImpact(source.taxImpact() != null ? source.taxImpact() : category.getTaxImpact());
        return categoryRepository.save(category);
    }

    private MfCategory category(String group, String name, Instant now) {
        String key = CategoryKeys.keyOf(group, name);
        MfCategory category = categoryRepository.findByCategoryKey(key).orElseGet(MfCategory::new);
        category.setCategoryKey(key);
        category.setGroupName(truncate(CategoryKeys.groupOf(group), 40));
        category.setName(truncate(CategoryKeys.nameOf(group, name), 80));
        category.setUpdatedAt(now);
        return categoryRepository.save(category);
    }

    private static MfFundReturn newReturns(Integer fundId) {
        MfFundReturn returns = new MfFundReturn();
        returns.setFundId(fundId);
        return returns;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static String truncate(String text, int length) {
        return text == null || text.length() <= length ? text : text.substring(0, length);
    }
}
