package com.stocknews.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/** What the Admin page says about the daily limits, from a request that leaves to the figures of the day. */
@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AiUsageTest {
    private static final String GEMINI = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.6-flash:generateContent";
    private static final String GROQ = "https://api.groq.com/openai/v1/chat/completions";
    /** 23:30 on December 26 in California. */
    private static final Instant EVENING = Instant.parse("2026-12-27T07:30:00Z");

    @Autowired
    private AiModelUsageRepository usageRepository;
    @Autowired
    private AiApiCallRepository callRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @org.junit.jupiter.api.BeforeEach
    void empty() {
        usageRepository.deleteAll();
        callRepository.deleteAll();
    }

    private AiUsageService serviceAt(Instant now) {
        return new AiUsageService(usageRepository, callRepository, new ResearchProperties(), new GeminiProperties(),
                new GroqProperties(), transactionManager, Clock.fixed(now, ZoneOffset.UTC));
    }

    private RestClient clientAnswering(ResponseCreator answer) {
        return clientAnswering(answer, EVENING);
    }

    private RestClient clientAnswering(ResponseCreator answer, Instant now) {
        RestClient.Builder builder = RestClient.builder().requestInterceptor(new AiUsageInterceptor(serviceAt(now),
                JsonMapper.builderWithJackson2Defaults().build(), new GeminiProperties(), new GroqProperties(), new ClaudeProperties()));
        MockRestServiceServer.bindTo(builder).build().expect(manyTimes(), anything()).andRespond(answer);
        return builder.build();
    }

    private static String send(RestClient client, String url) {
        return client.post().uri(url).contentType(MediaType.APPLICATION_JSON).body(Map.of("model", "openai/gpt-oss-120b"))
                .retrieve().body(String.class);
    }

    private AiUsageService.ModelUsage first(AiProvider provider, Instant now) {
        return serviceAt(now).today().providers().stream().filter(usage -> usage.provider() == provider).findFirst().orElseThrow()
                .models().get(0);
    }

    @Test
    void groqReportsItsDailyLimitWithEveryAnswer() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("x-ratelimit-limit-requests", "1000");
        headers.set("x-ratelimit-remaining-requests", "988");
        RestClient client = clientAnswering(withSuccess("{}", MediaType.APPLICATION_JSON).headers(headers));

        send(client, GROQ);
        send(client, GROQ);

        AiUsageService.ModelUsage usage = first(AiProvider.GROQ, EVENING);
        assertEquals("openai/gpt-oss-120b", usage.model());
        assertEquals(2, usage.requests());
        assertEquals(0, usage.refused());
        assertEquals(1000, usage.dailyLimit());
        assertEquals(988, usage.remaining());
    }

    @Test
    void geminiNamesItsDailyLimitOnlyWhenItRefusesAndTheErrorStillReachesTheCaller() {
        String refusal = """
                {"error":{"code":429,"details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[
                  {"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier","quotaValue":"5"},
                  {"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier","quotaValue":"20"}]}]}}
                """;
        RestClient refusing = clientAnswering(withStatus(HttpStatus.TOO_MANY_REQUESTS).body(refusal));

        HttpClientErrorException error = assertThrows(HttpClientErrorException.class, () -> send(refusing, GEMINI));

        assertTrue(error.getResponseBodyAsString().contains("quotaValue"));
        AiUsageService.ModelUsage usage = first(AiProvider.GEMINI, EVENING);
        assertEquals("gemini-3.6-flash", usage.model());
        assertEquals(1, usage.refused());
        assertEquals(20, usage.dailyLimit());
        assertEquals(0, usage.remaining());
        assertEquals(EVENING, usage.limitReachedAt());

        // The next California day starts at zero and still knows the limit.
        AiUsageService.ModelUsage nextDay = first(AiProvider.GEMINI, EVENING.plusSeconds(3600));
        assertEquals(0, nextDay.requests());
        assertEquals(20, nextDay.dailyLimit());
        assertNull(nextDay.remaining());
        assertNull(nextDay.limitReachedAt());

        // Its first request writes over the row of the day before.
        send(clientAnswering(withSuccess("{}", MediaType.APPLICATION_JSON), EVENING.plusSeconds(3600)), GEMINI);
        nextDay = first(AiProvider.GEMINI, EVENING.plusSeconds(3600));
        assertEquals(1, nextDay.requests());
        assertEquals(0, nextDay.refused());
        assertEquals(20, nextDay.dailyLimit());
        assertEquals(1, usageRepository.count());
    }

    @Test
    void aRefusalForAnotherLimitOrWithoutJsonIsOnlyCounted() {
        for (String body : new String[] {"{\"error\":{\"details\":[{\"violations\":[{\"quotaId\":\"RequestsPerMinute\",\"quotaValue\":\"5\"}]}]}}",
                "<html>busy</html>", ""}) {
            RestClient refusing = clientAnswering(withStatus(HttpStatus.TOO_MANY_REQUESTS).body(body));
            assertThrows(HttpClientErrorException.class, () -> send(refusing, GEMINI));
        }

        AiUsageService.ModelUsage usage = first(AiProvider.GEMINI, EVENING);
        assertEquals(3, usage.refused());
        assertNull(usage.dailyLimit());
        assertNull(usage.limitReachedAt());
    }

    @Test
    void theErrorOfAStreamIsReadAsAnEventOrAListToo() {
        String error = "{\"error\":{\"details\":[{\"violations\":[{\"quotaId\":\"GenerateRequestsPerDayPerProject\",\"quotaValue\":20}]}]}}";
        for (String body : new String[] {"data: " + error, "[" + error + "]"}) {
            empty();
            RestClient refusing = clientAnswering(withStatus(HttpStatus.TOO_MANY_REQUESTS).body(body));
            assertThrows(HttpClientErrorException.class, () -> send(refusing, GEMINI));

            assertEquals(20, first(AiProvider.GEMINI, EVENING).dailyLimit());
            assertEquals(EVENING, first(AiProvider.GEMINI, EVENING).limitReachedAt());
        }
    }

    @Test
    void aReachedLimitStaysThroughAFailureAndEndsWithAnAnswer() {
        String tokens = "{\"error\":{\"details\":[{\"violations\":[{\"quotaId\":\"InputTokensPerModelPerDay\",\"quotaValue\":\"900\"}]}]}}";
        RestClient refusing = clientAnswering(withStatus(HttpStatus.TOO_MANY_REQUESTS).body(tokens));
        assertThrows(HttpClientErrorException.class, () -> send(refusing, GEMINI));
        RestClient busy = clientAnswering(withStatus(HttpStatus.SERVICE_UNAVAILABLE), EVENING.plusSeconds(60));
        assertThrows(RuntimeException.class, () -> send(busy, GEMINI));

        AiUsageService.ModelUsage usage = first(AiProvider.GEMINI, EVENING);
        assertEquals(EVENING, usage.limitReachedAt());
        // A limit on tokens is not shown as one on requests.
        assertNull(usage.dailyLimit());

        send(clientAnswering(withSuccess("{}", MediaType.APPLICATION_JSON), EVENING.plusSeconds(120)), GEMINI);
        assertNull(first(AiProvider.GEMINI, EVENING).limitReachedAt());
    }

    @Test
    void groqSaysThatADailyLimitIsUsedUpInItsHeadersOrInWords() {
        String[][] cases = {{"0", "{}", "reached"}, {"40", "{\"error\":{\"message\":\"tokens per day (TPD): Limit 200000\"}}", "reached"},
                {"40", "{\"error\":{\"message\":\"tokens per minute (TPM): Limit 8000\"}}", "not reached"}};
        for (String[] each : cases) {
            empty();
            HttpHeaders headers = new HttpHeaders();
            headers.set("x-ratelimit-limit-requests", "1000");
            headers.set("x-ratelimit-remaining-requests", each[0]);
            RestClient refusing = clientAnswering(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(headers).body(each[1]));
            assertThrows(HttpClientErrorException.class, () -> send(refusing, GROQ));

            assertEquals("reached".equals(each[2]), first(AiProvider.GROQ, EVENING).limitReachedAt() != null, each[1]);
        }
    }

    @Test
    void aRequestThatFailsOnTheWayCountsToo() {
        RestClient client = clientAnswering(withException(new IOException("timeout")));

        assertThrows(RuntimeException.class, () -> send(client, GEMINI));

        assertEquals(1, first(AiProvider.GEMINI, EVENING).requests());
    }

    @Test
    void theDayEndsAtMidnightPacificTimeAndTheAppLimitCountsTheLast24Hours() {
        callRepository.save(new AiApiCall(AiProvider.GROQ, EVENING.minusSeconds(60)));
        callRepository.save(new AiApiCall(AiProvider.GROQ, EVENING.minusSeconds(25 * 3600)));

        AiUsageService.Usage today = serviceAt(EVENING).today();

        assertEquals(Instant.parse("2026-12-26T08:00:00Z"), today.dayStartedAt());
        assertEquals(Instant.parse("2026-12-27T08:00:00Z"), today.resetsAt());
        AiUsageService.ProviderUsage groq = today.providers().get(1);
        assertEquals(1, groq.appRequests());
        assertEquals(50, groq.appLimit());
        assertEquals(200, today.providers().get(0).appLimit());
        assertEquals(4, today.providers().get(0).models().size());
    }
}
