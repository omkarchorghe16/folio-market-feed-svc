package com.stocknews.dto;

import com.stocknews.model.AiProvider;

import java.util.List;

/** savedProviders are the providers with a saved analysis of the sector. */
public record ResearchSectorResponse(Integer id, String name, String description, boolean builtIn,
        List<AiProvider> savedProviders) {
}
