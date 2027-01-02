package com.stocknews.marketdata.prices;

import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.history.PriceHistoryDtos.SymbolsRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

@RestController
@RequiredArgsConstructor
@Tag(name = "Market data")
public class SavedPriceController {
    private final SavedPriceService savedPriceService;

    @PostMapping("/api/market/{market:us|india}/saved-prices")
    @Operation(summary = "Last saved prices of many symbols",
            description = "Price, change in percent and trading day, as saved (US: Finnhub quotes, India: NSE's daily file). Never "
                    + "calls a provider or starts a refresh, so a price can be days old: show its day. Symbols without a saved "
                    + "price are left out. A POST only because the list of symbols is long.")
    public List<SavedPrice> listSavedPrices(@PathVariable String market, @Valid @RequestBody SymbolsRequest request) {
        return savedPriceService.listSavedPrices(SectorMarket.valueOf(market.toUpperCase(Locale.ROOT)), request.symbols());
    }
}
