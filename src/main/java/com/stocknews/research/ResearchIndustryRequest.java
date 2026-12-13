package com.stocknews.research;

import com.stocknews.common.model.SectorMarket;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The name and description become part of the question to the AI, so their length and characters are limited. */
public record ResearchIndustryRequest(
        @NotNull(message = "market is required")
        SectorMarket market,
        @NotBlank(message = "name is required")
        @Size(max = 80, message = "name must be at most 80 characters")
        @Pattern(regexp = "[\\p{L}\\p{N} &/+.,'()-]*", message = "name has characters that are not allowed")
        String name,
        @Size(max = 300, message = "description must be at most 300 characters")
        @Pattern(regexp = "[^\\p{Cntrl}]*", message = "description must be one line")
        String description) {
}
