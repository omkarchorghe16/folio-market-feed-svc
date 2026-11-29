package com.stocknews.dto;

import com.stocknews.model.AiProvider;

import java.time.Instant;
import java.util.List;

/** Like ResearchSectorResponse, for an industry inside a sector. */
public record ResearchIndustryResponse(Integer id, String name, String description, boolean builtIn,
        List<AiProvider> savedProviders, Instant lastGeneratedAt) {
}
