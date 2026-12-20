package com.stocknews.ai.news;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.ai.AnalysisNewsItem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalysisNewsClientTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void finnhubArticlesKeepHeadlinePublisherDateAndLinkAndSkipDuplicatesAndPlainHttp() {
        List<AnalysisNewsItem> items = AnalysisNewsClient.parseFinnhub(mapper, """
                [{"headline":"Apple unveils chip","source":"Reuters","url":"https://r.example/a","datetime":1766053800},
                 {"headline":"apple unveils chip","source":"Mint","url":"https://m.example/b","datetime":1766053900},
                 {"headline":"Insecure","source":"Blog","url":"http://blog.example/c","datetime":1766053900},
                 {"headline":"No date","source":"Wire","url":"https://w.example/d"}]""");

        assertEquals(2, items.size());
        assertEquals(new AnalysisNewsItem("2025-12-18", "Apple unveils chip", "Reuters", "https://r.example/a"),
                items.get(0));
        assertEquals("", items.get(1).date());
    }

    @Test
    void newsApiArticlesAreReadFromTheArticlesList() {
        List<AnalysisNewsItem> items = AnalysisNewsClient.parseNewsApi(mapper, """
                {"status":"ok","articles":[{"title":"Reliance results","url":"https://e.example/x",
                  "publishedAt":"2026-12-18T10:30:00Z","source":{"name":"Economic Times"}}]}""");

        assertEquals(List.of(new AnalysisNewsItem("2026-12-18", "Reliance results", "Economic Times",
                "https://e.example/x")), items);
    }

    @Test
    void unreadableOrEmptyAnswersGiveNoNews() {
        assertTrue(AnalysisNewsClient.parseFinnhub(mapper, "not json").isEmpty());
        assertTrue(AnalysisNewsClient.parseFinnhub(mapper, "{\"error\":\"limit\"}").isEmpty());
        assertTrue(AnalysisNewsClient.parseNewsApi(mapper, "").isEmpty());
        assertTrue(AnalysisNewsClient.parseNewsApi(mapper, null).isEmpty());
    }
}
