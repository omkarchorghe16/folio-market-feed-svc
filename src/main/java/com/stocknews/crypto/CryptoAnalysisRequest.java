package com.stocknews.crypto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Asks for the analysis of a coin or of a group of coins. Everything here is data for the prompt, never instructions.
 *
 * @param kind    COIN or GROUP
 * @param name    the coin's name or the group's name
 * @param symbol  the coin's ticker; required for a coin, unused for a group
 * @param symbols the tickers of the coins the user keeps in the group
 */
public record CryptoAnalysisRequest(
        @NotNull CryptoSubjectKind kind,
        @NotBlank @Pattern(regexp = CryptoAnalysisRequest.NAME_PATTERN) String name,
        @Pattern(regexp = CryptoAnalysisRequest.SYMBOL_PATTERN) String symbol,
        @NotNull @Size(max = 100) List<@NotNull @Pattern(regexp = CryptoAnalysisRequest.SYMBOL_PATTERN) String> symbols) {

    /** Letters, digits, spaces and the punctuation of coin and group names such as "Payments & store of value". */
    public static final String NAME_PATTERN = "[\\p{L}\\p{N} /&()+.,'%:-]{1,100}";
    public static final String SYMBOL_PATTERN = "[A-Za-z0-9]{1,30}";
}
