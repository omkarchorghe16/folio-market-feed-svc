package com.stocknews.latest;

import com.stocknews.ai.SavedAnalysis;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.crypto.CryptoAnalysis;
import com.stocknews.crypto.CryptoAnalysisRepository;
import com.stocknews.etf.EtfAnalysis;
import com.stocknews.etf.EtfAnalysisRepository;
import com.stocknews.etf.EtfTypeAnalysis;
import com.stocknews.etf.EtfTypeAnalysisRepository;
import com.stocknews.ipo.IpoAnalysis;
import com.stocknews.ipo.IpoAnalysisRepository;
import com.stocknews.latest.LatestAnalysis.Kind;
import com.stocknews.research.IndustryAnalysis;
import com.stocknews.research.ResearchIndustry;
import com.stocknews.research.ResearchSector;
import com.stocknews.research.ResearchStore;
import com.stocknews.research.SectorAnalysis;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The newest saved analyses of a page, in short. Reads the saved rows only. */
@Service
@Slf4j
public class LatestAnalysisService {
    private static final String COIN_PREFIX = "coin:";

    /** The parts every kind of analysis shares; a sector keeps its verdict in its outlook. */
    private record Headline(String summary, Verdict verdict, Outlook outlook) {
    }

    private record Verdict(String attractiveness, String riskLevel) {
    }

    private record Outlook(Verdict verdict) {
    }

    private final EtfTypeAnalysisRepository etfTypeAnalysisRepository;
    private final EtfAnalysisRepository etfAnalysisRepository;
    private final CryptoAnalysisRepository cryptoAnalysisRepository;
    private final IpoAnalysisRepository ipoAnalysisRepository;
    private final ResearchStore researchStore;
    private final ObjectReader headlineReader;

    public LatestAnalysisService(EtfTypeAnalysisRepository etfTypeAnalysisRepository,
            EtfAnalysisRepository etfAnalysisRepository, CryptoAnalysisRepository cryptoAnalysisRepository,
            IpoAnalysisRepository ipoAnalysisRepository, ResearchStore researchStore, ObjectMapper objectMapper) {
        this.etfTypeAnalysisRepository = etfTypeAnalysisRepository;
        this.etfAnalysisRepository = etfAnalysisRepository;
        this.cryptoAnalysisRepository = cryptoAnalysisRepository;
        this.ipoAnalysisRepository = ipoAnalysisRepository;
        this.researchStore = researchStore;
        this.headlineReader = objectMapper.readerFor(Headline.class)
                .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /** Newest first. A subject that two providers wrote about is listed once, with the newer analysis. */
    public List<LatestAnalysis> listLatestAnalyses(AnalysisArea area, SectorMarket market, int limit) {
        Set<String> seen = new HashSet<>();
        return findNewest(area, market)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(LatestAnalysis::generatedAt).reversed())
                .filter(analysis -> seen.add(analysis.kind() + ":" + analysis.key()))
                .limit(limit)
                .toList();
    }

    private Stream<LatestAnalysis> findNewest(AnalysisArea area, SectorMarket market) {
        return switch (area) {
            case ETFS -> Stream.concat(
                    etfTypeAnalysisRepository.findTop40ByMarketOrderByGeneratedAtDesc(market).stream().map(this::ofEtfType),
                    etfAnalysisRepository.findTop40ByMarketOrderByGeneratedAtDesc(market).stream().map(this::ofEtf));
            case CRYPTO -> cryptoAnalysisRepository.findTop40ByOrderByGeneratedAtDesc().stream().map(this::ofCrypto);
            case IPOS -> ipoAnalysisRepository.findTop40ByMarketOrderByGeneratedAtDesc(market).stream().map(this::ofIpo);
            case SECTORS -> findSectorAnalyses(market);
        };
    }

    private LatestAnalysis ofEtfType(EtfTypeAnalysis analysis) {
        return toLatest(Kind.ETF_TYPE, analysis.getTypeName(), analysis.getTypeName(), null, analysis);
    }

    private LatestAnalysis ofEtf(EtfAnalysis analysis) {
        return toLatest(Kind.ETF, analysis.getSymbol(), analysis.getEtfName(), null, analysis);
    }

    private LatestAnalysis ofCrypto(CryptoAnalysis analysis) {
        String subject = analysis.getSubjectKey();
        return subject.startsWith(COIN_PREFIX)
                ? toLatest(Kind.COIN, subject.substring(COIN_PREFIX.length()), analysis.getSubjectName(), null, analysis)
                : toLatest(Kind.GROUP, analysis.getSubjectName(), analysis.getSubjectName(), null, analysis);
    }

    private LatestAnalysis ofIpo(IpoAnalysis analysis) {
        return toLatest(Kind.IPO, analysis.getIpoKey(), null, null, analysis);
    }

    /** An analysis whose sector or industry was removed is left out. */
    private Stream<LatestAnalysis> findSectorAnalyses(SectorMarket market) {
        Map<Integer, ResearchSector> sectors = researchStore.findSectors(market).stream()
                .collect(Collectors.toMap(ResearchSector::getId, Function.identity()));
        List<? extends IndustryAnalysis> ofIndustries = researchStore.findNewestIndustryAnalyses(market);
        Map<Integer, ResearchIndustry> industries = researchStore
                .findIndustriesById(market, ofIndustries.stream().map(IndustryAnalysis::getIndustryId).distinct().toList())
                .stream().collect(Collectors.toMap(ResearchIndustry::getId, Function.identity()));
        return Stream.concat(
                researchStore.findNewestAnalyses(market).stream()
                        .map(analysis -> ofSector(analysis, sectors.get(analysis.getSectorId()))),
                ofIndustries.stream().map(analysis -> {
                    ResearchIndustry industry = industries.get(analysis.getIndustryId());
                    return ofIndustry(analysis, industry, industry == null ? null : sectors.get(industry.getSectorId()));
                }));
    }

    private LatestAnalysis ofSector(SectorAnalysis analysis, ResearchSector sector) {
        return sector == null ? null
                : toLatest(Kind.SECTOR, sector.getId().toString(), sector.getName(), null, analysis);
    }

    private LatestAnalysis ofIndustry(IndustryAnalysis analysis, ResearchIndustry industry, ResearchSector sector) {
        return sector == null ? null
                : toLatest(Kind.INDUSTRY, industry.getId().toString(), industry.getName(), sector, analysis);
    }

    /** Null for a saved row that can no longer be read. */
    private LatestAnalysis toLatest(Kind kind, String key, String name, ResearchSector sector, SavedAnalysis analysis) {
        try {
            Headline headline = headlineReader.readValue(analysis.getContent());
            Verdict verdict = headline.verdict() == null && headline.outlook() != null
                    ? headline.outlook().verdict() : headline.verdict();
            return new LatestAnalysis(kind, key, name, sector == null ? null : sector.getId(),
                    sector == null ? null : sector.getName(), analysis.getProvider(), analysis.getGeneratedAt(),
                    verdict == null ? null : verdict.attractiveness(), verdict == null ? null : verdict.riskLevel(),
                    headline.summary());
        } catch (JacksonException exception) {
            log.warn("Unreadable saved analysis left out: kind={} analysisId={}", kind, analysis.getId());
            return null;
        }
    }
}
