package com.stocknews.marketdata.dates;

import com.stocknews.common.model.SectorMarket;
import com.stocknews.marketdata.dates.StockDatesDtos.StockDatesResponse;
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
public class StockDatesController {
    private final StockDatesService stockDatesService;

    @PostMapping("/api/market/{market:us|india}/dates")
    @Operation(summary = "Coming results, dividends and other dates of stocks",
            description = "The next 120 days. US results from Finnhub, Indian board meetings and corporate actions from NSE; the "
                    + "next ex-dividend day is worked out from earlier payments (isExpected) when none is announced. Answers at "
                    + "once with what is saved; ask again while 'refreshing' lists symbols.")
    public StockDatesResponse getDates(@PathVariable String market, @Valid @RequestBody SymbolsRequest request) {
        return stockDatesService.getDates(SectorMarket.valueOf(market.toUpperCase(Locale.ROOT)), request.symbols());
    }
}
