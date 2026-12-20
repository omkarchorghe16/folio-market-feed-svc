package com.stocknews.common.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stocknews.sector.SectorController;
import com.stocknews.sector.SectorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Every error is an RFC 9457 problem that also keeps `errors` (read by the app) and the same message and details as the other APIs. */
@WebMvcTest(SectorController.class)
class ErrorContractTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private SectorService sectors;

    @Test
    void validationErrorsAreAProblemWithTheFieldsInErrorsAndDetails() throws Exception {
        mvc.perform(post("/api/sectors").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.instance").value("/api/sectors"))
                .andExpect(jsonPath("$.errors").isMap())
                .andExpect(jsonPath("$.details").isMap())
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void springsOwnRequestErrorsAreProblemsWithTheirOwnStatus() throws Exception {
        mvc.perform(post("/api/sectors").contentType("text/plain").content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(415));
        mvc.perform(get("/api/sectors").param("market", "MARS")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request parameter or JSON body"));
        mvc.perform(get("/api/nothing-here")).andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404));
    }
}
