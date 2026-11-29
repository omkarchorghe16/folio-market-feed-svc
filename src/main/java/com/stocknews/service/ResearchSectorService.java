package com.stocknews.service;

import com.stocknews.dto.ResearchSectorRequest;
import com.stocknews.dto.ResearchSectorResponse;
import com.stocknews.exception.DuplicateResourceException;
import com.stocknews.model.ResearchSector;
import com.stocknews.model.SectorAnalysis;
import com.stocknews.model.SectorMarket;
import com.stocknews.research.ResearchStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The sector lists of the research page. Sectors can be added, never changed or removed. */
@Service
@RequiredArgsConstructor
public class ResearchSectorService {
    private final ResearchStore researchStore;

    /** A to Z. */
    @Transactional(readOnly = true)
    public List<ResearchSectorResponse> listSectors(SectorMarket market) {
        Map<Integer, List<SectorAnalysis>> analysesBySectorId = researchStore.findAllAnalyses(market).stream()
                .collect(Collectors.groupingBy(SectorAnalysis::getSectorId));
        return researchStore.findSectors(market).stream()
                .map(sector -> toResponse(sector, analysesBySectorId.getOrDefault(sector.getId(), List.of())))
                .toList();
    }

    @Transactional
    public ResearchSectorResponse createSector(ResearchSectorRequest request) {
        String name = request.name().trim().replaceAll("\\s+", " ");
        if (researchStore.sectorExists(request.market(), name)) {
            throw new DuplicateResourceException("Sector already exists: " + name);
        }
        String description = request.description() == null || request.description().isBlank()
                ? null : request.description().trim();
        return toResponse(researchStore.addSector(request.market(), name, description, false), List.of());
    }

    private static ResearchSectorResponse toResponse(ResearchSector sector,
            List<? extends SectorAnalysis> analyses) {
        return new ResearchSectorResponse(sector.getId(), sector.getName(), sector.getDescription(),
                sector.isBuiltIn(), analyses.stream().map(SectorAnalysis::getProvider).sorted().toList(),
                analyses.stream().map(SectorAnalysis::getGeneratedAt).max(Comparator.naturalOrder()).orElse(null));
    }
}
