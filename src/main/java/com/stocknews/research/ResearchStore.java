package com.stocknews.research;

import com.stocknews.ai.AiProvider;
import com.stocknews.ai.SavedAnalysis;
import com.stocknews.common.model.SectorMarket;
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
    private final RemovedResearchSectorRepository removedSectorRepository;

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

    /** The newest analyses of sectors, newest first; at most 40. */
    public List<? extends SectorAnalysis> findNewestAnalyses(SectorMarket market) {
        return market == SectorMarket.INDIA
                ? indiaSectorAnalysisRepository.findTop40ByOrderByGeneratedAtDesc()
                : usSectorAnalysisRepository.findTop40ByOrderByGeneratedAtDesc();
    }

    /** The newest analyses of industries, newest first; at most 40. */
    public List<? extends IndustryAnalysis> findNewestIndustryAnalyses(SectorMarket market) {
        return market == SectorMarket.INDIA
                ? indiaIndustryAnalysisRepository.findTop40ByOrderByGeneratedAtDesc()
                : usIndustryAnalysisRepository.findTop40ByOrderByGeneratedAtDesc();
    }

    public List<? extends ResearchIndustry> findIndustriesById(SectorMarket market, Collection<Integer> industryIds) {
        return market == SectorMarket.INDIA
                ? indiaResearchIndustryRepository.findAllById(industryIds)
                : usResearchIndustryRepository.findAllById(industryIds);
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
            indiaIndustryAnalysisRepository.deleteByIndustryIdAndProviderNot(target.industryId(), provider);
        } else if (target.isIndustry()) {
            UsIndustryAnalysis analysis = usIndustryAnalysisRepository
                    .findByIndustryIdAndProvider(target.industryId(), provider)
                    .orElseGet(UsIndustryAnalysis::new);
            analysis.setIndustryId(target.industryId());
            fill(analysis, provider, model, content, generatedAt);
            usIndustryAnalysisRepository.save(analysis);
            usIndustryAnalysisRepository.deleteByIndustryIdAndProviderNot(target.industryId(), provider);
        } else if (isIndia) {
            IndiaSectorAnalysis analysis = indiaSectorAnalysisRepository
                    .findBySectorIdAndProvider(target.sectorId(), provider).orElseGet(IndiaSectorAnalysis::new);
            analysis.setSectorId(target.sectorId());
            fill(analysis, provider, model, content, generatedAt);
            indiaSectorAnalysisRepository.save(analysis);
            indiaSectorAnalysisRepository.deleteBySectorIdAndProviderNot(target.sectorId(), provider);
        } else {
            UsSectorAnalysis analysis = usSectorAnalysisRepository
                    .findBySectorIdAndProvider(target.sectorId(), provider).orElseGet(UsSectorAnalysis::new);
            analysis.setSectorId(target.sectorId());
            fill(analysis, provider, model, content, generatedAt);
            usSectorAnalysisRepository.save(analysis);
            usSectorAnalysisRepository.deleteBySectorIdAndProviderNot(target.sectorId(), provider);
        }
    }

    private static void fill(SavedAnalysis analysis, AiProvider provider, String model, String content,
            Instant generatedAt) {
        analysis.setProvider(provider);
        analysis.setModel(model);
        analysis.setContent(content);
        analysis.setGeneratedAt(generatedAt);
    }

    /**
     * Removes the sector with its industries and every saved analysis of the sector and of its industries. A built-in sector
     * is also recorded as removed, so the start-up seeder does not add it again.
     */
    @Transactional
    public void deleteSector(SectorMarket market, ResearchSector sector) {
        Integer sectorId = sector.getId();
        List<Integer> industryIds = findIndustries(market, sectorId).stream().map(ResearchIndustry::getId).toList();
        if (market == SectorMarket.INDIA) {
            if (!industryIds.isEmpty()) {
                indiaIndustryAnalysisRepository.deleteAll(indiaIndustryAnalysisRepository.findByIndustryIdIn(industryIds));
                indiaResearchIndustryRepository.deleteAll(indiaResearchIndustryRepository.findBySectorIdOrderByNameAsc(sectorId));
            }
            indiaSectorAnalysisRepository.deleteAll(indiaSectorAnalysisRepository.findBySectorId(sectorId));
            indiaResearchSectorRepository.deleteById(sectorId);
        } else {
            if (!industryIds.isEmpty()) {
                usIndustryAnalysisRepository.deleteAll(usIndustryAnalysisRepository.findByIndustryIdIn(industryIds));
                usResearchIndustryRepository.deleteAll(usResearchIndustryRepository.findBySectorIdOrderByNameAsc(sectorId));
            }
            usSectorAnalysisRepository.deleteAll(usSectorAnalysisRepository.findBySectorId(sectorId));
            usResearchSectorRepository.deleteById(sectorId);
        }
        if (sector.isBuiltIn() && !removedSectorRepository.existsByMarketAndKey(market, removedKey(sector.getName()))) {
            removedSectorRepository.save(new RemovedResearchSector(market, removedKey(sector.getName())));
        }
    }

    /** True for a built-in sector an admin removed. */
    @Transactional(readOnly = true)
    public boolean wasRemoved(SectorMarket market, String name) {
        return removedSectorRepository.existsByMarketAndKey(market, removedKey(name));
    }

    /** An admin adding a removed sector again takes it off the removed list. */
    @Transactional
    public void forgetRemoved(SectorMarket market, String name) {
        removedSectorRepository.deleteByMarketAndKey(market, removedKey(name));
    }

    private static String removedKey(String name) {
        return name.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
