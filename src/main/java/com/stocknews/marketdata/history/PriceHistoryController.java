package com.stocknews.marketdata.history;

import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.history.PriceHistoryDtos.PriceHistoryResponse;
import com.stocknews.marketdata.history.PriceHistoryDtos.SymbolsRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

@RestController
@RequiredArgsConstructor
@Tag(name = "Market data")
public class PriceHistoryController {
    private final PriceHistoryService priceHistoryService;

    @PostMapping("/api/market/{market:us|india}/history")
    @Operation(summary = "Weekly prices of two years",
            description = "Of stocks, ETFs and, with the symbol INDEX, the S&P 500 or the Nifty 50. From Yahoo Finance, read at "
                    + "most once a day. Answers at once with what is saved; ask again while 'refreshing' lists symbols.")
    public PriceHistoryResponse getHistories(@PathVariable String market, @Valid @RequestBody SymbolsRequest request) {
        return priceHistoryService.getHistories(SectorMarket.valueOf(market.toUpperCase(Locale.ROOT)), request.symbols());
    }
}
