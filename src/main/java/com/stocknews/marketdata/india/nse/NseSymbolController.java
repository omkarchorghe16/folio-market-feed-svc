package com.stocknews.marketdata.india.nse;

import com.stocknews.job.JobSwitchService;
import com.stocknews.job.ScheduledJob;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * India stock and ETF ticker symbols for type-ahead dropdowns: everything on NSE, and companies that are only on BSE
 * (downloaded weekly by {@code NseSymbolSyncScheduler}; no API key needed).
 */
@RestController
@RequestMapping("/api/india/nse")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "India NSE Symbols", 
        description = "NSE stocks (small companies too) and ETFs, and companies only on BSE, synced weekly")
public class NseSymbolController {
    private final NseSymbolService nseSymbolService;
    private final JobSwitchService jobs;

    @GetMapping("/symbols")
    @Operation(summary = "List or search India stock and ETF symbols",
            description = "Matches the ticker or name (case-insensitive). Best matches come first: exact ticker, "
                    + "ticker prefix, name prefix, word prefix, then any other match. exchange is BSE for a company that is "
                    + "not on NSE. Omit query for the full list.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Matching symbols"),
            @ApiResponse(responseCode = "400", description = "Invalid type, limit or query"),
            @ApiResponse(responseCode = "503", description = "Lists not downloaded yet; call POST /api/india/nse/sync")})
    public List<NseSymbol> searchSymbols(
            @Parameter(description = "Ticker or name text", example = "reli")
            @RequestParam(required = false) @Size(max = 100) String query,
            @Parameter(description = "EQUITY or ETF; omit for both")
            @RequestParam(required = false) NseSymbolType type,
            @Parameter(description = "Maximum results (1-20000); omit for all matches", example = "20")
            @RequestParam(required = false) @Min(1) @Max(20000) Integer limit) {
        List<NseSymbol> symbols = nseSymbolService.search(query, type, limit);
        log.debug("GET /api/india/nse/symbols returning {} symbols (type={}, limit={})", symbols.size(), type, limit);
        return symbols;
    }

    @PostMapping("/sync")
    @Operation(summary = "Download the India symbol lists now (the scheduler does this weekly)",
            description = "Admin only. Reads the NSE lists and the companies that are only on BSE, which the India "
                    + "stock search uses, and waits until they are saved. The run is saved as the job's last "
                    + "run by hand.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Lists downloaded and stored"),
            @ApiResponse(responseCode = "502", description = "NSE download failed; the previous lists were kept")})
    public NseSymbolService.SyncResult refreshSymbolLists() {
        return jobs.runByHand(ScheduledJob.INDIA_SYMBOLS, nseSymbolService::refreshSymbolLists);
    }
}
