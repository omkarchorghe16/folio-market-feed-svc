package com.stocknews.marketdata.history;

import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.history.PriceHistory.WeekClose;
import com.stocknews.marketdata.history.PriceHistoryDtos.PriceHistoryResponse;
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
import java.util.concurrent.ScheduledExecutorService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PriceHistoryServiceTest {
    private static final PriceHistory HISTORY = new PriceHistory(
            List.of(new WeekClose(LocalDate.of(2026, 12, 28), new BigDecimal("10"))), List.of());

    @Test
    void readsMissingHistoriesInTheBackgroundAndKeepsThemPerMarket() {
        YahooChartClient client = mock(YahooChartClient.class);
        PriceHistoryRepository repository = mock(PriceHistoryRepository.class);
        ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        Map<String, PriceHistoryRow> table = new HashMap<>();
        when(repository.findById(any())).thenReturn(Optional.empty());
        when(repository.findAllById(any())).thenAnswer(call ->
                call.<List<String>>getArgument(0).stream().filter(table::containsKey).map(table::get).toList());
        when(repository.save(any())).thenAnswer(call -> {
            PriceHistoryRow row = call.getArgument(0);
            table.put(row.getId(), row);
            return row;
        });
        when(client.fetch(SectorMarket.US, "INDEX")).thenReturn(Optional.of(HISTORY));
        when(client.fetch(SectorMarket.US, "NONE")).thenReturn(Optional.empty());
        when(client.fetch(SectorMarket.US, "DOWN")).thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "no"));
        PriceHistoryService service = new PriceHistoryService(client, repository, JsonMapper.builder().build(), executor,
                Clock.fixed(Instant.parse("2026-12-31T12:00:00Z"), ZoneOffset.UTC));
        List<String> symbols = List.of("index", "NONE", "DOWN");

        assertThat(service.getHistories(SectorMarket.US, symbols).refreshing()).containsExactly("INDEX", "NONE", "DOWN");
        ArgumentCaptor<Runnable> work = ArgumentCaptor.forClass(Runnable.class);
        verify(executor).execute(work.capture());
        work.getValue().run();

        PriceHistoryResponse second = service.getHistories(SectorMarket.US, symbols);
        assertThat(second.refreshing()).isEmpty();
        assertThat(second.rows().get(0).closes()).isEqualTo(HISTORY.closes());
        assertThat(second.rows().get(1).closes()).isEmpty();
        assertThat(table).containsOnlyKeys("US:INDEX", "US:NONE");
    }
}
