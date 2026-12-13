package com.stocknews.etf;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Asks for the analysis of one ETF. Everything here is data for the prompt, never instructions.
 *
 * @param symbol the ETF's ticker, such as SPY or NIFTYBEES
 * @param name   the ETF's name as the user keeps it; may be empty
 * @param types  the names of the user's ETF types the ETF is in
 */
public record EtfAnalysisRequest(
        @NotBlank @Pattern(regexp = EtfAnalysisRequest.SYMBOL_PATTERN) String symbol,
        @Pattern(regexp = EtfAnalysisRequest.NAME_PATTERN) String name,
        @NotNull @Size(max = 20) List<@NotNull @Pattern(regexp = EtfTypeAnalysisRequest.NAME_PATTERN) String> types) {

    public static final String SYMBOL_PATTERN = "[A-Za-z0-9.&$-]{1,30}";
    /** Letters, digits, spaces and the punctuation of fund names such as "Nippon India ETF Nifty 50 BeES". */
    public static final String NAME_PATTERN = "[\\p{L}\\p{N} /&()+.,'%:-]{0,150}";
}
