package com.stocknews.marketdata.india.nse;

import com.stocknews.common.config.CacheConfig;
import com.stocknews.marketdata.india.upstox.UpstoxInstrumentRegistry;
import com.stocknews.marketdata.india.upstox.UpstoxInstrumentRegistry.Instrument;
import com.stocknews.marketdata.symbols.ListedSymbolService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ListedSymbolService.class, CacheConfig.class})
class NseSymbolServiceTest {
    @Autowired
    private ListedSymbolService listedSymbolService;

    @Autowired
    private CacheManager caches;

    private NseSymbolListClient client;
    private UpstoxInstrumentRegistry instruments;
    private NseSymbolService service;

    @BeforeEach
    void setUp() throws IOException {
        client = mock(NseSymbolListClient.class);
        when(client.fetchSymbolList(NseSymbolFile.SME)).thenThrow(new IOException("HTTP 404"));
        instruments = mock(UpstoxInstrumentRegistry.class);
        service = new NseSymbolService(client, instruments, listedSymbolService);
        emptyTheCache();
    }

    @AfterEach
    void emptyTheCache() {
        caches.getCache(CacheConfig.LISTED_SYMBOLS).clear();
    }

    @Test
    void syncAddsSmallCompaniesTrustsAndCompaniesOnlyOnBse() throws IOException {
        stubDownloads(NseSymbolFixtures.EQUITY_CSV, NseSymbolFixtures.ETF_CSV);
        doReturn(NseSymbolFixtures.SME_CSV).when(client).fetchSymbolList(NseSymbolFile.SME);
        when(instruments.listInstruments("NSE")).thenReturn(List.of(
                instrument("EMBASSY", "NSE", "INE041025011", "RR"), instrument("749RJ35", "NSE", "IN2920250163", "SG"),
                instrument("TCS", "NSE", "INE467B01029", "EQ")));
        when(instruments.listInstruments("BSE")).thenReturn(List.of(
                instrument("COSMOFE", "BSE", "INE124B01018", "X"), instrument("TCS", "BSE", "INE467B01029", "A"),
                instrument("9BOND27", "BSE", "INE124B07011", "F")));

        NseSymbolService.SyncResult result = service.refreshSymbolLists();

        assertEquals(7, result.equities());
        assertEquals(2, result.etfs());
        assertTrue(service.hasStoredSymbolLists());
        assertEquals("SM", service.search("tac", null, null).getFirst().series());
        assertEquals("BSE", service.search("cosmofe", null, null).getFirst().exchange());
        assertEquals("NSE", service.search("tcs", null, null).getFirst().exchange());
        assertEquals(1, service.search("embassy", null, null).size());
    }

    @Test
    void aFailedExtraListIsLeftOutAndTheRestIsSaved() throws IOException {
        stubDownloads(NseSymbolFixtures.EQUITY_CSV, NseSymbolFixtures.ETF_CSV);
        when(instruments.listInstruments("BSE"))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not load Upstox BSE"));

        assertEquals(4, service.refreshSymbolLists().equities());
        assertFalse(service.hasStoredSymbolLists());
    }

    @Test
    void searchRanksExactAndPrefixMatchesFirst() throws IOException {
        stubDownloads(NseSymbolFixtures.EQUITY_CSV, NseSymbolFixtures.ETF_CSV);
        service.refreshSymbolLists();

        List<String> symbols = service.search("reli", null, null).stream().map(NseSymbol::symbol).toList();

        assertEquals(List.of("RELIANCE", "RELINFRA"), symbols);
        assertEquals("TCS", service.search("tcs", null, null).get(0).symbol());
        assertEquals(List.of("TCS"), service.search("consultancy", null, null).stream().map(NseSymbol::symbol).toList());
    }

    @Test
    void searchFiltersByTypeAndAppliesLimit() throws IOException {
        stubDownloads(NseSymbolFixtures.EQUITY_CSV, NseSymbolFixtures.ETF_CSV);
        service.refreshSymbolLists();

        assertEquals(List.of("GOLDBEES", "NIFTYBEES"),
                service.search(null, NseSymbolType.ETF, null).stream().map(NseSymbol::symbol).toList());
        assertEquals(6, service.search("", null, null).size());
        assertEquals(1, service.search("nippon", NseSymbolType.ETF, 1).size());
        assertTrue(service.search("nippon", NseSymbolType.EQUITY, null).isEmpty());
    }

    @Test
    void searchBeforeFirstSyncIsServiceUnavailable() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.search("reli", null, null));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    }

    @Test
    void failedDownloadKeepsPreviousLists() throws IOException {
        stubDownloads(NseSymbolFixtures.EQUITY_CSV, NseSymbolFixtures.ETF_CSV);
        service.refreshSymbolLists();
        when(client.fetchSymbolList(NseSymbolFile.EQUITY)).thenThrow(new IOException("HTTP 403"));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class, service::refreshSymbolLists);

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
        assertEquals(6, service.search(null, null, null).size());
    }

    @Test
    void invalidDownloadIsRejectedWithoutSavingAnything() throws IOException {
        stubDownloads("<html>Access Denied</html>", NseSymbolFixtures.ETF_CSV);

        assertThrows(ResponseStatusException.class, service::refreshSymbolLists);

        assertFalse(service.hasStoredSymbolLists());
    }

    private void stubDownloads(String equities, String etfs) throws IOException {
        when(client.fetchSymbolList(NseSymbolFile.EQUITY)).thenReturn(equities);
        when(client.fetchSymbolList(NseSymbolFile.ETF)).thenReturn(etfs);
    }

    private static Instrument instrument(String symbol, String exchange, String isin, String series) {
        return new Instrument(symbol, symbol + " LTD", exchange, isin, exchange + "_EQ|" + isin, series);
    }
}
