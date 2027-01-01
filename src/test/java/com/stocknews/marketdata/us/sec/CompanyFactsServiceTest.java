package com.stocknews.marketdata.us.sec;

import com.stocknews.marketdata.symbols.ListedSymbolRow;
import com.stocknews.marketdata.symbols.ListedSymbolService;
import com.stocknews.marketdata.symbols.SymbolMarket;
import com.stocknews.marketdata.us.finnhub.FinnhubCompanyProfileService;
import com.stocknews.marketdata.us.finnhub.FinnhubCompanyProfileService.CompanyProfile;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataRepository;
import com.stocknews.marketdata.us.finnhub.FinnhubMarketDataRepository.FinnhubFigures;
import com.stocknews.marketdata.us.fmp.FmpStockProfileRepository;
import com.stocknews.marketdata.us.fmp.FmpStockProfileRepository.FmpFigures;
import com.stocknews.marketdata.us.sec.CompanyFacts.CompanySize;
import com.stocknews.marketdata.us.sec.FundPortfolio.Company;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CompanyFactsServiceTest {
    private static final BigDecimal BILLION = new BigDecimal("1000000000");

    private final ListedSymbolService listedSymbols = mock(ListedSymbolService.class);
    private final FmpStockProfileRepository fmp = mock(FmpStockProfileRepository.class);
    private final FinnhubMarketDataRepository finnhub = mock(FinnhubMarketDataRepository.class);
    private final FinnhubCompanyProfileService profiles = mock(FinnhubCompanyProfileService.class);
    private final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
    private CompanyFactsService service;

    @BeforeEach
    void setUp() {
        when(listedSymbols.findSymbols(SymbolMarket.US)).thenReturn(List.of(
                listed("CHIPW", "Chip Makers, Inc. - Warrants"), listed("CHIP", "Chip Makers, Inc. - Class A Common Stock"),
                listed("DTE", "DTE Energy Company Common Stock"), listed("ROBO", "Robot Company (The) Common Stock")));
        when(profiles.isAvailable()).thenReturn(true);
        when(profiles.withoutCurrent(anyList())).thenAnswer(call -> call.getArgument(0));
        service = new CompanyFactsService(new UsCompanySymbols(listedSymbols), new ForeignCompanies(), fmp, finnhub, profiles,
                executor, Clock.systemUTC());
    }

    private static ListedSymbolRow listed(String symbol, String name) {
        return new ListedSymbolRow(symbol, name, false, "NYSE", null, null);
    }

    private static Company company(String name, String... ids) {
        return new Company(name, List.of(ids), BigDecimal.ONE);
    }

    private CompanyFacts factsOf(Company company) {
        return service.find(List.of(company)).facts().get(company);
    }

    @Test
    void readsACompanyByItsNameAndTakesEachFactFromTheFirstProviderThatHasIt() {
        when(fmp.findFiguresBySymbolIn(any())).thenReturn(List.of(new FmpFigures("CHIP", null, BILLION)));
        when(finnhub.findFiguresBySymbolIn(any())).thenReturn(List.of(new FinnhubFigures("CHIP", "Semiconductors", BigDecimal.TEN)));

        assertThat(factsOf(company("CHIP MAKERS INC"))).isEqualTo(new CompanyFacts("Semiconductors", BILLION, null));
    }

    @Test
    void looksUpInTheBackgroundWhatIsNotSaved() {
        Company robots = company("Robot Co/The");

        assertThat(service.find(List.of(robots)).pending()).containsExactly(robots);
        ArgumentCaptor<Runnable> work = ArgumentCaptor.forClass(Runnable.class);
        verify(executor).execute(work.capture());
        work.getValue().run();
        verify(profiles).fetch("ROBO");

        when(profiles.findSaved(any())).thenReturn(Map.of("ROBO", new CompanyProfile("ROBO", "Machinery", BILLION)));
        assertThat(factsOf(robots)).isEqualTo(new CompanyFacts("Machinery", BILLION, null));
    }

    @Test
    void usesTheFixedListForCompaniesListedOnlyOutsideTheUs() {
        assertThat(factsOf(company("KEYENCE CORPORATION"))).isEqualTo(new CompanyFacts("Technology", null, CompanySize.LARGE));
        assertThat(factsOf(company("Somebody Unknown AG"))).isEqualTo(CompanyFacts.NONE);
    }

    @Test
    void trustsATickerOnlyBesideACusip() {
        when(fmp.findFiguresBySymbolIn(any())).thenReturn(List.of(new FmpFigures("DTE", "Utilities", BILLION)));

        assertThat(factsOf(company("DEUTSCHE TELEKOM AG", "TICKER:DTE")).sector()).isEqualTo("Communication Services");
        assertThat(factsOf(company("Detroit Edison", "TICKER:DTE"))).isEqualTo(CompanyFacts.NONE);
        assertThat(factsOf(company("Detroit Edison", "TICKER:DTE", "CUSIP:233331")).sector()).isEqualTo("Utilities");
    }
}
