package com.stocknews.marketdata.us.finnhub;

import com.stocknews.marketdata.us.finnhub.FinnhubStockProfileRepository.ProfileFigures;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FinnhubCompanyProfileServiceTest {
    private final FinnhubMarketDataService marketData = mock(FinnhubMarketDataService.class);
    private final FinnhubStockProfileRepository repository = mock(FinnhubStockProfileRepository.class);
    private final FinnhubCompanyProfileService service = new FinnhubCompanyProfileService(marketData, repository);

    private static ProfileFigures figures(String symbol, String currency, int daysOld) {
        return new ProfileFigures(symbol, "Semiconductors", currency, new BigDecimal("2000"), LocalDateTime.now().minusDays(daysOld));
    }

    @Test
    void readsMillionsOfAnyKnownCurrencyAsDollars() {
        when(repository.findFiguresBySymbolIn(any()))
                .thenReturn(List.of(figures("US", "USD", 1), figures("EU", "EUR", 1), figures("ODD", "XXX", 1)));

        var saved = service.findSaved(List.of("US", "EU", "ODD"));

        assertThat(saved.get("US").marketCapInDollars()).isEqualByComparingTo("2000000000");
        assertThat(saved.get("EU").marketCapInDollars()).isEqualByComparingTo("2300000000");
        assertThat(saved.get("ODD").marketCapInDollars()).isNull();
    }

    @Test
    void asksAgainOnlyForMissingAndOldProfiles() {
        when(repository.findFiguresBySymbolIn(any())).thenReturn(List.of(figures("NEW", "USD", 1), figures("OLD", "USD", 31)));

        assertThat(service.withoutCurrent(List.of("NEW", "OLD", "NONE"))).containsExactly("OLD", "NONE");
    }

    @Test
    void savesWhatFinnhubAnswersAndNothingWithoutAnAnswer() {
        when(marketData.fetchProfile("CHIP")).thenReturn(Optional.of(JsonMapper.builder().build().readTree(
                "{\"name\":\"Chips\",\"currency\":\"USD\",\"finnhubIndustry\":\"Semiconductors\",\"marketCapitalization\":12.5}")));
        when(marketData.fetchProfile("NONE")).thenReturn(Optional.empty());

        service.fetch("NONE");
        verify(repository, never()).save(any());
        service.fetch("CHIP");

        ArgumentCaptor<FinnhubStockProfile> saved = ArgumentCaptor.forClass(FinnhubStockProfile.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue()).extracting("symbol", "industry", "marketCapitalization")
                .containsExactly("CHIP", "Semiconductors", new BigDecimal("12.5"));
    }
}
