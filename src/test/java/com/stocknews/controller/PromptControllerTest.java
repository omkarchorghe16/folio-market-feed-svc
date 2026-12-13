package com.stocknews.controller;

import com.stocknews.dto.PromptDtos.Detail;
import com.stocknews.dto.PromptDtos.FileStatus;
import com.stocknews.service.PromptService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PromptController.class)
class PromptControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PromptService promptService;

    @Test
    void savesAPrompt() throws Exception {
        when(promptService.save("ipo-analysis", "New text")).thenReturn(new Detail("ipo-analysis", "IPO", "IPO page",
                "New text", true, null, FileStatus.IN_SYNC, "ipo-analysis-prompt.txt", List.of(), 2500));

        mockMvc.perform(put("/api/prompts/ipo-analysis").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"New text\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileStatus").value("IN_SYNC"));
    }

    @Test
    void refusesABlankPrompt() throws Exception {
        mockMvc.perform(put("/api/prompts/ipo-analysis").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"  \"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(promptService);
    }
}
