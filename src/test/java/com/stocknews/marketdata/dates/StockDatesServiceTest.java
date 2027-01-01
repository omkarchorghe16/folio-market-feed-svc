package com.stocknews.marketdata.dates;

import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.dates.StockDate.Kind;
import com.stocknews.marketdata.dates.StockDatesDtos.StockDatesItem;
import com.stocknews.marketdata.dates.StockDatesDtos.StockDatesResponse;
import com.stocknews.marketdata.history.PriceHistory;
import com.stocknews.marketdata.history.PriceHistory.Dividend;
import com.stocknews.marketdata.history.PriceHistoryService;
import com.stocknews.marketdata.history.PriceHistoryService.Found;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StockDatesServiceTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 31);
    private static final StockDate RESULTS = new StockDate(Kind.RESULTS, TODAY.plusDays(20), null, false);

    private final FinnhubEarningsClient earnings = mock(FinnhubEarningsClient.class);
    private final NseDatesClient nse = mock(NseDatesClient.class);
    private final PriceHistoryService histories = mock(PriceHistoryService.class);
    private final StockDatesRepository repository = mock(StockDatesRepository.class);
    private final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
    private final Map<String, StockDatesRow> table = new HashMap<>();
    private StockDatesService service;

    @BeforeEach
    void setUp() {
        when(repository.findById(any())).thenReturn(Optional.empty());
        when(repository.findAllById(any())).thenAnswer(call ->
                call.<List<String>>getArgument(0).stream().filter(table::containsKey).map(table::get).toList());
        when(repository.save(any())).thenAnswer(call -> {
            StockDatesRow row = call.getArgument(0);
            table.put(row.getId(), row);
            return row;
        });
        when(histories.find(any(), any())).thenReturn(new Found(Map.of(), Set.of()));
        service = new StockDatesService(earnings, nse, histories, repository, JsonMapper.builder().build(), executor,
                Clock.fixed(Instant.parse("2026-12-31T12:00:00Z"), ZoneOffset.UTC));
    }

    private StockDatesResponse afterReading(SectorMarket market, List<String> symbols) {
        assertThat(service.getDates(market, symbols).refreshing()).hasSameSizeAs(symbols);
        ArgumentCaptor<Runnable> work = ArgumentCaptor.forClass(Runnable.class);
        verify(executor).execute(work.capture());
        work.getValue().run();
        return service.getDates(market, symbols);
    }

    @Test
    void addsTheExpectedDividendToTheResultsOfAUsStock() {
        when(earnings.fetch(eq("CHIP"), any(), any())).thenReturn(List.of(RESULTS));
        when(earnings.fetch(eq("DOWN"), any(), any())).thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "no"));
        when(histories.find(any(), any())).thenReturn(new Found(Map.of("CHIP", new PriceHistory(List.of(), List.of(
                new Dividend(TODAY.minusDays(260), BigDecimal.ONE), new Dividend(TODAY.minusDays(170), BigDecimal.ONE), new Dividend(TODAY.minusDays(80), BigDecimal.ONE)))), Set.of()));

        StockDatesResponse response = afterReading(SectorMarket.US, List.of("chip", "down"));

        assertThat(response.refreshing()).isEmpty();
        assertThat(response.rows()).containsExactly(
                new StockDatesItem("CHIP", true, List.of(new StockDate(Kind.EX_DIVIDEND, TODAY.plusDays(10), null, true), RESULTS)),
                new StockDatesItem("DOWN", false, List.of()));
    }

    @Test
    void readsIndiaOnceForAllAndLeavesOutPastAndFarDates() {
        StockDate announced = new StockDate(Kind.EX_DIVIDEND, TODAY, "Dividend - Rs 6", false);
        when(nse.fetchAll()).thenReturn(Map.of("AAA", List.of(announced,
                new StockDate(Kind.RESULTS, TODAY.minusDays(1), null, false),
                new StockDate(Kind.RESULTS, TODAY.plusDays(200), null, false))));

        StockDatesResponse response = afterReading(SectorMarket.INDIA, List.of("AAA", "BBB"));

        assertThat(response.rows()).containsExactly(new StockDatesItem("AAA", true, List.of(announced)),
                new StockDatesItem("BBB", true, List.of()));
        verify(nse).fetchAll();
    }
}
