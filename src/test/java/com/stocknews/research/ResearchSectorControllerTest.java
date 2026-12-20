package com.stocknews.research;

import com.stocknews.ai.AiProviderChoice;
import com.stocknews.common.exception.ResearchRejectedException;
import com.stocknews.common.exception.ResourceNotFoundException;
import com.stocknews.common.model.SectorMarket;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({ResearchSectorController.class, SectorAnalysisController.class, ResearchIndustryController.class,
        IndustryAnalysisController.class})
class ResearchSectorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ResearchSectorService researchSectorService;

    @MockitoBean
    private SectorAnalysisService sectorAnalysisService;

    @MockitoBean
    private ResearchIndustryService researchIndustryService;

    @Test
    void listsTheIndustriesOfASector() throws Exception {
        when(researchIndustryService.listIndustries(3, SectorMarket.US))
                .thenReturn(List.of(new ResearchIndustryResponse(8, "Foundries", null, true, List.of(), null)));

        mockMvc.perform(get("/api/research/sectors/3/industries").param("market", "US"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Foundries"));
    }

    @Test
    void acceptsAnIndustryAnalysisRequest() throws Exception {
        when(sectorAnalysisService.requestIndustryAnalysis(3, 8, SectorMarket.US, AiProviderChoice.GEMINI))
                .thenReturn(new SectorAnalysesResponse(3, "Semiconductors", 8, "Foundries", null, SectorMarket.US,
                        List.of(), List.of(), List.of(), List.of()));

        mockMvc.perform(post("/api/research/sectors/3/industries/8/analyses")
                        .param("market", "US").param("provider", "GEMINI"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.industryName").value("Foundries"));
    }

    @Test
    void listsTheSectorsOfAMarket() throws Exception {
        when(researchSectorService.listSectors(SectorMarket.INDIA))
                .thenReturn(List.of(new ResearchSectorResponse(3, "Banking", null, true, List.of(), null)));

        mockMvc.perform(get("/api/research/sectors").param("market", "INDIA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Banking"));
    }

    @Test
    void createsASector() throws Exception {
        when(researchSectorService.createSector(new ResearchSectorRequest(SectorMarket.US, "Space Mining", null)))
                .thenReturn(new ResearchSectorResponse(9, "Space Mining", null, false, List.of(), null));

        mockMvc.perform(post("/api/research/sectors").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"market\":\"US\",\"name\":\"Space Mining\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(9));
    }

    @Test
    void removesASectorOfAMarket() throws Exception {
        mockMvc.perform(delete("/api/research/sectors/9").param("market", "INDIA")).andExpect(status().isNoContent());
        verify(researchSectorService).deleteSector(SectorMarket.INDIA, 9);
        mockMvc.perform(delete("/api/research/sectors/9")).andExpect(status().isBadRequest());
    }

    @Test
    void answers404ForASectorThatIsNotThere() throws Exception {
        doThrow(new ResourceNotFoundException("Sector not found: 9")).when(researchSectorService).deleteSector(SectorMarket.US, 9);
        mockMvc.perform(delete("/api/research/sectors/9").param("market", "US")).andExpect(status().isNotFound());
    }

    @Test
    void rejectsANameWithMarkup() throws Exception {
        mockMvc.perform(post("/api/research/sectors").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"market\":\"US\",\"name\":\"<script>\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(researchSectorService);
    }

    @Test
    void acceptsAnAnalysisRequest() throws Exception {
        when(sectorAnalysisService.requestAnalysis(3, SectorMarket.US, AiProviderChoice.AUTO))
                .thenReturn(new SectorAnalysesResponse(3, "Banking", null, null, null, SectorMarket.US, List.of(),
                        List.of(), List.of(), List.of()));

        mockMvc.perform(post("/api/research/sectors/3/analyses").param("market", "US"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.sectorName").value("Banking"));
    }

    @Test
    void explainsWhyARequestWasRejected() throws Exception {
        when(sectorAnalysisService.requestAnalysis(3, SectorMarket.US, AiProviderChoice.GROQ))
                .thenThrow(new ResearchRejectedException(HttpStatus.TOO_MANY_REQUESTS, "Groq is paused."));

        mockMvc.perform(post("/api/research/sectors/3/analyses").param("market", "US").param("provider", "GROQ"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Groq is paused."));
    }
}
