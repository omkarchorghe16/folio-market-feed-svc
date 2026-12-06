package com.stocknews.controller;

import com.stocknews.dto.IpoListing;
import com.stocknews.dto.UsIpoDetail;
import com.stocknews.ipo.IpoService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IpoController.class)
class IpoControllerTest {
    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private IpoService ipoService;

    private static IpoListing listing(String market, String status) {
        return new IpoListing(market, "id-1", null, "Acme", status, null, null, null, LocalDate.of(2026, 12, 8), null,
                null, null, null, new BigDecimal("1530000000"), "INR", null, null);
    }

    @Test
    void listsTheUsCalendarForTheDatesAsked() throws Exception {
        when(ipoService.listUsIpos(LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 31)))
                .thenReturn(List.of(listing("US", "expected")));

        mockMvc.perform(get("/api/ipo/us").param("from", "2026-12-01").param("to", "2027-01-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("expected"))
                .andExpect(jsonPath("$[0].symbol").doesNotExist());
    }

    @Test
    void answersNoContentForASymbolFinnhubDoesNotKnow() throws Exception {
        when(ipoService.getUsIpoDetail("ZZZ")).thenReturn(Optional.empty());
        when(ipoService.getUsIpoDetail("RACV")).thenReturn(Optional.of(
                new UsIpoDetail("RACV", "Research Alliance", null, null, null, null, null, null,
                        new BigDecimal("10.37"), null, null, null)));

        mockMvc.perform(get("/api/ipo/us/ZZZ")).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/ipo/us/RACV")).andExpect(status().isOk())
                .andExpect(jsonPath("$.currentPrice").value(10.37));
    }

    @Test
    void listsIndiaIpoStatusesInLowerCaseAndDefaultsToUpcoming() throws Exception {
        when(ipoService.listIndiaIpos("upcoming", null)).thenReturn(List.of(listing("India", "upcoming")));
        when(ipoService.listIndiaIpos("listed", "sme")).thenReturn(List.of());

        mockMvc.perform(get("/api/ipo/india")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].offerSize").value(1530000000));
        mockMvc.perform(get("/api/ipo/india").param("status", "LISTED").param("issueType", "SME"))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsAnUnknownStatusAndAnUnsafeId() throws Exception {
        mockMvc.perform(get("/api/ipo/india").param("status", "pending")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/ipo/india/..%2Fsecrets")).andExpect(status().is4xxClientError());
        verify(ipoService, never()).getIndiaIpoDetail(any());
    }

    @Test
    void passesOnAProviderError() throws Exception {
        when(ipoService.getIndiaIpoDetail("nope")).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));

        mockMvc.perform(get("/api/ipo/india/nope")).andExpect(status().isNotFound());
    }
}
