package com.stocknews.dto;

import com.stocknews.model.AiProvider;

import java.time.Instant;
import java.util.List;

/**
 * savedProviders are the providers with a saved analysis of the sector; lastGeneratedAt is when the newest of those
 * was written, or null.
 */
public record ResearchSectorResponse(Integer id, String name, String description, boolean builtIn,
        List<AiProvider> savedProviders, Instant lastGeneratedAt) {
}
