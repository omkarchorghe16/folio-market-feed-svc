package com.stocknews.research;

import com.stocknews.model.AiProvider;
import com.stocknews.model.IndiaIndustryAnalysis;
import com.stocknews.model.IndiaResearchIndustry;
import com.stocknews.model.IndustryAnalysis;
import com.stocknews.model.ResearchIndustry;
import com.stocknews.model.SavedAnalysis;
import com.stocknews.model.UsIndustryAnalysis;
import com.stocknews.model.UsResearchIndustry;
import com.stocknews.repository.IndiaIndustryAnalysisRepository;
import com.stocknews.repository.IndiaResearchIndustryRepository;
import com.stocknews.repository.UsIndustryAnalysisRepository;
import com.stocknews.repository.UsResearchIndustryRepository;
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
import java.util.Collection;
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
    private final UsResearchIndustryRepository usResearchIndustryRepository;
    private final IndiaResearchIndustryRepository indiaResearchIndustryRepository;
    private final UsIndustryAnalysisRepository usIndustryAnalysisRepository;
    private final IndiaIndustryAnalysisRepository indiaIndustryAnalysisRepository;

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

    /** A to Z. */
    public List<? extends ResearchIndustry> findIndustries(SectorMarket market, Integer sectorId) {
        return market == SectorMarket.INDIA
                ? indiaResearchIndustryRepository.findBySectorIdOrderByNameAsc(sectorId)
                : usResearchIndustryRepository.findBySectorIdOrderByNameAsc(sectorId);
    }

    public ResearchIndustry addIndustry(SectorMarket market, Integer sectorId, String name, String description,
            boolean builtIn) {
        ResearchIndustry industry =
                market == SectorMarket.INDIA ? new IndiaResearchIndustry() : new UsResearchIndustry();
        industry.setSectorId(sectorId);
        industry.setName(name);
        industry.setDescription(description);
        industry.setBuiltIn(builtIn);
        return industry instanceof IndiaResearchIndustry indiaIndustry
                ? indiaResearchIndustryRepository.save(indiaIndustry)
                : usResearchIndustryRepository.save((UsResearchIndustry) industry);
    }

    public List<? extends IndustryAnalysis> findIndustryAnalyses(SectorMarket market,
            Collection<Integer> industryIds) {
        return market == SectorMarket.INDIA
                ? indiaIndustryAnalysisRepository.findByIndustryIdIn(industryIds)
                : usIndustryAnalysisRepository.findByIndustryIdIn(industryIds);
    }

    /** The saved analyses of the sector, or of the industry. */
    public List<? extends SavedAnalysis> findSavedAnalyses(AnalysisTarget target) {
        if (!target.isIndustry()) {
            return findAnalyses(target.market(), target.sectorId());
        }
        return target.market() == SectorMarket.INDIA
                ? indiaIndustryAnalysisRepository.findByIndustryId(target.industryId())
                : usIndustryAnalysisRepository.findByIndustryId(target.industryId());
    }

    /** Replaces the provider's saved analysis of the target, or adds the first one. */
    @Transactional
    public void saveAnalysis(AnalysisTarget target, AiProvider provider, String model, String content,
            Instant generatedAt) {
        boolean isIndia = target.market() == SectorMarket.INDIA;
        if (target.isIndustry() && isIndia) {
            IndiaIndustryAnalysis analysis = indiaIndustryAnalysisRepository
                    .findByIndustryIdAndProvider(target.industryId(), provider)
                    .orElseGet(IndiaIndustryAnalysis::new);
            analysis.setIndustryId(target.industryId());
            fill(analysis, provider, model, content, generatedAt);
            indiaIndustryAnalysisRepository.save(analysis);
        } else if (target.isIndustry()) {
            UsIndustryAnalysis analysis = usIndustryAnalysisRepository
                    .findByIndustryIdAndProvider(target.industryId(), provider)
                    .orElseGet(UsIndustryAnalysis::new);
            analysis.setIndustryId(target.industryId());
            fill(analysis, provider, model, content, generatedAt);
            usIndustryAnalysisRepository.save(analysis);
        } else if (isIndia) {
            IndiaSectorAnalysis analysis = indiaSectorAnalysisRepository
                    .findBySectorIdAndProvider(target.sectorId(), provider).orElseGet(IndiaSectorAnalysis::new);
            analysis.setSectorId(target.sectorId());
            fill(analysis, provider, model, content, generatedAt);
            indiaSectorAnalysisRepository.save(analysis);
        } else {
            UsSectorAnalysis analysis = usSectorAnalysisRepository
                    .findBySectorIdAndProvider(target.sectorId(), provider).orElseGet(UsSectorAnalysis::new);
            analysis.setSectorId(target.sectorId());
            fill(analysis, provider, model, content, generatedAt);
            usSectorAnalysisRepository.save(analysis);
        }
    }

    private static void fill(SavedAnalysis analysis, AiProvider provider, String model, String content,
            Instant generatedAt) {
        analysis.setProvider(provider);
        analysis.setModel(model);
        analysis.setContent(content);
        analysis.setGeneratedAt(generatedAt);
    }
}
