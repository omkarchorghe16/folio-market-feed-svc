package com.stocknews.controller;

import com.stocknews.dto.MutualFundCatalogDtos.AmcRow;
import com.stocknews.dto.MutualFundCatalogDtos.FundDetail;
import com.stocknews.dto.MutualFundCatalogDtos.FundPage;
import com.stocknews.dto.MutualFundCatalogDtos.FundRow;
import com.stocknews.dto.MutualFundCatalogDtos.GroupsResponse;
import com.stocknews.dto.MutualFundSyncStatus;
import com.stocknews.mutualfund.CategoryKeys;
import com.stocknews.mutualfund.MutualFundCatalogService;
import com.stocknews.mutualfund.MutualFundCatalogService.SortKey;
import com.stocknews.mutualfund.MutualFundSyncService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * India's mutual funds, read from the mf_* tables that the Groww sync fills. These endpoints never call Groww; only
 * POST /sync does, in the background.
 */
@RestController
@RequestMapping("/api/mutual-funds")
@Validated
@RequiredArgsConstructor
@Tag(name = "Mutual funds", description = "India's mutual fund catalog (synced from Groww into the mf_* tables)")
public class MutualFundController {
    static final String SCHEME_CODE = "[0-9A-Za-z]{1,20}";

    private final MutualFundCatalogService catalogService;
    private final MutualFundSyncService syncService;

    @GetMapping("/groups")
    @Operation(summary = "Fund groups and their categories, with fund counts")
    public GroupsResponse getGroups() {
        return catalogService.getGroups();
    }

    @GetMapping("/funds")
    @Operation(summary = "Funds, filtered, sorted and in pages",
            description = "category: a category key from /groups. q: part of the name or fund house. amc: a fund house "
                    + "code. codes: scheme codes to keep (for favorites). sort: AUM (default), RETURN_1Y, RETURN_3Y, RETURN_5Y, EXPENSE_RATIO or NAME; missing values last.")
    public FundPage findFunds(@RequestParam(required = false) @Pattern(regexp = CategoryKeys.PATTERN) String category,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 60) String amc,
            @RequestParam(required = false) @Size(max = 200) List<@Pattern(regexp = SCHEME_CODE) String> codes,
            @RequestParam(defaultValue = "AUM") SortKey sort,
            @RequestParam(defaultValue = "false") boolean ascending,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(500) int size) {
        return catalogService.findFunds(category, q, amc, codes, sort, ascending, page, size);
    }

    @GetMapping("/funds/{schemeCode}")
    @Operation(summary = "A fund's details", description = "Fund house, managers, returns, risk, plans, holdings and "
            + "sector and asset allocation added up from the holdings. 404 for an unknown scheme code.")
    public FundDetail getFund(@PathVariable @Pattern(regexp = SCHEME_CODE) String schemeCode) {
        return catalogService.getFund(schemeCode);
    }

    @GetMapping("/top-funds")
    @Operation(summary = "The largest funds by assets")
    public List<FundRow> getTopFunds(@RequestParam(defaultValue = "10") @Min(1) @Max(50) int limit) {
        return catalogService.getTopFunds(limit);
    }

    @GetMapping("/amcs")
    @Operation(summary = "Fund houses, the largest first", description = "limit 10 gives the top fund houses.")
    public List<AmcRow> getAmcs(@RequestParam(defaultValue = "100") @Min(1) @Max(200) int limit) {
        return catalogService.getAmcs(limit);
    }

    @GetMapping("/sync")
    @Operation(summary = "Whether the sync is running or paused, and how the latest run went")
    public MutualFundSyncStatus getSyncStatus() {
        return syncService.status();
    }

    @PostMapping("/sync")
    @Operation(summary = "Start a sync from Groww",
            description = "Answers 202 and runs in the background (about an hour with details). details=false reads "
                    + "only the list. force=true fetches every fund's details, however recent. 409 while one runs; 429 "
                    + "while Groww's limit pause lasts (Groww answered 429 earlier; it is never retried).")
    public ResponseEntity<MutualFundSyncStatus> startSync(@RequestParam(defaultValue = "true") boolean details,
            @RequestParam(defaultValue = "false") boolean force) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(syncService.start(details, force));
    }
}
