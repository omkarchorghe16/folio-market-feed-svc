package com.stocknews.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import tools.jackson.databind.json.JsonMapper;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

/** The provider's own text is kept unchanged, found by the analysis's provider and time, and replaced by a newer one. */
@DataJpaTest
class RawAnswersTest {
    private static final Instant FIRST = Instant.parse("2026-12-25T10:00:00.123456789Z");

    @Autowired
    private RawAnswerRepository repository;

    @Test
    void theTextIsKeptAsItCameAndANewerAnswerReplacesIt() {
        RawAnswers answers = new RawAnswers(repository, JsonMapper.builderWithJackson2Defaults().build());
        String text = "{\"summary\":\"S\",\"unexpected\":[1,  2]}";

        answers.keep("stock", "US:AAPL", AiProvider.GEMINI, RawAnswers.exact(FIRST),
                List.of(new RawAnswers.Part("ANSWER", "m", text)));

        assertEquals(text, answers.find("stock", AiProvider.GEMINI, FIRST).orElseThrow().get(0).text());
        assertTrue(answers.find("stock", AiProvider.GROQ, FIRST).isEmpty());
        assertTrue(answers.find("etf", AiProvider.GEMINI, FIRST).isEmpty());

        answers.keep("stock", "US:AAPL", AiProvider.GEMINI, RawAnswers.exact(FIRST.plusSeconds(60)),
                List.of(new RawAnswers.Part("ANSWER", "m", "newer")));

        assertTrue(answers.find("stock", AiProvider.GEMINI, FIRST).isEmpty());
        assertEquals(1, repository.count());

        answers.keep("stock", "US:AAPL", AiProvider.GROQ, RawAnswers.exact(FIRST.plusSeconds(120)),
                List.of(new RawAnswers.Part("ANSWER", "m", "from groq")));

        assertEquals(1, repository.count(), "one subject keeps one answer, whoever wrote it");
    }
}
