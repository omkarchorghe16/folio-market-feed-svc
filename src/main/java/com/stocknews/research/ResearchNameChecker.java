package com.stocknews.research;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.ai.AiMetrics;
import com.stocknews.ai.AiApiCall;
import com.stocknews.ai.AiApiCallRepository;
import com.stocknews.ai.AiProviderException;
import com.stocknews.ai.SectorAnalysisAnswer;
import com.stocknews.ai.SectorAnalysisClient;
import com.stocknews.ai.SectorAnalysisPrompt;
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.common.model.SectorMarket;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

/**
 * Asks an AI provider, with a very small question, whether a name an admin typed is a real economic sector or industry
 * before it is saved, so a name such as "ABCDXYZ" is refused instead of getting a full analysis prompt later. Gemini is asked
 * first, then Groq. When no provider can answer the name is not saved: nobody can tell whether it is real.
 */
@Component
@Slf4j
public class ResearchNameChecker {
    private static final String RULES = """
            You check names for a stock research app. Decide whether the given text is a real economic sector, industry or \
            investment theme that listed companies are grouped under, such as Banking, Semiconductors, Aerospace and Defence, \
            Renewable Energy or Specialty Chemicals. Answer valid=false for random letters, gibberish, a single company or \
            person name, a stock ticker, a sentence, or anything that is not a business sector or industry. Give the reason \
            in at most 20 words, in plain words, as advice to the person who typed it.""";
    private static final String SCHEMA = """
            {"type":"object","additionalProperties":false,
             "properties":{"valid":{"type":"boolean"},"reason":{"type":"string"}},
             "required":["valid","reason"]}""";

    private final List<SectorAnalysisClient> clients;
    private final AiApiCallRepository aiApiCallRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public ResearchNameChecker(List<SectorAnalysisClient> clients, AiApiCallRepository aiApiCallRepository,
                               ObjectMapper objectMapper) {
        this(clients, aiApiCallRepository, objectMapper, Clock.systemUTC());
    }

    ResearchNameChecker(List<SectorAnalysisClient> clients, AiApiCallRepository aiApiCallRepository,
                        ObjectMapper objectMapper, Clock clock) {
        this.clients = List.copyOf(clients);
        this.aiApiCallRepository = aiApiCallRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * @param sectorName the sector the industry belongs to, or null when the name is a sector
     * @throws ResearchRejectedException 422 when the name is not a real sector or industry, 503 when no provider could check
     */
    public void requireRealName(SectorMarket market, String name, String sectorName) {
        String kind = sectorName == null ? "sector" : "industry of the " + sectorName + " sector";
        String where = market == SectorMarket.INDIA ? "India" : "the US";
        String request = "Name: \"" + name + "\"\nWanted: a " + kind + " of the stock market of " + where + ".";
        List<String> failures = new ArrayList<>();
        for (SectorAnalysisClient client : clients) {
            if (!client.isConfigured()) {
                continue;
            }
            try {
                aiApiCallRepository.save(new AiApiCall(client.provider(), clock.instant()));
                SectorAnalysisPrompt prompt = new SectorAnalysisPrompt(RULES, "", request, objectMapper.readTree(SCHEMA));
                SectorAnalysisAnswer answer = AiMetrics.as("name_check", () -> client.fetchAnalysis(prompt));
                JsonNode verdict = objectMapper.readTree(answer.json());
                if (!verdict.hasNonNull("valid")) {
                    failures.add(client.provider() + " gave no verdict");
                    continue;
                }
                if (!verdict.get("valid").asBoolean()) {
                    String reason = verdict.path("reason").asText("").trim();
                    throw new ResearchRejectedException(HttpStatus.UNPROCESSABLE_ENTITY, "\"" + name
                            + "\" is not a recognised " + (sectorName == null ? "sector" : "industry")
                            + ", so it was not added." + (reason.isEmpty() ? "" : " " + reason));
                }
                return;
            } catch (AiProviderException exception) {
                failures.add(client.provider() + ": " + exception.getMessage());
                log.warn("Name check failed: provider={} reason={}", client.provider(), exception.getMessage());
            } catch (JsonProcessingException exception) {
                failures.add(client.provider() + " gave an unreadable answer");
            }
        }
        throw new ResearchRejectedException(HttpStatus.SERVICE_UNAVAILABLE,
                "\"" + name + "\" could not be checked right now, so it was not added. Try again in a moment"
                        + (failures.isEmpty() ? " (no AI provider is set up)." : " (" + String.join("; ", failures) + ")."));
    }
}
