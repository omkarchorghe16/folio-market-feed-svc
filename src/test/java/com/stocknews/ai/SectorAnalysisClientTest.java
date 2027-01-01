package com.stocknews.ai;

import com.stocknews.ai.gemini.GeminiSectorAnalysisClient;
import com.stocknews.ai.groq.GroqSectorAnalysisClient;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.prompt.PromptFiles;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SectorAnalysisClientTest {
    private static final String GEMINI_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.6-flash:generateContent";
    private static final String GEMINI_FALLBACK_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent";
    private static final String GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";

    private final SectorAnalysisPrompt prompt = new SectorAnalysisPromptFactory(JsonMapper.builderWithJackson2Defaults().build(),
                new PromptFiles(new DefaultResourceLoader(), new ResearchProperties())::read)
            .createPrompt(SectorMarket.INDIA, new AnalysisSubject("Banking", null, "Lenders", List.of()),
                    SectorAnalysisPart.CORE);

    private MockRestServiceServer server;
    private RestClient restClient;
    private GeminiSectorAnalysisClient geminiClient;
    private GroqSectorAnalysisClient groqClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        restClient = builder.build();
        GeminiProperties geminiProperties = new GeminiProperties();
        geminiProperties.setApiKey("gemini-test-key");
        geminiProperties.setFallbackModels(List.of("gemini-3.5-flash-lite"));
        GroqProperties groqProperties = new GroqProperties();
        groqProperties.setApiKey("groq-test-key");
        groqProperties.setRetryDelaySeconds(0);
        geminiClient = new GeminiSectorAnalysisClient(restClient, geminiProperties, JsonMapper.builderWithJackson2Defaults().build(), allOn());
        groqClient = new GroqSectorAnalysisClient(restClient, groqProperties, allOn());
    }

    @Test
    void promptNamesTheMarketAndItsCurrency() {
        assertTrue(prompt.request().contains("India"));
        assertTrue(prompt.request().contains("Sector: Banking"));
        assertTrue(prompt.request().contains("rupees"));
    }

    @Test
    void geminiSendsTheKeyInAHeaderAndLeavesOutThoughts() {
        server.expect(requestTo(GEMINI_URL))
                .andExpect(header("x-goog-api-key", "gemini-test-key"))
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andExpect(jsonPath("$.generationConfig.responseJsonSchema.type").value("object"))
                .andRespond(withSuccess("""
                        {"candidates":[{"finishReason":"STOP","content":{"parts":[
                          {"text":"thinking","thought":true},{"text":"{\\"summary\\":\\"ok\\"}"}]}}],
                         "usageMetadata":{"totalTokenCount":10}}
                        """, MediaType.APPLICATION_JSON));

        assertEquals(new SectorAnalysisAnswer("gemini-3.6-flash", "{\"summary\":\"ok\"}"),
                geminiClient.fetchAnalysis(prompt));
    }

    @Test
    void geminiGetsAPictureBeforeTheQuestion() {
        server.expect(requestTo(GEMINI_URL))
                .andExpect(jsonPath("$.contents[0].parts[0].inlineData.mimeType").value("image/png"))
                .andExpect(jsonPath("$.contents[0].parts[0].inlineData.data").value("AAAA"))
                .andExpect(jsonPath("$.contents[0].parts[1].text").value(prompt.request()))
                .andRespond(withSuccess("""
                        {"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"{}"}]}}]}""", MediaType.APPLICATION_JSON));

        assertEquals("{}", geminiClient.fetchAnalysis(prompt.withAttachment(new AiAttachment("image/png", "AAAA"))).json());
    }

    @Test
    void geminiStreamsTheAnswerAndShowsWhatIsCompleteSoFar() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/"
                        + "gemini-3.6-flash:streamGenerateContent?alt=sse"))
                .andRespond(withSuccess("""
                        data: {"candidates":[{"content":{"parts":[{"text":"thinking","thought":true}]}}],"modelVersion":"x"}

                        data: {"candidates":[{"content":{"parts":[{"text":"{\\"summary\\":\\"ok\\",\\"risks\\":[\\"ra"}]}}]}

                        data: {"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"tes\\"]}"}]}}]}

                        """, MediaType.TEXT_EVENT_STREAM));
        List<String> drafts = new ArrayList<>();

        SectorAnalysisAnswer answer = geminiClient.fetchAnalysis(prompt.watchedBy(drafts::add));

        assertEquals("{\"summary\":\"ok\",\"risks\":[\"rates\"]}", answer.json());
        assertEquals(List.of("{\"summary\":\"ok\"}"), drafts);
    }

    @Test
    void geminiReportsARateLimitOfAStreamedRequestToo() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/"
                + "gemini-3.6-flash:streamGenerateContent?alt=sse"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/"
                + "gemini-3.5-flash-lite:streamGenerateContent?alt=sse"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        AiProviderException exception = assertThrows(AiProviderException.class,
                () -> geminiClient.fetchAnalysis(prompt.watchedBy(draft -> { })));

        assertTrue(exception.isRateLimited());
    }

    @Test
    void geminiRejectsACutOffAnswer() {
        server.expect(requestTo(GEMINI_URL)).andRespond(withSuccess(
                "{\"candidates\":[{\"finishReason\":\"MAX_TOKENS\",\"content\":{\"parts\":[{\"text\":\"{\"}]}}]}",
                MediaType.APPLICATION_JSON));

        assertThrows(AiProviderException.class, () -> geminiClient.fetchAnalysis(prompt));
    }

    @Test
    void geminiAsksTheFallbackModelWhenTheModelIsBusy() {
        server.expect(requestTo(GEMINI_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo(GEMINI_FALLBACK_URL)).andRespond(withSuccess(
                "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"parts\":[{\"text\":\"{}\"}]}}]}",
                MediaType.APPLICATION_JSON));

        assertEquals(new SectorAnalysisAnswer("gemini-3.5-flash-lite", "{}"), geminiClient.fetchAnalysis(prompt));
        server.verify();
    }

    @Test
    void geminiReportsTheFailureWhenTheFallbackModelIsBusyToo() {
        server.expect(requestTo(GEMINI_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo(GEMINI_FALLBACK_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThrows(AiProviderException.class, () -> geminiClient.fetchAnalysis(prompt));
        server.verify();
    }

    @Test
    void geminiAsksTheFallbackModelAfterARateLimitAndKeepsAskingIt() {
        String answer =
                "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"parts\":[{\"text\":\"{}\"}]}}]}";
        server.expect(requestTo(GEMINI_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo(GEMINI_FALLBACK_URL)).andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));
        server.expect(requestTo(GEMINI_FALLBACK_URL)).andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));

        assertEquals("gemini-3.5-flash-lite", geminiClient.fetchAnalysis(prompt).model());
        geminiClient.fetchAnalysis(prompt);

        server.verify();
    }

    @Test
    void geminiReportsARateLimitWhenTheFallbackModelHasOneToo() {
        server.expect(requestTo(GEMINI_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo(GEMINI_FALLBACK_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        AiProviderException exception =
                assertThrows(AiProviderException.class, () -> geminiClient.fetchAnalysis(prompt));

        assertTrue(exception.isRateLimited());
        server.verify();
    }

    @Test
    void geminiAsksEveryFreeModelInOrderAndLeavesOutTheOnesThatFailed() {
        GeminiProperties properties = new GeminiProperties();
        properties.setApiKey("gemini-test-key");
        GeminiSectorAnalysisClient client = new GeminiSectorAnalysisClient(restClient, properties,
                JsonMapper.builderWithJackson2Defaults().build(), allOn());
        String url = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent";
        String answer =
                "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"parts\":[{\"text\":\"{}\"}]}}]}";
        server.expect(requestTo(GEMINI_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo(url.formatted("gemini-3-flash-preview"))).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(GEMINI_FALLBACK_URL)).andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));
        server.expect(requestTo(GEMINI_FALLBACK_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo(url.formatted("gemini-3.1-flash-lite")))
                .andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));

        assertEquals("gemini-3.5-flash-lite", client.fetchAnalysis(prompt).model());
        assertEquals("gemini-3.1-flash-lite", client.fetchAnalysis(prompt).model());
        server.verify();
    }

    @Test
    void geminiDoesNotTryAnotherModelAfterARefusedKey() {
        server.expect(requestTo(GEMINI_URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThrows(AiProviderException.class, () -> geminiClient.fetchAnalysis(prompt));
        server.verify();
    }

    @Test
    void groqAsksForStrictStructuredOutput() {
        server.expect(requestTo(GROQ_URL))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer groq-test-key"))
                .andExpect(jsonPath("$.response_format.json_schema.strict").value(true))
                .andExpect(jsonPath("$.max_completion_tokens").value(6000))
                .andExpect(jsonPath("$.temperature").value(0.2))
                .andRespond(withSuccess(
                        "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{}\"}}]}",
                        MediaType.APPLICATION_JSON));

        assertEquals("{}", groqClient.fetchAnalysis(prompt).json());
    }

    @Test
    void groqLeavesOutAPromptTooLongForItsFreePlan() {
        SectorAnalysisPrompt longPrompt =
                new SectorAnalysisPrompt("rules", "x".repeat(2_501), prompt.request(), prompt.schema());
        server.expect(requestTo(GROQ_URL))
                .andExpect(jsonPath("$.messages[0].content").value("rules"))
                .andRespond(withSuccess(
                        "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{}\"}}]}",
                        MediaType.APPLICATION_JSON));

        groqClient.fetchAnalysis(longPrompt);

        server.verify();
    }

    @Test
    void groqSendsAShortPromptAfterTheRules() {
        SectorAnalysisPrompt shortPrompt =
                new SectorAnalysisPrompt("rules", "focus on margins", prompt.request(), prompt.schema());
        server.expect(requestTo(GROQ_URL))
                .andExpect(jsonPath("$.messages[0].content").value("rules\n\nfocus on margins"))
                .andRespond(withSuccess(
                        "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{}\"}}]}",
                        MediaType.APPLICATION_JSON));

        groqClient.fetchAnalysis(shortPrompt);

        server.verify();
    }

    @Test
    void rateLimitKeepsTheRequestedWait() {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.RETRY_AFTER, "42");
        server.expect(requestTo(GROQ_URL))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(headers));

        AiProviderException exception =
                assertThrows(AiProviderException.class, () -> groqClient.fetchAnalysis(prompt));

        assertTrue(exception.isRateLimited());
        assertEquals(Optional.of(Duration.ofSeconds(42)), exception.getRetryAfter());
    }

    @Test
    void groqAsksOnceMoreWhenTheAnswerDidNotFitTheSchema() {
        server.expect(requestTo(GROQ_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .body("{\"error\":{\"code\":\"json_validate_failed\"}}"));
        server.expect(requestTo(GROQ_URL)).andRespond(withSuccess(
                "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{}\"}}]}",
                MediaType.APPLICATION_JSON));

        assertEquals("{}", groqClient.fetchAnalysis(prompt).json());
        server.verify();
    }

    @Test
    void geminiGoesStraightToTheFallbackModelWhileTheModelIsBusy() {
        String answer =
                "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"parts\":[{\"text\":\"{}\"}]}}]}";
        server.expect(requestTo(GEMINI_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo(GEMINI_FALLBACK_URL)).andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));
        server.expect(requestTo(GEMINI_FALLBACK_URL)).andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));

        geminiClient.fetchAnalysis(prompt);
        geminiClient.fetchAnalysis(prompt);

        server.verify();
    }

    @Test
    void groqsOwnCodeIsReadBeforeTheErrorFamilySoTheRetryHappensAndThinksLess() {
        server.expect(requestTo(GROQ_URL))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.reasoning_effort").value("medium"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body(
                        "{\"error\":{\"message\":\"m\",\"type\":\"invalid_request_error\",\"code\":\"json_validate_failed\"}}"));
        server.expect(requestTo(GROQ_URL))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.reasoning_effort").value("low"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body(
                        "{\"error\":{\"type\":\"invalid_request_error\",\"code\":\"json_validate_failed\"}}"));

        AiProviderException exception =
                assertThrows(AiProviderException.class, () -> groqClient.fetchAnalysis(prompt));

        assertEquals("Groq could not complete an answer in the expected format", exception.getMessage());
        server.verify();
    }

    @Test
    void failureMessageNamesTheProvidersErrorCodeOnly() {
        server.expect(requestTo(GROQ_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .body("{\"error\":{\"message\":\"secret detail\",\"code\":\"model_not_found\"}}"));

        AiProviderException exception =
                assertThrows(AiProviderException.class, () -> groqClient.fetchAnalysis(prompt));

        assertEquals("Groq request failed (HTTP 400, model_not_found)", exception.getMessage());
    }

    @Test
    void failureMessageHoldsNothingFromTheResponse() {
        server.expect(requestTo(GEMINI_URL))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).body("secret detail"));

        AiProviderException exception =
                assertThrows(AiProviderException.class, () -> geminiClient.fetchAnalysis(prompt));

        assertFalse(exception.getMessage().contains("secret detail"));
        assertTrue(exception.getMessage().contains("API key"));
    }

    private static AiProviderSettings allOn() {
        AiProviderSettings settings = org.mockito.Mockito.mock(AiProviderSettings.class);
        org.mockito.Mockito.when(settings.isEnabled(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        return settings;
    }
}
