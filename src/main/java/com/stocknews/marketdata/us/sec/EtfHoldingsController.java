package com.stocknews.marketdata.us.sec;

import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfHoldingsRequest;
import com.stocknews.marketdata.us.sec.EtfHoldingsDtos.EtfHoldingsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/market/us/etf-holdings")
@RequiredArgsConstructor
@Tag(name = "Market data")
public class EtfHoldingsController {
    private final EtfHoldingsService etfHoldingsService;

    @PostMapping
    @Operation(summary = "The companies US ETFs hold",
            description = "From each fund's latest public portfolio report at the SEC (Form N-PORT, quarterly). Answers at "
                    + "once with what is saved and reads missing or old portfolios in the background; ask again while "
                    + "'refreshing' lists symbols. Only shares count, not bonds, cash or derivatives.")
    public EtfHoldingsResponse getEtfHoldings(@Valid @RequestBody EtfHoldingsRequest request) {
        return etfHoldingsService.getHoldings(request.symbols());
    }
}
