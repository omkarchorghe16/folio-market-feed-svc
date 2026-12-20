package com.stocknews.common.logging;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The real application refuses a line break in a request value before any controller runs. SpotBugs' CRLF_INJECTION_LOGS
 * findings are accepted on the strength of this (see spotbugs-exclude.xml), so the test goes through the whole filter chain.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.notifications.slack.webhook-url=",
        "app.notifications.telegram.bot-token=",
        "app.notifications.telegram.chat-id=",
        "app.apis.finnhub-key=",
        "app.apis.newsapi-key="
})
class ControlCharacterWiringTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void theApplicationAnswers400ToALineBreakInAParameterAndInThePath() throws Exception {
        mvc.perform(get("/api/india/nse/symbols").param("query", "RELIANCE\nERROR forged"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The request contains a line break."));
        // A URI, not a template string: MockMvc would encode the % of a template, and a real server hands the filter the raw path.
        mvc.perform(get(URI.create("/api/india/tapetide/quote/AB%0aC"))).andExpect(status().isBadRequest());
    }
}
