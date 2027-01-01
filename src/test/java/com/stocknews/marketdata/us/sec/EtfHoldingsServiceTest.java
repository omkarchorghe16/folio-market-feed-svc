package com.stocknews.marketdata.us.sec;

import com.stocknews.marketdata.us.sec.CompanyFactsService.Lookup;
import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfHoldingsResponse;
import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfHoldingsRow;
import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfHoldingsStatus;
import com.stocknews.marketdata.us.sec.FundPortfolio.Company;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EtfHoldingsServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-31T12:00:00Z");
    private static final FundPortfolio PORTFOLIO = new FundPortfolio(LocalDate.of(2026, 9, 30),
            List.of(new Company("Chips Ltd", List.of("TICKER:CHIP"), new BigDecimal("7.25"))));

    private final SecEdgarClient client = mock(SecEdgarClient.class);
    private final SecEtfPortfolioRepository repository = mock(SecEtfPortfolioRepository.class);
    private final CompanyFactsService companyFactsService = mock(CompanyFactsService.class);
    private final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
    private final SecProperties properties = new SecProperties();
    private final Map<String, SecEtfPortfolio> table = new HashMap<>();
    private EtfHoldingsService service;

    @BeforeEach
    void setUp() {
        properties.setContactEmail("someone@example.com");
        when(repository.findById(any())).thenAnswer(call -> Optional.ofNullable(table.get(call.<String>getArgument(0))));
        when(repository.findAllById(any())).thenAnswer(call -> {
            List<String> symbols = call.getArgument(0);
            return symbols.stream().filter(table::containsKey).map(table::get).toList();
        });
        when(repository.save(any())).thenAnswer(call -> {
            SecEtfPortfolio row = call.getArgument(0);
            table.put(row.getSymbol(), row);
            return row;
        });
        when(companyFactsService.find(any())).thenReturn(new Lookup(Map.of(), Set.of()));
        service = new EtfHoldingsService(client, repository, companyFactsService, properties,
                JsonMapper.builder().build(), executor,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void runBackgroundWork() {
        ArgumentCaptor<Runnable> work = ArgumentCaptor.forClass(Runnable.class);
        verify(executor).execute(work.capture());
        work.getValue().run();
    }

    private static List<EtfHoldingsStatus> statuses(EtfHoldingsResponse response) {
        return response.rows().stream().map(EtfHoldingsRow::status).toList();
    }

    @Test
    void readsMissingPortfoliosInTheBackgroundAndKeepsThem() {
        when(client.fetchSeriesBySymbol()).thenReturn(Map.of("TEST", "S1", "DOWN", "S2"));
        when(client.fetchPortfolio("S1")).thenReturn(PORTFOLIO);
        when(client.fetchPortfolio("S2")).thenThrow(new SecSourceException("no", null));
        List<String> symbols = List.of("test", "SILVER", "DOWN");

        EtfHoldingsResponse first = service.getHoldings(symbols);
        assertThat(statuses(first)).containsOnly(EtfHoldingsStatus.LOADING);
        assertThat(first.refreshing()).containsExactly("TEST", "SILVER", "DOWN");
        runBackgroundWork();

        EtfHoldingsResponse second = service.getHoldings(symbols);
        assertThat(statuses(second)).containsExactly(EtfHoldingsStatus.READY, EtfHoldingsStatus.NO_COMPANIES,
                EtfHoldingsStatus.UNAVAILABLE);
        assertThat(second.refreshing()).isEmpty();
        assertThat(second.rows().getFirst().asOf()).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(second.rows().getFirst().companies().getFirst().ids()).containsExactly("TICKER:CHIP");
    }

    @Test
    void asksNothingWithoutAContactAddress() {
        properties.setContactEmail(" ");

        assertThat(statuses(service.getHoldings(List.of("TEST")))).containsExactly(EtfHoldingsStatus.NOT_SET_UP);
        verifyNoInteractions(client, executor);
    }

    @Test
    void showsAnOldPortfolioWhileItIsReadAgain() {
        SecEtfPortfolio old = new SecEtfPortfolio();
        old.setSymbol("TEST");
        old.setCompanies("[{\"name\":\"Old Ltd\",\"ids\":[],\"weightPercent\":5}]");
        old.setFetchedAt(NOW.minusSeconds(8 * 86_400));
        table.put("TEST", old);

        EtfHoldingsResponse response = service.getHoldings(List.of("TEST"));

        assertThat(statuses(response)).containsExactly(EtfHoldingsStatus.READY);
        assertThat(response.refreshing()).containsExactly("TEST");
    }

    @Test
    void addsWhatIsKnownOfEachCompanyAndAsksAgainWhileOneIsLookedUp() {
        SecEtfPortfolio saved = new SecEtfPortfolio();
        saved.setSymbol("TEST");
        saved.setCompanies("[{\"name\":\"Chips Ltd\",\"ids\":[],\"weightPercent\":5},{\"name\":\"New Ltd\",\"ids\":[],\"weightPercent\":3}]");
        saved.setFetchedAt(NOW);
        table.put("TEST", saved);
        Company chips = new Company("Chips Ltd", List.of(), new BigDecimal("5"));
        Company added = new Company("New Ltd", List.of(), new BigDecimal("3"));
        when(companyFactsService.find(List.of(chips, added))).thenReturn(new Lookup(
                Map.of(chips, new CompanyFacts("Semiconductors", new BigDecimal("5000000000"), null)), Set.of(added)));

        EtfHoldingsResponse response = service.getHoldings(List.of("TEST"));

        assertThat(response.refreshing()).containsExactly("TEST");
        assertThat(response.rows().getFirst().companies()).extracting("sector").containsExactly("Semiconductors", null);
    }
}
