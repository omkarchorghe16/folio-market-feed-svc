package com.stocknews.etf;

import com.stocknews.ai.AiProviderChoice;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.AiRequestRunner;
import com.stocknews.ai.SavedAnalysis;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.etf.EtfAnalysisContent.Weight;
import com.stocknews.etf.EtfSplitDtos.EtfName;
import com.stocknews.etf.EtfSplitDtos.EtfSplitRow;
import com.stocknews.etf.EtfSplitDtos.EtfSplitSource;
import com.stocknews.etf.EtfSplitDtos.EtfSplitsResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * How ETFs are spread over company sizes and sectors, for those whose companies no public report lists. Reading costs nothing:
 * it takes the saved estimate, or else works it out from the saved analysis of the ETF.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EtfSplitService {
    private final EtfSplitRepository repository;
    private final EtfAnalysisRepository analysisRepository;
    private final EtfSplitPromptFactory promptFactory;
    private final AiRequestRunner aiRequestRunner;
    private final ObjectMapper objectMapper;

    record Answer(List<AnsweredEtf> etfs) {
    }

    record AnsweredEtf(String symbol, boolean isKnown, List<Weight> sizes, List<Weight> sectors) {
    }

    private record Written(String model, SectorAnalysisClient client, Map<String, EtfSplitContent> splits) {
    }

    public EtfSplitsResponse getSplits(SectorMarket market, List<String> requested) {
        List<String> symbols = requested.stream().map(EtfSplitService::normalize).distinct().toList();
        Map<String, EtfSplitRow> rows = new HashMap<>();
        analysisRepository.findByMarketAndSymbolIn(market, symbols).stream()
                .sorted(Comparator.comparing(SavedAnalysis::getGeneratedAt))
                .forEach(analysis -> readAnalysis(analysis).ifPresent(content ->
                        rows.put(analysis.getSymbol(), toRow(analysis.getSymbol(), EtfSplitSource.ANALYSIS, analysis, content))));
        repository.findByMarketAndSymbolIn(market, symbols).forEach(split -> rows.put(split.getSymbol(),
                toRow(split.getSymbol(), EtfSplitSource.SPLIT, split, objectMapper.readValue(split.getContent(), EtfSplitContent.class))));
        return new EtfSplitsResponse(symbols.stream().map(rows::get).filter(Objects::nonNull).toList());
    }

    /** Asks for all of them in one request and saves what the AI knows. An ETF it does not know keeps what is saved. */
    public EtfSplitsResponse requestSplits(SectorMarket market, List<EtfName> requested, AiProviderChoice choice) {
        List<EtfName> etfs = List.copyOf(requested.stream().map(etf -> new EtfName(normalize(etf.symbol()), etf.name()))
                .collect(Collectors.toMap(EtfName::symbol, Function.identity(), (first, second) -> first, LinkedHashMap::new))
                .values());
        List<String> symbols = etfs.stream().map(EtfName::symbol).toList();
        Written written = aiRequestRunner.ask(choice, "etf-split", client -> Optional.empty(), client -> {
            SectorAnalysisAnswer answer = client.fetchAnalysis(promptFactory.createPrompt(market, etfs));
            return new Written(answer.model(), client, parse(answer.json(), symbols));
        });
        save(market, symbols, written);
        log.info("Estimated ETF splits: provider={} model={} market={} asked={} known={}", written.client().provider(),
                written.model(), market, symbols.size(), written.splits().size());
        return getSplits(market, symbols);
    }

    private void save(SectorMarket market, List<String> symbols, Written written) {
        Map<String, EtfSplit> saved = repository.findByMarketAndSymbolIn(market, symbols).stream()
                .collect(Collectors.toMap(EtfSplit::getSymbol, Function.identity()));
        Instant now = Instant.now();
        repository.saveAll(written.splits().entrySet().stream().map(entry -> {
            EtfSplit split = saved.getOrDefault(entry.getKey(), new EtfSplit());
            split.setMarket(market);
            split.setSymbol(entry.getKey());
            split.setProvider(written.client().provider());
            split.setModel(written.model());
            split.setContent(objectMapper.writeValueAsString(entry.getValue()));
            split.setGeneratedAt(now);
            return split;
        }).toList());
    }

    private Map<String, EtfSplitContent> parse(String json, List<String> asked) {
        Answer answer;
        try {
            answer = objectMapper.readerFor(Answer.class).without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(json);
        } catch (JacksonException exception) {
            throw new AiProviderException("The AI answer was not a list of ETFs");
        }
        if (answer == null || answer.etfs() == null) {
            throw new AiProviderException("The AI answer was not a list of ETFs");
        }
        Map<String, EtfSplitContent> splits = new HashMap<>();
        for (AnsweredEtf etf : answer.etfs()) {
            if (etf != null && etf.isKnown() && etf.symbol() != null && asked.contains(normalize(etf.symbol()))) {
                EtfSplitContent.of(etf.sizes(), etf.sectors()).ifPresent(content -> splits.put(normalize(etf.symbol()), content));
            }
        }
        return splits;
    }

    private Optional<EtfSplitContent> readAnalysis(EtfAnalysis analysis) {
        try {
            return EtfSplitContent.of(objectMapper.readValue(analysis.getContent(), EtfAnalysisContent.class));
        } catch (JacksonException exception) {
            log.warn("Saved ETF analysis not readable: market={} symbol={}", analysis.getMarket(), analysis.getSymbol());
            return Optional.empty();
        }
    }

    private static EtfSplitRow toRow(String symbol, EtfSplitSource source, SavedAnalysis saved, EtfSplitContent content) {
        return new EtfSplitRow(symbol, source, saved.getProvider(), saved.getGeneratedAt(), content.sizes(), content.sectors());
    }

    private static String normalize(String symbol) {
        return symbol.strip().toUpperCase(Locale.ROOT);
    }
}
