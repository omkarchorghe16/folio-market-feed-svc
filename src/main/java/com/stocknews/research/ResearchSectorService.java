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

/** The sector lists of the research page. An admin can add and remove sectors; they cannot be renamed. */
@Service
@RequiredArgsConstructor
public class ResearchSectorService {
    private final ResearchStore researchStore;
    private final ResearchNameChecker nameChecker;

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
        nameChecker.requireRealName(request.market(), name, null);
        researchStore.forgetRemoved(request.market(), name);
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

    /**
     * Removes a sector of one market with its industries and all their saved analyses, for every user. Admin only (checked by
     * {@code AdminOnlyFilter}).
     *
     * @throws ResourceNotFoundException when the market has no such sector
     */
    @Transactional
    public void deleteSector(SectorMarket market, Integer sectorId) {
        ResearchSector sector = researchStore.findSector(market, sectorId)
                .orElseThrow(() -> new ResourceNotFoundException("Sector not found: " + sectorId));
        researchStore.deleteSector(market, sector);
    }
}
