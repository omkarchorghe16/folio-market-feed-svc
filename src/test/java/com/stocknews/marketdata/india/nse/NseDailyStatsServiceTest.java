package com.stocknews.marketdata.india.nse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NseDailyStatsServiceTest {
    /** Sunday morning in India; Friday 25 December was a holiday. */
    private static final Instant SUNDAY = Instant.parse("2026-12-27T05:00:00Z");
    private static final LocalDate THURSDAY = LocalDate.of(2026, 12, 24);
    private static final LocalDate FRIDAY = LocalDate.of(2026, 12, 25);
    private static final String PRICES = """
            SYMBOL, SERIES, DATE1, PREV_CLOSE, OPEN_PRICE, HIGH_PRICE, LOW_PRICE, LAST_PRICE, CLOSE_PRICE, AVG_PRICE, TTL_TRD_QNTY
            TAC, SM, 24-Dec-2026, 307.55, 309.00, 316.00, 292.20, 292.20, 292.20, 295.50, 84800
            GOLDBEES, EQ, 24-Dec-2026, 101.66, 102.48, 103.25, 102.28, 102.92, 102.81, 102.83, 20404372
            GOLDBEES, BL, 24-Dec-2026, 1, 1, 1, 1, 1, 1, 1, 1
            LOSSCO, BE, 24-Dec-2026, 10, 10, 10, 10, 10, 10, 10, 5
            SOMEBOND, GB, 24-Dec-2026, 10, 10, 10, 10, 10, 10, 10, 5
            """;
    private static final String RATIOS = """
            SYMBOL,SYMBOL P/E,ADJUSTED P/E
            TAC,21.59,21.59
            LOSSCO,,13.05
            """;
    private static final String RANGES = """
            "Disclaimer - The Data provided is adjusted, kindly refer bhavcopy."
            "Effective for 24-Dec-2026"
            "SYMBOL","SERIES","Adjusted_52_Week_High","52_Week_High_Date","Adjusted_52_Week_Low","52_Week_Low_DT"
            "TAC","SM","    786.00","23-DEC-2025","    233.70","08-DEC-2026"
            "GOLDBEES","EQ","    148.14","29-JAN-2026","     99.88","25-NOV-2026"
            "LOSSCO","BE","-","-","-","-"
            """;
    private static final String MARKET_CAPS = """
            Trade Date,Symbol,Series,Security Name,Category,Last Trade Date,Face Value(Rs.),Issue Size,Close Price/Paid up value(Rs.),Market Cap(Rs.)
            24 DEC 2026,TAC,SM,TAC INFOSEC LIMITED      ,Listed    ,24 DEC 2026,   10.00,  21027280,   292.20,  6144171216.00
            """;

    private final NseDailyFileClient client = mock(NseDailyFileClient.class);
    private final NseDailyStatsRepository repository = mock(NseDailyStatsRepository.class);
    private final Clock clock = mock(Clock.class);
    private final NseDailyStatsService service = new NseDailyStatsService(client, repository, clock);

    @BeforeEach
    void setUp() throws IOException {
        when(clock.instant()).thenReturn(SUNDAY);
        when(client.fetch(NseDailyFile.PRICES, FRIDAY)).thenReturn(Optional.of(PRICES));
        when(client.fetch(NseDailyFile.PE, THURSDAY)).thenReturn(Optional.of(RATIOS));
        when(client.fetch(NseDailyFile.WEEK_52, THURSDAY)).thenReturn(Optional.of(RANGES));
        when(client.fetch(NseDailyFile.MARKET_CAP, THURSDAY)).thenReturn(Optional.of(MARKET_CAPS));
    }

    @Test
    void savesTheFourFilesOfTheTradingDayNamedInThePriceFile() {
        service.refresh();

        Map<String, NseDailyStats> saved = saved();
        assertEquals(3, saved.size());
        NseDailyStats stock = saved.get("TAC");
        assertEquals(THURSDAY, stock.getTradeDate());
        assertEquals(new BigDecimal("292.20"), stock.getClose());
        assertEquals(84_800L, stock.getVolume());
        assertEquals(new BigDecimal("21.59"), stock.getPeRatio());
        assertEquals(new BigDecimal("786.00"), stock.getWeek52High());
        assertEquals(new BigDecimal("6144171216.00"), stock.getMarketCap());
        NseDailyStats etf = saved.get("GOLDBEES");
        assertEquals(new BigDecimal("102.81"), etf.getClose());
        assertEquals(new BigDecimal("99.88"), etf.getWeek52Low());
        assertNull(etf.getPeRatio());
        assertEquals(new BigDecimal("13.05"), saved.get("LOSSCO").getPeRatio());
        assertNull(saved.get("LOSSCO").getWeek52High());
    }

    @Test
    void goesBackOverDaysWithoutAFile() throws IOException {
        when(client.fetch(NseDailyFile.PRICES, FRIDAY)).thenReturn(Optional.empty());
        when(client.fetch(NseDailyFile.PRICES, THURSDAY)).thenReturn(Optional.of(PRICES));

        service.refresh();

        assertEquals(3, saved().size());
    }

    @Test
    void savesNothingWhenAHolidayHasTheFileThatIsAlreadySaved() throws IOException {
        when(repository.findLatestTradeDate()).thenReturn(Optional.of(THURSDAY));

        service.refresh();
        service.refresh();

        verify(client, times(1)).fetch(any(), any());
        verify(repository, never()).saveAll(any());
        assertFalse(service.needsRefresh());
        when(clock.instant()).thenReturn(SUNDAY.plus(NseDailyStatsService.RETRY_AFTER));
        assertTrue(service.needsRefresh());
    }

    @Test
    void keepsSavedFiguresWhenOneFileFails() throws IOException {
        NseDailyStats known = new NseDailyStats();
        known.setSymbol("TAC");
        known.setTradeDate(LocalDate.of(2026, 12, 23));
        known.setMarketCap(BigDecimal.TEN);
        when(repository.findAll()).thenReturn(List.of(known));
        when(client.fetch(NseDailyFile.MARKET_CAP, THURSDAY)).thenThrow(new IOException("down"));

        service.refresh();

        NseDailyStats saved = saved().get("TAC");
        assertEquals(BigDecimal.TEN, saved.getMarketCap());
        assertEquals(THURSDAY, saved.getTradeDate());
    }

    @Test
    void anNseFailureOrAnUnreadableFileKeepsTheSavedRows() throws IOException {
        when(client.fetch(NseDailyFile.PRICES, FRIDAY)).thenThrow(new IOException("down"));
        service.refresh();
        when(clock.instant()).thenReturn(SUNDAY.plus(NseDailyStatsService.RETRY_AFTER));
        doReturn(Optional.of("<html>blocked</html>")).when(client).fetch(NseDailyFile.PRICES, FRIDAY);
        service.refresh();

        verify(repository, never()).saveAll(any());
    }

    @Test
    void looksForTodaysFilesOnlyInTheEvening() {
        when(repository.findLatestTradeDate()).thenReturn(Optional.of(FRIDAY));
        when(clock.instant()).thenReturn(Instant.parse("2026-12-28T13:29:00Z"));
        assertFalse(service.needsRefresh());
        when(clock.instant()).thenReturn(Instant.parse("2026-12-28T13:30:00Z"));
        assertTrue(service.needsRefresh());
    }

    @SuppressWarnings("unchecked")
    private Map<String, NseDailyStats> saved() {
        ArgumentCaptor<Collection<NseDailyStats>> rows = ArgumentCaptor.forClass(Collection.class);
        verify(repository).saveAll(rows.capture());
        return rows.getValue().stream()
                .collect(Collectors.toMap(NseDailyStats::getSymbol, Function.identity()));
    }
}
