package com.stocknews.marketdata.us.sec;

import com.stocknews.marketdata.us.sec.CompanyFacts.CompanySize;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class EtfHoldingsDtos {
    private EtfHoldingsDtos() {
    }

    @Schema(description = "US ETFs to return the holdings of")
    public record EtfHoldingsRequest(
            @NotEmpty @Size(max = 50) List<@NotBlank @Pattern(regexp = "(?i)[A-Z0-9][A-Z0-9.-]{0,19}") String> symbols) {
    }

    /**
     * READY: companies are known. NO_COMPANIES: the ETF files no portfolio or holds no shares. LOADING: being read now.
     * UNAVAILABLE: could not be read. NOT_SET_UP: no contact address for the SEC is configured.
     */
    public enum EtfHoldingsStatus { READY, NO_COMPANIES, LOADING, UNAVAILABLE, NOT_SET_UP }

    @Schema(description = "The shares one ETF holds, largest first")
    public record EtfHoldingsRow(String symbol, EtfHoldingsStatus status,
            @Schema(description = "The day the holdings are of, about two months before they are published") LocalDate asOf,
            List<EtfCompany> companies) {
    }

    @Schema(description = "ids: ticker, legal entity identifier and CUSIP issuer, as far as known, to match companies between ETFs")
    public record EtfCompany(String name, List<String> ids, BigDecimal weightPercent,
            @Schema(description = "Sector or industry as the provider writes it; missing when not known") String sector,
            @Schema(description = "In US dollars, rough for a company with another currency; missing when not known")
            BigDecimal marketCap,
            @Schema(description = "Instead of marketCap, for companies listed only outside the US: LARGE from 10 billion US "
                    + "dollars, MID from 2 billion, SMALL below") CompanySize size) {
    }

    public record EtfHoldingsResponse(
            @Schema(description = "One row per symbol, in request order") List<EtfHoldingsRow> rows,
            @Schema(description = "Symbols being read, or whose companies are being looked up, in the background; ask again shortly") List<String> refreshing) {
    }
}
