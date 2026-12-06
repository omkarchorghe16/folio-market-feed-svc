package com.stocknews.controller;

import com.stocknews.dto.IndiaIpoDetail;
import com.stocknews.dto.IpoListing;
import com.stocknews.dto.UsIpoDetail;
import com.stocknews.ipo.IpoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/** The IPO page: the US calendar from Finnhub and the India lists from Upstox. */
@RestController
@RequestMapping("/api/ipo")
@Validated
@RequiredArgsConstructor
@Tag(name = "IPOs", description = "US IPO calendar (Finnhub) and India IPO lists and details (Upstox)")
public class IpoController {

    private final IpoService ipoService;

    @GetMapping("/us")
    @Operation(summary = "US IPO calendar from Finnhub",
            description = "Expected, priced, filed and withdrawn IPOs from `from` to `to` (default: 45 days back to "
                    + "120 days ahead; at most 366 days). Answers are reused for 15 minutes. Errors from Finnhub "
                    + "(429, 502, 503) are passed on.")
    public List<IpoListing> listUsIpos(
            @Parameter(example = "2026-11-01") @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(example = "2027-01-31") @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ipoService.listUsIpos(from, to);
    }

    @GetMapping("/us/{symbol}")
    @Operation(summary = "Company profile and latest quote of a US IPO's symbol (Finnhub)")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "Profile and/or quote"),
            @ApiResponse(responseCode = "204", description = "Finnhub has neither for this symbol")})
    public ResponseEntity<UsIpoDetail> getUsIpoDetail(
            @PathVariable @Pattern(regexp = "(?i)[A-Z0-9][A-Z0-9.-]{0,19}") String symbol) {
        return ipoService.getUsIpoDetail(symbol).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/india")
    @Operation(summary = "India IPOs of one status from Upstox",
            description = "status is upcoming, open, closed or listed (default upcoming); issueType is regular "
                    + "(mainboard) or sme, and both when omitted. Up to 90 IPOs, 30 per Upstox page.")
    public List<IpoListing> listIndiaIpos(
            @RequestParam(defaultValue = "upcoming") @Pattern(regexp = "(?i)upcoming|open|closed|listed") String status,
            @RequestParam(required = false) @Pattern(regexp = "(?i)regular|sme") String issueType) {
        return ipoService.listIndiaIpos(status.toLowerCase(Locale.ROOT),
                issueType == null ? null : issueType.toLowerCase(Locale.ROOT));
    }

    @GetMapping("/india/{id}")
    @Operation(summary = "One India IPO with its timeline, lot size, documents and registrar",
            description = "id is the id of a list entry. A listed IPO also has its latest NSE price when Upstox gives one.")
    public IndiaIpoDetail getIndiaIpoDetail(@PathVariable @Pattern(regexp = "[a-z0-9-]{1,120}") String id) {
        return ipoService.getIndiaIpoDetail(id);
    }
}
