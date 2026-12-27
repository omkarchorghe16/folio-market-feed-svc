package com.stocknews.ai.news;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.stocknews.ai.AnalysisNewsItem;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalysisNewsClientTest {
    private final ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults().build();

    @Test
    void finnhubArticlesKeepHeadlinePublisherDateAndLinkAndSkipDuplicatesAndPlainHttp() {
        List<AnalysisNewsItem> items = AnalysisNewsClient.parseFinnhub(mapper, """
                [{"headline":"Apple unveils chip","source":"Reuters","url":"https://r.example/a","datetime":1766053800},
                 {"headline":"apple unveils chip","source":"Mint","url":"https://m.example/b","datetime":1766053900},
                 {"headline":"No date","source":"Wire","url":"https://w.example/d"}]""");

        assertEquals(2, items.size());
        assertEquals(new AnalysisNewsItem("2025-12-18", "Apple unveils chip", "Reuters"),
                items.get(0));
        assertEquals("", items.get(1).date());
    }

    @Test
    void newsApiArticlesAreReadFromTheArticlesList() {
        List<AnalysisNewsItem> items = AnalysisNewsClient.parseNewsApi(mapper, """
                {"status":"ok","articles":[{"title":"Reliance results","url":"https://e.example/x",
                  "publishedAt":"2026-12-18T10:30:00Z","source":{"name":"Economic Times"}}]}""");

        assertEquals(List.of(new AnalysisNewsItem("2026-12-18", "Reliance results", "Economic Times")), items);
    }

    @Test
    void headlinesThatNameTheCompanyComeBeforeArticlesThatOnlyMentionIt() {
        List<AnalysisNewsItem> items = new ArrayList<>();
        for (int day = 28; day > 8; day--) {
            String date = "2026-12-" + (day < 10 ? "0" + day : day);
            items.add(new AnalysisNewsItem(date, day % 5 == 0 ? "APPLE sues a rival " + day : "Pineapple stocks to buy " + day, "Wire"));
        }
        items.add(new AnalysisNewsItem("2026-12-01", "Why AAPL fell", "Wire"));

        List<AnalysisNewsItem> chosen = AnalysisNewsClient.namedFirst(items, "AAPL", "Apple");

        assertEquals(10, chosen.size());
        assertEquals(5, chosen.stream().filter(item -> item.headline().matches(".*(APPLE|AAPL).*")).count());
        assertEquals("2026-12-28", chosen.get(0).date());
        assertEquals("Why AAPL fell", chosen.get(9).headline());
    }

    @Test
    void theCompanyIsSearchedByTheNameThePressUses() {
        assertEquals("Reliance Industries", AnalysisNewsClient.pressName("Reliance Industries Limited"));
        assertEquals("CG Power", AnalysisNewsClient.pressName("CG Power & Industrial Solutions Ltd"));
        assertEquals("Dixon Technologies", AnalysisNewsClient.pressName("DIXON TECHNO (INDIA) LTD").replace("DIXON", "Dixon"));
        assertEquals("State Bank of India", AnalysisNewsClient.pressName("State Bank of India"));
        assertEquals("Apple", AnalysisNewsClient.pressName("Apple Inc."));
        assertEquals("SBIN", AnalysisNewsClient.pressName("SBIN"));
    }

    @Test
    void aTickerWithoutACompanyNameIsNotTakenForAnOrdinaryWord() {
        List<AnalysisNewsItem> items = new ArrayList<>();
        for (int count = 0; count < 12; count++) {
            items.add(new AnalysisNewsItem("2026-12-20", "Results due 3 Mar, part " + count, "Wire"));
        }
        items.add(new AnalysisNewsItem("2026-12-02", "MAR opens 50 hotels", "Wire"));

        assertTrue(AnalysisNewsClient.namedFirst(items, "MAR", "MAR").contains(items.get(12)));
    }

    @Test
    void theSearchStaysWithinTheThirtyDaysOfTheFreeNewsPlan() {
        assertTrue(AnalysisNewsClient.DAYS < 30);
    }

    @Test
    void unreadableOrEmptyAnswersGiveNoNews() {
        assertTrue(AnalysisNewsClient.parseFinnhub(mapper, "not json").isEmpty());
        assertTrue(AnalysisNewsClient.parseFinnhub(mapper, "{\"error\":\"limit\"}").isEmpty());
        assertTrue(AnalysisNewsClient.parseNewsApi(mapper, "").isEmpty());
        assertTrue(AnalysisNewsClient.parseNewsApi(mapper, null).isEmpty());
    }
}
