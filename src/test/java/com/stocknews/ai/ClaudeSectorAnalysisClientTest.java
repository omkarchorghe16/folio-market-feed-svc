package com.stocknews.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.stocknews.ai.claude.ClaudeSectorAnalysisClient;
import com.stocknews.common.model.SectorMarket;
import com.stocknews.prompt.PromptFiles;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class ClaudeSectorAnalysisClientTest {
    private static final String URL = "https://api.anthropic.com/v1/messages";
    private final ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults().build();
    private final SectorAnalysisPrompt prompt = new SectorAnalysisPromptFactory(mapper,
            new PromptFiles(new DefaultResourceLoader(), new ResearchProperties())::read)
            .createPrompt(SectorMarket.US, new AnalysisSubject("Energy", null, "Oil and gas", List.of()), SectorAnalysisPart.CORE);

    private MockRestServiceServer server;
    private ClaudeSectorAnalysisClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        ClaudeProperties properties = new ClaudeProperties();
        properties.setApiKey("claude-test-key");
        AiProviderSettings settings = mock(AiProviderSettings.class);
        when(settings.claudeModel()).thenReturn("claude-sonnet-5-5");
        when(settings.isClaudeConfigured()).thenReturn(true);
        org.mockito.Mockito.when(settings.isEnabled(AiProvider.CLAUDE)).thenReturn(true);
        client = new ClaudeSectorAnalysisClient(builder.build(), properties, settings, mapper);
    }

    private static String message(String text, String stopReason) {
        return "{\"id\":\"msg_1\",\"type\":\"message\",\"role\":\"assistant\",\"content\":[{\"type\":\"text\",\"text\":"
                + JsonMapper.builderWithJackson2Defaults().build().valueToTree(text) + "}],\"stop_reason\":\"" + stopReason + "\"}";
    }

    @Test
    void sendsTheKeyInAHeaderAndAsksForTheSchemaWithoutSamplingParameters() {
        server.expect(requestTo(URL))
                .andExpect(header("x-api-key", "claude-test-key"))
                .andExpect(header("anthropic-version", "2026-10-21"))
                .andExpect(jsonPath("$.model").value("claude-sonnet-5-5"))
                .andExpect(jsonPath("$.stream").value(false))
                .andExpect(jsonPath("$.output_config.format.type").value("json_schema"))
                .andExpect(jsonPath("$.output_config.format.schema.type").value("object"))
                .andExpect(jsonPath("$.output_config.format.schema.additionalProperties").value(false))
                .andExpect(jsonPath("$.temperature").doesNotExist())
                .andExpect(jsonPath("$.messages[0].role").value("user"))
                .andRespond(withSuccess(message("{\"summary\":\"ok\"}", "end_turn"), MediaType.APPLICATION_JSON));

        assertEquals(new SectorAnalysisAnswer("claude-sonnet-5-5", "{\"summary\":\"ok\"}"), client.fetchAnalysis(prompt));
        server.verify();
    }

    @Test
    void sendsAPictureOrAPdfBeforeTheQuestion() {
        for (String[] kind : new String[][] {{"image/png", "image"}, {"application/pdf", "document"}}) {
            server.reset();
            server.expect(requestTo(URL))
                    .andExpect(jsonPath("$.messages[0].content[0].type").value(kind[1]))
                    .andExpect(jsonPath("$.messages[0].content[0].source.media_type").value(kind[0]))
                    .andExpect(jsonPath("$.messages[0].content[0].source.data").value("AAAA"))
                    .andExpect(jsonPath("$.messages[0].content[1].text").value(prompt.request()))
                    .andRespond(withSuccess(message("{}", "end_turn"), MediaType.APPLICATION_JSON));
            assertEquals("{}", client.fetchAnalysis(prompt.withAttachment(new AiAttachment(kind[0], "AAAA"))).json());
            server.verify();
        }
    }

    @Test
    void streamsTheAnswerAndShowsWhatIsCompleteSoFar() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.stream").value(true))
                .andRespond(withSuccess("""
                        event: message_start
                        data: {"type":"message_start","message":{"id":"msg_1"}}

                        event: content_block_delta
                        data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"{\\"summary\\":\\"ok\\",\\"risks\\":[\\"ra"}}

                        event: content_block_delta
                        data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"tes\\"]}"}}

                        event: message_delta
                        data: {"type":"message_delta","delta":{"stop_reason":"end_turn"}}

                        event: message_stop
                        data: {"type":"message_stop"}

                        """, MediaType.TEXT_EVENT_STREAM));
        List<String> drafts = new ArrayList<>();

        SectorAnalysisAnswer answer = client.fetchAnalysis(prompt.watchedBy(drafts::add));

        assertEquals("{\"summary\":\"ok\",\"risks\":[\"rates\"]}", answer.json());
        assertEquals(List.of("{\"summary\":\"ok\"}"), drafts);
    }

    @Test
    void whenTheSchemaIsRefusedItAsksOnceMoreWithTheSchemaInTheInstructions() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.output_config").exists())
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"Schema is too complex\"}}"));
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.output_config").doesNotExist())
                .andExpect(jsonPath("$.system").value(org.hamcrest.Matchers.containsString("follows this JSON schema")))
                .andRespond(withSuccess(message("{\"summary\":\"ok\"}", "end_turn"), MediaType.APPLICATION_JSON));

        assertEquals("{\"summary\":\"ok\"}", client.fetchAnalysis(prompt).json());
        server.verify();
    }

    @Test
    void aRateLimitIsReportedWithItsWaitAndOverloadIsTemporary() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "30"));
        AiProviderException limited = assertThrows(AiProviderException.class, () -> client.fetchAnalysis(prompt));
        assertTrue(limited.isRateLimited());
        assertEquals(30, limited.getRetryAfter().orElseThrow().toSeconds());

        server.reset();
        server.expect(requestTo(URL)).andRespond(withStatus(org.springframework.http.HttpStatusCode.valueOf(529)));
        AiProviderException busy = assertThrows(AiProviderException.class, () -> client.fetchAnalysis(prompt));
        assertTrue(busy.isTemporary());
    }

    @Test
    void aRefusedKeyAndAnUnfinishedOrDeclinedAnswerAreExplained() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertTrue(assertThrows(AiProviderException.class, () -> client.fetchAnalysis(prompt)).getMessage().contains("refused the API key"));

        server.reset();
        server.expect(requestTo(URL)).andRespond(withSuccess(message("{\"summary\":", "max_tokens"), MediaType.APPLICATION_JSON));
        assertTrue(assertThrows(AiProviderException.class, () -> client.fetchAnalysis(prompt)).getMessage().contains("did not finish"));

        server.reset();
        server.expect(requestTo(URL)).andRespond(withSuccess(message("", "refusal"), MediaType.APPLICATION_JSON));
        assertTrue(assertThrows(AiProviderException.class, () -> client.fetchAnalysis(prompt)).getMessage().contains("declined"));
    }

    @Test
    void anErrorInTheMiddleOfAStreamIsReportedWithoutItsText() {
        server.expect(requestTo(URL)).andRespond(withSuccess("""
                event: error
                data: {"type":"error","error":{"type":"overloaded_error","message":"Overloaded, secret detail"}}

                """, MediaType.TEXT_EVENT_STREAM));

        AiProviderException exception = assertThrows(AiProviderException.class, () -> client.fetchAnalysis(prompt.watchedBy(draft -> { })));

        assertTrue(exception.isTemporary());
        assertFalse(exception.getMessage().contains("secret"));
    }

    @Test
    void theSchemaLosesWhatStructuredOutputsReject() throws Exception {
        JsonNode schema = mapper.readTree("""
                {"type":"object","properties":{"score":{"type":"number","minimum":0,"maximum":10},
                 "tags":{"type":"array","maxItems":5,"minItems":3,"items":{"type":"string"}},
                 "pick":{"oneOf":[{"type":"string"},{"type":"null"}]}}}
                """);

        JsonNode cleaned = new ClaudeSectorAnalysisClient(RestClient.builder().build(), new ClaudeProperties(),
                mock(AiProviderSettings.class), mapper).supported(schema);

        assertFalse(cleaned.at("/properties/score").has("minimum") || cleaned.at("/properties/score").has("maximum"));
        assertFalse(cleaned.at("/properties/tags").has("maxItems") || cleaned.at("/properties/tags").has("minItems"));
        assertTrue(cleaned.at("/properties/pick").has("anyOf") && !cleaned.at("/properties/pick").has("oneOf"));
        assertFalse(cleaned.get("additionalProperties").asBoolean(false));
        assertTrue(schema.at("/properties/score").has("minimum"), "the original is not changed");
    }

    @Test
    void isConfiguredFollowsTheKeyAndTheProviderIsClaude() {
        assertEquals(AiProvider.CLAUDE, client.provider());
        assertTrue(client.isConfigured());
        assertEquals(List.of(SectorAnalysisPart.values()), client.parts());
    }

    @Test
    void anEmptyCreditBalanceIsExplainedAndNotRetried() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                .body("{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"Your credit balance is too low to access the Anthropic API.\"}}"));

        AiProviderException exception = assertThrows(AiProviderException.class, () -> client.fetchAnalysis(prompt));

        assertTrue(exception.getMessage().contains("no credit left"));
        server.verify();
    }
}
