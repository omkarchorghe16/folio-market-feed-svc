package com.stocknews.research;

import com.stocknews.model.AiProvider;
import com.stocknews.model.IndiaResearchSector;
import com.stocknews.model.IndiaSectorAnalysis;
import com.stocknews.model.ResearchSector;
import com.stocknews.model.SectorAnalysis;
import com.stocknews.model.SectorMarket;
import com.stocknews.model.UsResearchSector;
import com.stocknews.model.UsSectorAnalysis;
import com.stocknews.repository.IndiaResearchSectorRepository;
import com.stocknews.repository.IndiaSectorAnalysisRepository;
import com.stocknews.repository.UsResearchSectorRepository;
import com.stocknews.repository.UsSectorAnalysisRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Picks a market's research tables, so the services have one way to read and write both. */
@Component
@RequiredArgsConstructor
public class ResearchStore {
    private final UsResearchSectorRepository usResearchSectorRepository;
    private final IndiaResearchSectorRepository indiaResearchSectorRepository;
    private final UsSectorAnalysisRepository usSectorAnalysisRepository;
    private final IndiaSectorAnalysisRepository indiaSectorAnalysisRepository;

    /** A to Z. */
    public List<? extends ResearchSector> findSectors(SectorMarket market) {
        return market == SectorMarket.INDIA
                ? indiaResearchSectorRepository.findAllByOrderByNameAsc()
                : usResearchSectorRepository.findAllByOrderByNameAsc();
    }

    public Optional<ResearchSector> findSector(SectorMarket market, Integer sectorId) {
        return market == SectorMarket.INDIA
                ? indiaResearchSectorRepository.findById(sectorId).map(ResearchSector.class::cast)
                : usResearchSectorRepository.findById(sectorId).map(ResearchSector.class::cast);
    }

    public boolean sectorExists(SectorMarket market, String name) {
        return market == SectorMarket.INDIA
                ? indiaResearchSectorRepository.existsByNameIgnoreCase(name)
                : usResearchSectorRepository.existsByNameIgnoreCase(name);
    }

    public ResearchSector addSector(SectorMarket market, String name, String description, boolean builtIn) {
        ResearchSector sector = market == SectorMarket.INDIA ? new IndiaResearchSector() : new UsResearchSector();
        sector.setName(name);
        sector.setDescription(description);
        sector.setBuiltIn(builtIn);
        return sector instanceof IndiaResearchSector indiaSector
                ? indiaResearchSectorRepository.save(indiaSector)
                : usResearchSectorRepository.save((UsResearchSector) sector);
    }

    public List<? extends SectorAnalysis> findAllAnalyses(SectorMarket market) {
        return market == SectorMarket.INDIA
                ? indiaSectorAnalysisRepository.findAll()
                : usSectorAnalysisRepository.findAll();
    }

    public List<? extends SectorAnalysis> findAnalyses(SectorMarket market, Integer sectorId) {
        return market == SectorMarket.INDIA
                ? indiaSectorAnalysisRepository.findBySectorId(sectorId)
                : usSectorAnalysisRepository.findBySectorId(sectorId);
    }

    /** Replaces the provider's saved analysis of the sector, or adds the first one. */
    @Transactional
    public void saveAnalysis(SectorMarket market, Integer sectorId, AiProvider provider, String model,
            String content, Instant generatedAt) {
        if (market == SectorMarket.INDIA) {
            IndiaSectorAnalysis analysis = indiaSectorAnalysisRepository
                    .findBySectorIdAndProvider(sectorId, provider).orElseGet(IndiaSectorAnalysis::new);
            fill(analysis, sectorId, provider, model, content, generatedAt);
            indiaSectorAnalysisRepository.save(analysis);
        } else {
            UsSectorAnalysis analysis = usSectorAnalysisRepository
                    .findBySectorIdAndProvider(sectorId, provider).orElseGet(UsSectorAnalysis::new);
            fill(analysis, sectorId, provider, model, content, generatedAt);
            usSectorAnalysisRepository.save(analysis);
        }
    }

    private static void fill(SectorAnalysis analysis, Integer sectorId, AiProvider provider, String model,
            String content, Instant generatedAt) {
        analysis.setSectorId(sectorId);
        analysis.setProvider(provider);
        analysis.setModel(model);
        analysis.setContent(content);
        analysis.setGeneratedAt(generatedAt);
    }
}
