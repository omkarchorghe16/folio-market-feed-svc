package com.stocknews.research;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.model.SectorMarket;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Adds the missing sectors of the starter lists at startup. It never changes or removes a saved sector. */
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
        seed(SectorMarket.US, "research/us-sectors.json");
        seed(SectorMarket.INDIA, "research/india-sectors.json");
    }

    private void seed(SectorMarket market, String path) throws IOException {
        List<SeedSector> sectors;
        try (InputStream stream = new ClassPathResource(path).getInputStream()) {
            sectors = objectMapper.readValue(stream, new TypeReference<>() {
            });
        }
        int added = 0;
        for (SeedSector sector : sectors) {
            if (!researchStore.sectorExists(market, sector.name())) {
                researchStore.addSector(market, sector.name(), sector.description(), true);
                added++;
            }
        }
        if (added > 0) {
            log.info("Added {} research sectors: market={}", added, market);
        }
    }
}
