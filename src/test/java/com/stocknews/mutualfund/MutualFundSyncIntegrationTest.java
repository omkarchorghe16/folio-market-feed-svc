package com.stocknews.mutualfund;

import com.stocknews.common.exception.SyncRejectedException;
import com.stocknews.common.model.CompanyMarketCapSource;
import com.stocknews.common.model.CompanyMarketCaps;
import com.stocknews.marketdata.india.groww.GrowwMutualFundMapper;
import com.stocknews.marketdata.india.groww.GrowwProperties;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.stocknews.mutualfund.MutualFundCatalogDtos.FundDetail;
import com.stocknews.mutualfund.MutualFundCatalogDtos.Group;
import com.stocknews.mutualfund.MutualFundCatalogDtos.GroupsResponse;
import com.stocknews.mutualfund.MutualFundCatalogDtos.Holding;
import com.stocknews.mutualfund.MutualFundCatalogService.SortKey;
import com.stocknews.mutualfund.MutualFundListPage.Listing;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/** The whole sync against H2, with a fake provider that answers from the saved Groww fixtures. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({MutualFundStore.class, MutualFundCatalogService.class, MutualFundCatalogSnapshot.class})
class MutualFundSyncIntegrationTest {
    private static final Instant NOW = Instant.parse("2026-12-13T05:00:00Z");
    private static final String DIRECT_SLUG = "parag-parikh-long-term-value-fund-direct-growth";
    private static final String REGULAR_SLUG = "parag-parikh-long-term-value-fund-regular-growth";

    @MockitoBean private CompanyMarketCapSource companyMarketCapSource;
    @Autowired private MutualFundStore store;
    @Autowired private MutualFundCatalogService catalogService;
    @Autowired private MfFundRepository fundRepository;
    @Autowired private MfSyncRunRepository runRepository;
    @Autowired private MfFundPlanRepository planRepository;
    @Autowired private MfHoldingRepository holdingRepository;
    @Autowired private MfFundManagementRepository managementRepository;
    @Autowired private MfFundRawRepository rawRepository;

    private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();
    private FakeSource source;
    private MutualFundSyncService syncService;

    @BeforeEach
    void setUp() throws IOException {
        when(companyMarketCapSource.findMarketCaps())
                .thenReturn(new CompanyMarketCaps(Map.of("hdfc bank", new BigDecimal("12823610000000"))));
        source = new FakeSource();
        source.details.put(DIRECT_SLUG, detail("scheme-detail-direct.json"));
        source.details.put(REGULAR_SLUG, detail("scheme-detail-regular.json"));
        syncService = service(NOW);
    }

    private MutualFundSyncService service(Instant now) {
        GrowwProperties growwProperties = new GrowwProperties();
        growwProperties.setRequestIntervalMillis(0);
        growwProperties.setPageSize(2);
        return new MutualFundSyncService(source, store, fundRepository, runRepository, catalogService,
                new MutualFundProperties(), growwProperties, new InlineExecutor(), Clock.fixed(now, ZoneOffset.UTC));
    }

    private MutualFundDetail detail(String fixture) throws IOException {
        try (InputStream stream = new ClassPathResource("groww/" + fixture).getInputStream()) {
            return GrowwMutualFundMapper.toDetail(objectMapper.readTree(stream)).orElseThrow();
        }
    }

    @Test
    void savesTheListThenEachFundsDetailsAndRegularPlan() {
        MutualFundSyncStatus status = syncService.start(true, false);

        assertFalse(status.running());
        MfSyncRun run = runRepository.findFirstByOrderByStartedAtDesc().orElseThrow();
        assertEquals(MfSyncRun.Status.DONE, run.getStatus());
        assertEquals(3, run.getFundsListed());
        assertEquals(1, run.getDetailsFetched());
        assertEquals(2, run.getDetailsFailed(), "funds without a page are counted and skipped");
        assertEquals(List.of(0, 1), source.pagesRead);

        Integer fundId = fundRepository.findBySchemeCode("122639").orElseThrow().getId();
        assertEquals(2, planRepository.findByFundIdOrderByPlanTypeAsc(fundId).size());
        assertEquals(4, holdingRepository.findByFundIdOrderByWeightPercentDesc(fundId).size());
        assertEquals(2, managementRepository.findByFundIdOrderByManagingSinceAsc(fundId).size());
        assertTrue(rawRepository.existsById("122640"));

        FundDetail fund = catalogService.getFund("122639");
        assertEquals("PPFAS Mutual Fund", fund.amc().name());
        assertEquals("Flexi Cap", fund.category().name());
        assertEquals(new BigDecimal("0.68"), fund.expenseRatio());
        assertEquals("Regular", fund.plans().get(1).planType());
        assertEquals("Financial", fund.sectorAllocation().get(0).name());
        assertEquals("Equity", fund.assetAllocation().get(0).name());
        assertEquals(List.of(new BigDecimal("1282361.00")), fund.holdings().stream()
                .map(Holding::companyMarketCapCrore).filter(Objects::nonNull).toList());

        GroupsResponse groups = catalogService.getGroups();
        assertEquals(3, groups.fundCount());
        assertEquals(List.of("Equity", "Debt", "Hybrid"), groups.groups().stream().map(Group::name).toList());
        assertEquals("122639", catalogService.getTopFunds(1).get(0).schemeCode());
        assertEquals(1, catalogService.findFunds(null, "parag", null, null, SortKey.AUM, false, 0, 10).total());
    }

    @Test
    void aFailedRegularPlanStillCountsTheFundAsFetched() {
        source.details.remove(REGULAR_SLUG);
        source.failingSlugs.add(REGULAR_SLUG);

        syncService.start(true, false);

        MfSyncRun run = runRepository.findFirstByOrderByStartedAtDesc().orElseThrow();
        assertEquals(MfSyncRun.Status.DONE, run.getStatus());
        assertEquals(1, run.getDetailsFetched());
        Integer fundId = fundRepository.findBySchemeCode("122639").orElseThrow().getId();
        assertEquals(1, planRepository.findByFundIdOrderByPlanTypeAsc(fundId).size());
    }

    @Test
    void savingTheListAgainUpdatesRowsInsteadOfAddingThem() {
        syncService.start(false, false);
        source.listings.set(0, withAum(source.listings.get(0), new BigDecimal("1")));
        syncService.start(false, false);

        assertEquals(3, fundRepository.count());
        assertEquals(new BigDecimal("1.0000"), fundRepository.findBySchemeCode("122639").orElseThrow().getAumCrore()
                .setScale(4));
    }

    @Test
    void aScheduledRunSaysWhenItDidNotReachItsEnd() {
        AtomicInteger failures = new AtomicInteger();
        syncService.startScheduled(false, failures::incrementAndGet);
        assertEquals(0, failures.get());

        source.limitAfterCalls = source.calls;
        syncService.startScheduled(false, failures::incrementAndGet);
        assertEquals(1, failures.get());
    }

    @Test
    void a429StopsTheRunAtOnceAndRefusesNewRunsUntilThePauseEnds() {
        source.limitAfterCalls = 2;

        syncService.start(true, false);

        MfSyncRun run = runRepository.findFirstByOrderByStartedAtDesc().orElseThrow();
        assertEquals(MfSyncRun.Status.RATE_LIMITED, run.getStatus());
        assertEquals(NOW.plus(Duration.ofSeconds(90)), run.getPausedUntil());
        assertEquals(3, source.calls, "the limited call is not retried and nothing is called after it");
        assertEquals(3, fundRepository.count(), "what was saved before the stop is kept");

        SyncRejectedException refused = assertThrows(SyncRejectedException.class,
                () -> syncService.start(false, true));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, refused.getStatus());
        assertNotNull(syncService.status().pausedUntil());
        assertTrue(syncService.status().message().contains("429"));

        syncService.startScheduled(true, () -> { });
        assertEquals(3, source.calls, "the scheduler is refused too");

        source.limitAfterCalls = Integer.MAX_VALUE;
        service(NOW.plus(Duration.ofMinutes(2))).start(false, false);
        assertEquals(MfSyncRun.Status.DONE, runRepository.findFirstByOrderByStartedAtDesc().orElseThrow().getStatus());
    }

    @Test
    void skipsFundsWhoseDetailsAreRecentUnlessForced() {
        syncService.start(true, false);
        int callsAfterFirstRun = source.detailCalls;

        service(NOW.plus(Duration.ofDays(1))).start(true, false);
        MfSyncRun second = runRepository.findFirstByOrderByStartedAtDesc().orElseThrow();
        assertEquals(1, second.getDetailsSkipped());
        assertEquals(callsAfterFirstRun + 2, source.detailCalls, "only the two funds that failed are tried again");

        service(NOW.plus(Duration.ofDays(2))).start(true, true);
        assertEquals(0, runRepository.findFirstByOrderByStartedAtDesc().orElseThrow().getDetailsSkipped());
    }

    @Test
    void marksAFundUnlistedOnlyAfterTheWholeListWasRead() {
        syncService.start(false, false);
        source.listings.remove(2);
        source.total = 2;
        syncService.start(false, false);

        assertEquals(2, catalogService.getGroups().fundCount());
    }

    private static Listing withAum(Listing listing, BigDecimal aum) {
        return new Listing(listing.schemeCode(), listing.slug(), listing.schemeName(), listing.fundName(),
                listing.amcCode(), listing.amcName(), listing.group(), listing.category(), listing.planType(),
                listing.schemeType(), aum, listing.return1d(), listing.return1y(), listing.return3y(), listing.risk(),
                listing.riskRating(), listing.rating(), listing.minLumpsum(), listing.minSip(), listing.logoUrl(),
                listing.launchDate(), listing.availableForInvestment());
    }

    private static Listing listing(String code, String slug, String name, String amc, String group, String category,
            String aum) {
        return new Listing(code, slug, name, name, amc, amc + " Mutual Fund", group, category, "Direct", "Growth",
                new BigDecimal(aum), null, new BigDecimal("10"), new BigDecimal("12"), "Very High", 6, 5,
                new BigDecimal("1000"), new BigDecimal("1000"), null, null, true);
    }

    /** Answers from memory; can answer 429 after a number of calls. */
    private static final class FakeSource implements MutualFundSource {
        final List<Listing> listings = new ArrayList<>(List.of(
                listing("122639", DIRECT_SLUG, "Parag Parikh Flexi Cap Fund Direct Growth", "PPFAS", "Equity",
                        "Flexi Cap", "130000"),
                listing("119551", "hdfc-liquid-direct-growth", "HDFC Liquid Fund Direct Growth", "HDFC", "Debt",
                        "Liquid", "60000"),
                listing("148490", "sbi-balanced-direct-growth", "SBI Balanced Fund Direct Growth", "SBI", "Hybrid",
                        "Aggressive Hybrid", "3589")));
        final Map<String, MutualFundDetail> details = new HashMap<>();
        final List<Integer> pagesRead = new ArrayList<>();
        final java.util.Set<String> failingSlugs = new java.util.HashSet<>();
        int total = 3;
        int limitAfterCalls = Integer.MAX_VALUE;
        int calls;
        int detailCalls;

        @Override
        public String name() {
            return "Groww";
        }

        @Override
        public MutualFundListPage fetchListPage(int page, int size) {
            count();
            pagesRead.add(page);
            int from = Math.min(page * size, listings.size());
            return new MutualFundListPage(total, List.copyOf(listings.subList(from, Math.min(from + size, listings.size()))));
        }

        @Override
        public Optional<MutualFundDetail> fetchDetail(String slug) {
            count();
            detailCalls++;
            if (failingSlugs.contains(slug)) {
                throw new MutualFundSourceException("Groww's fund page answered 308 without saying where to", null);
            }
            return Optional.ofNullable(details.get(slug));
        }

        private void count() {
            calls++;
            if (calls > limitAfterCalls) {
                throw MutualFundSourceException.rateLimit("Groww answered 429", Duration.ofSeconds(90));
            }
        }
    }

    /** Runs each task at once on the calling thread, so the test sees the finished run. */
    private static final class InlineExecutor extends AbstractExecutorService {
        @Override public void execute(Runnable command) { command.run(); }
        @Override public void shutdown() { }
        @Override public List<Runnable> shutdownNow() { return List.of(); }
        @Override public boolean isShutdown() { return false; }
        @Override public boolean isTerminated() { return false; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return true; }
    }
}
