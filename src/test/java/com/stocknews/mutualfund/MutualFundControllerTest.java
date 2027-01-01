package com.stocknews.mutualfund;

import com.stocknews.common.exception.ResourceNotFoundException;
import com.stocknews.common.exception.SyncRejectedException;
import com.stocknews.job.JobSwitchService;
import com.stocknews.job.ScheduledJob;
import com.stocknews.mutualfund.MutualFundCatalogDtos.CategoryRow;
import com.stocknews.mutualfund.MutualFundCatalogDtos.FundPage;
import com.stocknews.mutualfund.MutualFundCatalogDtos.FundRow;
import com.stocknews.mutualfund.MutualFundCatalogDtos.Group;
import com.stocknews.mutualfund.MutualFundCatalogDtos.GroupsResponse;
import com.stocknews.mutualfund.MutualFundCatalogService.SortKey;
import com.stocknews.mutualfund.MutualFundInstalmentDtos.Instalment;
import com.stocknews.mutualfund.MutualFundInstalmentDtos.InstalmentsResponse;
import com.stocknews.mutualfund.MutualFundInstalmentDtos.PlanType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MutualFundController.class)
class MutualFundControllerTest {
    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private MutualFundCatalogService catalogService;
    @MockitoBean
    private JobSwitchService jobs;
    @MockitoBean
    private MutualFundSyncService syncService;
    @MockitoBean
    private MutualFundInstalmentService instalmentService;

    private static FundRow row() {
        return new FundRow("122639", "Parag Parikh Flexi Cap Fund Direct Growth", "Parag Parikh Flexi Cap Fund",
                "PPFAS", "PPFAS Mutual Fund", "equity-flexi-cap", "Flexi Cap", "Equity", new BigDecimal("130000"),
                new BigDecimal("0.68"), null, null, null, "Very High", 6, 5, null, null, null);
    }

    @Test
    void givesTheInstalmentsOfASipAndRefusesBadInput() throws Exception {
        LocalDate start = LocalDate.of(2026, 1, 5);
        when(instalmentService.getInstalments("122639", PlanType.REGULAR, new BigDecimal("5000"), start, start))
                .thenReturn(new InstalmentsResponse("122639", PlanType.REGULAR, start, List.of(new Instalment(start,
                        start, new BigDecimal("80"), new BigDecimal("5000"), new BigDecimal("62.5000")))));
        String path = "/api/mutual-funds/funds/122639/instalments";

        mockMvc.perform(get(path).param("planType", "REGULAR").param("amount", "5000")
                        .param("startDate", "2026-01-05").param("endDate", "2026-01-05"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instalments[0].date").value("2026-01-05"))
                .andExpect(jsonPath("$.instalments[0].units").value(62.5));
        mockMvc.perform(get(path).param("amount", "0").param("startDate", "2026-01-05"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(path).param("amount", "5000").param("startDate", "yesterday"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listsGroupsWithTheirCategories() throws Exception {
        when(catalogService.getGroups()).thenReturn(new GroupsResponse(List.of(new Group("Equity", 40,
                List.of(new CategoryRow("equity-flexi-cap", "Equity", "Flexi Cap", null, 40, BigDecimal.TEN)))),
                40, LocalDate.of(2026, 12, 11)));

        mockMvc.perform(get("/api/mutual-funds/groups"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].categories[0].key").value("equity-flexi-cap"))
                .andExpect(jsonPath("$.dataAsOf").value("2026-12-11"));
    }

    @Test
    void passesFiltersAndSortToTheCatalog() throws Exception {
        when(catalogService.findFunds("equity-flexi-cap", "parag", "PPFAS", null, SortKey.RETURN_3Y, true, 1, 20))
                .thenReturn(new FundPage(List.of(row()), 1, 20, 21));

        mockMvc.perform(get("/api/mutual-funds/funds").param("category", "equity-flexi-cap").param("q", "parag")
                        .param("amc", "PPFAS").param("sort", "RETURN_3Y").param("ascending", "true")
                        .param("page", "1").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(21))
                .andExpect(jsonPath("$.funds[0].schemeCode").value("122639"));
    }

    @Test
    void rejectsABadCategoryKeyAndAnOversizedPage() throws Exception {
        mockMvc.perform(get("/api/mutual-funds/funds").param("category", "Equity <script>"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/mutual-funds/funds").param("size", "5000"))
                .andExpect(status().isBadRequest());
        verify(catalogService, never()).findFunds(any(), any(), any(), any(), any(), anyBoolean(), anyInt(), anyInt());
    }

    @Test
    void filtersBySchemeCodesForFavorites() throws Exception {
        when(catalogService.findFunds(null, null, null, List.of("122639", "119551"), SortKey.AUM, false, 0, 50))
                .thenReturn(new FundPage(List.of(row()), 0, 50, 1));

        mockMvc.perform(get("/api/mutual-funds/funds").param("codes", "122639,119551"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void anUnknownFundIs404() throws Exception {
        when(catalogService.getFund("1")).thenThrow(new ResourceNotFoundException("No mutual fund with scheme code 1"));

        mockMvc.perform(get("/api/mutual-funds/funds/1")).andExpect(status().isNotFound());
    }

    @Test
    void startsASyncWith202() throws Exception {
        when(syncService.start(eq(true), eq(false), any())).thenReturn(new MutualFundSyncStatus(true, null, "Running", 0, 0, null));

        mockMvc.perform(post("/api/mutual-funds/sync"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.running").value(true));
        verify(jobs).finishedByHand(ScheduledJob.MUTUAL_FUND_DETAILS, true);
    }

    @Test
    void aSyncDuringTheLimitPauseIs429WithTheMessage() throws Exception {
        when(syncService.start(anyBoolean(), anyBoolean(), any())).thenThrow(new SyncRejectedException(
                HttpStatus.TOO_MANY_REQUESTS, "Groww answered 429 Too Many Requests, so mutual fund syncs are paused"));

        mockMvc.perform(post("/api/mutual-funds/sync").param("details", "false"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("paused")));
        verifyNoInteractions(jobs);
    }

    @Test
    void readsTheSyncStatus() throws Exception {
        when(syncService.status()).thenReturn(new MutualFundSyncStatus(false, Instant.parse("2026-12-13T06:00:00Z"),
                "paused", 3, 1, null));

        mockMvc.perform(get("/api/mutual-funds/sync"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pausedUntil").value("2026-12-13T06:00:00Z"));
    }
}
