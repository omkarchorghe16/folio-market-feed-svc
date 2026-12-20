package com.stocknews.research;

import com.stocknews.common.exception.DuplicateResourceException;
import com.stocknews.common.exception.ResourceNotFoundException;
import com.stocknews.common.model.SectorMarket;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The industries of each research sector. Industries can be added, never changed or removed. */
@Service
@RequiredArgsConstructor
public class ResearchIndustryService {
    private final ResearchStore researchStore;
    private final ResearchNameChecker nameChecker;

    /** A to Z. */
    @Transactional(readOnly = true)
    public List<ResearchIndustryResponse> listIndustries(Integer sectorId, SectorMarket market) {
        requireSector(sectorId, market);
        List<? extends ResearchIndustry> industries = researchStore.findIndustries(market, sectorId);
        Map<Integer, List<IndustryAnalysis>> analysesByIndustryId = researchStore
                .findIndustryAnalyses(market, industries.stream().map(ResearchIndustry::getId).toList()).stream()
                .collect(Collectors.groupingBy(IndustryAnalysis::getIndustryId));
        return industries.stream()
                .map(industry -> toResponse(industry,
                        analysesByIndustryId.getOrDefault(industry.getId(), List.of())))
                .toList();
    }

    @Transactional
    public ResearchIndustryResponse createIndustry(Integer sectorId, ResearchIndustryRequest request) {
        requireSector(sectorId, request.market());
        String name = request.name().trim().replaceAll("\\s+", " ");
        boolean exists = researchStore.findIndustries(request.market(), sectorId).stream()
                .anyMatch(industry -> industry.getName().equalsIgnoreCase(name));
        if (exists) {
            throw new DuplicateResourceException("Industry already exists: " + name);
        }
        nameChecker.requireRealName(request.market(), name,
                researchStore.findSector(request.market(), sectorId).map(ResearchSector::getName).orElse(null));
        String description = request.description() == null || request.description().isBlank()
                ? null : request.description().trim();
        return toResponse(
                researchStore.addIndustry(request.market(), sectorId, name, description, false), List.of());
    }

    private void requireSector(Integer sectorId, SectorMarket market) {
        if (researchStore.findSector(market, sectorId).isEmpty()) {
            throw new ResourceNotFoundException("Sector not found: " + sectorId);
        }
    }

    private static ResearchIndustryResponse toResponse(ResearchIndustry industry, List<IndustryAnalysis> analyses) {
        return new ResearchIndustryResponse(industry.getId(), industry.getName(), industry.getDescription(),
                industry.isBuiltIn(), analyses.stream().map(IndustryAnalysis::getProvider).sorted().toList(),
                analyses.stream().map(IndustryAnalysis::getGeneratedAt).max(Comparator.naturalOrder()).orElse(null));
    }
}
