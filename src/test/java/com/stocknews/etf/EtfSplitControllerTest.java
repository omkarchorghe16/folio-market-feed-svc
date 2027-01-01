package com.stocknews.etf;

import com.stocknews.ai.AiProviderChoice;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.etf.EtfSplitDtos.EtfName;
import com.stocknews.etf.EtfSplitDtos.EtfSplitsResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EtfSplitController.class)
class EtfSplitControllerTest {
    private static final String SPLITS = "/api/etfs/us/splits";

    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private EtfSplitService service;

    @Test
    void readsSavedSplitsAndAsksForNewOnes() throws Exception {
        when(service.getSplits(SectorMarket.US, List.of("ONE", "TWO"))).thenReturn(new EtfSplitsResponse(List.of()));
        mockMvc.perform(get(SPLITS).param("symbols", "ONE,TWO")).andExpect(status().isOk()).andExpect(jsonPath("$.rows").isEmpty());

        mockMvc.perform(post(SPLITS + "/analysis").contentType(MediaType.APPLICATION_JSON)
                .content("{\"etfs\":[{\"symbol\":\"ONE\",\"name\":\"One ETF\"}]}")).andExpect(status().isOk());
        verify(service).requestSplits(SectorMarket.US, List.of(new EtfName("ONE", "One ETF")), AiProviderChoice.AUTO);
    }

    @Test
    void refusesWhatIsNotAnEtf() throws Exception {
        mockMvc.perform(get(SPLITS).param("symbols", "A B")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/etfs/mars/splits").param("symbols", "ONE")).andExpect(status().isBadRequest());
        for (String body : List.of("{\"etfs\":[]}", "{\"etfs\":[{\"symbol\":\"ONE\",\"name\":\"<b>\"}]}", "{\"etfs\":[null]}")) {
            mockMvc.perform(post(SPLITS + "/analysis").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoMoreInteractions(service);
    }
}
