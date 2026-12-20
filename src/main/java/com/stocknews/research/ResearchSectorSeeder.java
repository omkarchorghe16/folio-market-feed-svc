package com.stocknews.research;

import com.stocknews.common.model.SectorMarket;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Adds the missing sectors and industries of the starter lists at startup. It never changes or removes a saved one, and skips a built-in sector an admin removed.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ResearchSectorSeeder implements ApplicationRunner {
    private final ResearchStore researchStore;
    private final ObjectMapper objectMapper;

    record SeedSector(String name, String description) {
    }

    @Override
    public void run(ApplicationArguments arguments) throws IOException {
        seed(SectorMarket.US, "research/catalog/us-sectors.json");
        seed(SectorMarket.INDIA, "research/catalog/india-sectors.json");
        seedIndustries(SectorMarket.US, "research/catalog/us-industries.json");
        seedIndustries(SectorMarket.INDIA, "research/catalog/india-industries.json");
    }

    /** A market's own list of a sector replaces the common one. */
    private void seedIndustries(SectorMarket market, String marketPath) throws IOException {
        Map<String, List<String>> industriesBySector = new HashMap<>(readIndustries("research/catalog/common-industries.json"));
        industriesBySector.putAll(readIndustries(marketPath));
        int added = 0;
        for (ResearchSector sector : researchStore.findSectors(market)) {
            Set<String> saved = researchStore.findIndustries(market, sector.getId()).stream()
                    .map(industry -> industry.getName().toLowerCase(Locale.ROOT))
                    .collect(Collectors.toSet());
            for (String name : industriesBySector.getOrDefault(sector.getName(), List.of())) {
                if (!saved.contains(name.toLowerCase(Locale.ROOT))) {
                    researchStore.addIndustry(market, sector.getId(), name, null, true);
                    added++;
                }
            }
        }
        if (added > 0) {
            log.info("Added {} research industries: market={}", added, market);
        }
    }

    private Map<String, List<String>> readIndustries(String path) throws IOException {
        try (InputStream stream = new ClassPathResource(path).getInputStream()) {
            return objectMapper.readValue(stream, new TypeReference<>() {
            });
        }
    }

    private void seed(SectorMarket market, String path) throws IOException {
        List<SeedSector> sectors;
        try (InputStream stream = new ClassPathResource(path).getInputStream()) {
            sectors = objectMapper.readValue(stream, new TypeReference<>() {
            });
        }
        int added = 0;
        for (SeedSector sector : sectors) {
            if (!researchStore.sectorExists(market, sector.name()) && !researchStore.wasRemoved(market, sector.name())) {
                researchStore.addSector(market, sector.name(), sector.description(), true);
                added++;
            }
        }
        if (added > 0) {
            log.info("Added {} research sectors: market={}", added, market);
        }
    }
}
