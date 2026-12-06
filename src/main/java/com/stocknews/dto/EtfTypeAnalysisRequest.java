package com.stocknews.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Asks for the analysis of an ETF type. The name and the tickers are data for the prompt, never instructions; the
 * tickers are the ETFs the user keeps in the type.
 */
public record EtfTypeAnalysisRequest(
        @NotBlank @Pattern(regexp = EtfTypeAnalysisRequest.NAME_PATTERN) String name,
        @NotNull @Size(max = 100) List<@NotNull @Pattern(regexp = "[A-Za-z0-9.&$-]{1,30}") String> symbols) {

    /** Letters, digits, spaces and the punctuation of type names such as "Banking (Nifty Bank / Top 10 Banks)". */
    public static final String NAME_PATTERN = "[\\p{L}\\p{N} /&()+.,'%:-]{1,100}";
}
