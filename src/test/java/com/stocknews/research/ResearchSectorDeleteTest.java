package com.stocknews.research;

import com.stocknews.ai.AiProvider;
import com.stocknews.common.exception.ResourceNotFoundException;
import com.stocknews.common.model.SectorMarket;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Removing a sector takes its industries and analyses with it, and a built-in one stays removed after a restart. */
@DataJpaTest
@Import({ResearchStore.class, ResearchSectorService.class})
class ResearchSectorDeleteTest {

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    private ResearchNameChecker nameChecker;
    @Autowired
    private ResearchStore store;
    @Autowired
    private ResearchSectorService service;

    private void analyse(AnalysisTarget target) {
        store.saveAnalysis(target, AiProvider.GEMINI, "model", "{}", Instant.now());
    }

    @Test
    void removesTheSectorItsIndustriesAndEveryAnalysisOfThem() {
        ResearchSector sector = store.addSector(SectorMarket.US, "Space Mining", null, false);
        ResearchSector other = store.addSector(SectorMarket.US, "Aviation", null, false);
        ResearchIndustry rockets = store.addIndustry(SectorMarket.US, sector.getId(), "Rockets", null, false);
        ResearchIndustry planes = store.addIndustry(SectorMarket.US, other.getId(), "Planes", null, false);
        analyse(AnalysisTarget.ofSector(SectorMarket.US, sector.getId()));
        analyse(new AnalysisTarget(SectorMarket.US, sector.getId(), rockets.getId()));
        analyse(AnalysisTarget.ofSector(SectorMarket.US, other.getId()));
        analyse(new AnalysisTarget(SectorMarket.US, other.getId(), planes.getId()));

        service.deleteSector(SectorMarket.US, sector.getId());

        assertThat(store.findSector(SectorMarket.US, sector.getId())).isEmpty();
        assertThat(store.findIndustries(SectorMarket.US, sector.getId())).isEmpty();
        assertThat(store.findAnalyses(SectorMarket.US, sector.getId())).isEmpty();
        assertThat(store.findIndustryAnalyses(SectorMarket.US, java.util.List.of(rockets.getId()))).isEmpty();
        // Another sector is untouched.
        assertThat(store.findSector(SectorMarket.US, other.getId())).isPresent();
        assertThat(store.findIndustries(SectorMarket.US, other.getId())).hasSize(1);
        assertThat(store.findAnalyses(SectorMarket.US, other.getId())).hasSize(1);
        assertThat(store.findIndustryAnalyses(SectorMarket.US, java.util.List.of(planes.getId()))).hasSize(1);
        // A sector a user added is not remembered as removed.
        assertThat(store.wasRemoved(SectorMarket.US, "Space Mining")).isFalse();
    }

    @Test
    void removesAnIndiaSectorFromIndiaOnly() {
        ResearchSector india = store.addSector(SectorMarket.INDIA, "Banking", null, true);
        ResearchSector us = store.addSector(SectorMarket.US, "Banking", null, true);
        store.addIndustry(SectorMarket.INDIA, india.getId(), "Private banks", null, true);
        analyse(AnalysisTarget.ofSector(SectorMarket.INDIA, india.getId()));

        service.deleteSector(SectorMarket.INDIA, india.getId());

        assertThat(store.findSector(SectorMarket.INDIA, india.getId())).isEmpty();
        assertThat(store.findIndustries(SectorMarket.INDIA, india.getId())).isEmpty();
        assertThat(store.findSector(SectorMarket.US, us.getId())).isPresent();
    }

    @Test
    void aBuiltInSectorStaysRemovedUntilAnAdminAddsItAgain() {
        ResearchSector banking = store.addSector(SectorMarket.US, "Banking", null, true);

        service.deleteSector(SectorMarket.US, banking.getId());

        assertThat(store.wasRemoved(SectorMarket.US, "Banking")).isTrue();
        assertThat(store.wasRemoved(SectorMarket.US, "  banking ")).isTrue();
        assertThat(store.wasRemoved(SectorMarket.INDIA, "Banking")).isFalse();

        service.createSector(new ResearchSectorRequest(SectorMarket.US, "Banking", null));
        assertThat(store.wasRemoved(SectorMarket.US, "Banking")).isFalse();
        assertThat(store.sectorExists(SectorMarket.US, "Banking")).isTrue();
    }

    @Test
    void aSectorOfTheOtherMarketOrAnUnknownIdIsNotFound() {
        ResearchSector sector = store.addSector(SectorMarket.US, "Space", null, false);
        assertThatThrownBy(() -> service.deleteSector(SectorMarket.INDIA, sector.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.deleteSector(SectorMarket.US, 99_999)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(store.findSector(SectorMarket.US, sector.getId())).isPresent();
    }
}
