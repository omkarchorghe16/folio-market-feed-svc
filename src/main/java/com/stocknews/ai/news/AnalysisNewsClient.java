package com.stocknews.ai.news;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocknews.ai.AnalysisNewsItem;
import com.stocknews.common.config.AppProperties;
import com.stocknews.common.config.CacheConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds the latest news for an analysis. The AI cannot open a website, so the server fetches the articles and the links
 * come from the news source, never from the model. US news comes from Finnhub (company news by ticker), Indian news
 * from NewsAPI (a search by company name); a missing key or a failure gives an empty list, and the analysis is still
 * written without news. Answers are cached for a short time (see CacheConfig). Keys travel in headers, not in the URL.
 */
@Component
@Slf4j
public class AnalysisNewsClient {
    private static final String FINNHUB_URL = "https://finnhub.io/api/v1/company-news";
    private static final String FINNHUB_GENERAL_URL = "https://finnhub.io/api/v1/news";
    private static final String NEWSAPI_URL = "https://newsapi.org/v2/everything";
    private static final int MAX_ITEMS = 10;
    private static final int DAYS = 90;

    private final RestClient restClient;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;

    public AnalysisNewsClient(RestClient restClient, AppProperties appProperties, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
    }

    /**
     * @param symbol the ticker, used for US news
     * @param name   the company name, used for Indian news; may be empty
     * @param india  true for Indian news, false for US news
     */
    @Cacheable(value = CacheConfig.ANALYSIS_NEWS, key = "#symbol + '|' + #name + '|' + #india",
            unless = "#result.isEmpty()")
    public List<AnalysisNewsItem> search(String symbol, String name, boolean india) {
        try {
            return india ? fromNewsApi(name.isEmpty() ? symbol : name) : fromFinnhub(symbol);
        } catch (RestClientException exception) {
            log.warn("News not found: market={} exceptionType={}", india ? "INDIA" : "US",
                    exception.getClass().getSimpleName());
            return List.of();
        }
    }

    /**
     * News about a topic such as a sector. India searches NewsAPI for the topic. The US has no topic search in Finnhub,
     * so its general market news is filtered to the headlines that name a word of the topic; that may be none.
     */
    @Cacheable(value = CacheConfig.ANALYSIS_NEWS, key = "'topic|' + #topic + '|' + #india", unless = "#result.isEmpty()")
    public List<AnalysisNewsItem> searchTopic(String topic, boolean india) {
        try {
            return india ? fromNewsApi(topic) : withTopicWords(fromFinnhubGeneral(), topic);
        } catch (RestClientException exception) {
            log.warn("News not found: market={} exceptionType={}", india ? "INDIA" : "US",
                    exception.getClass().getSimpleName());
            return List.of();
        }
    }

    static List<AnalysisNewsItem> withTopicWords(List<AnalysisNewsItem> items, String topic) {
        List<String> words = java.util.Arrays.stream(topic.toLowerCase().split("[^a-z0-9]+"))
                .filter(word -> word.length() >= 4).toList();
        return items.stream()
                .filter(item -> words.stream().anyMatch(word -> item.headline().toLowerCase().contains(word)))
                .toList();
    }

    private List<AnalysisNewsItem> fromFinnhubGeneral() {
        String key = appProperties.getApis().getFinnhubKey();
        if (key == null || key.isBlank()) {
            return List.of();
        }
        URI uri = UriComponentsBuilder.fromUriString(FINNHUB_GENERAL_URL).queryParam("category", "general")
                .build().toUri();
        String body = restClient.get().uri(uri).header("X-Finnhub-Token", key).retrieve().body(String.class);
        return parseFinnhub(objectMapper, body, 100);
    }

    private List<AnalysisNewsItem> fromFinnhub(String symbol) {
        String key = appProperties.getApis().getFinnhubKey();
        if (key == null || key.isBlank()) {
            return List.of();
        }
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        URI uri = UriComponentsBuilder.fromUriString(FINNHUB_URL).queryParam("symbol", "{symbol}")
                .queryParam("from", today.minusDays(DAYS)).queryParam("to", today)
                .encode().buildAndExpand(symbol).toUri();
        String body = restClient.get().uri(uri).header("X-Finnhub-Token", key).retrieve().body(String.class);
        return parseFinnhub(objectMapper, body, MAX_ITEMS);
    }

    private List<AnalysisNewsItem> fromNewsApi(String query) {
        String key = appProperties.getApis().getNewsapiKey();
        if (key == null || key.isBlank()) {
            return List.of();
        }
        URI uri = UriComponentsBuilder.fromUriString(NEWSAPI_URL).queryParam("q", "{q}")
                .queryParam("language", "en").queryParam("sortBy", "publishedAt").queryParam("pageSize", 20)
                .queryParam("from", LocalDate.now(ZoneOffset.UTC).minusDays(DAYS))
                .encode().buildAndExpand("\"" + query.replace("\"", "") + "\"").toUri();
        String body = restClient.get().uri(uri).header("X-Api-Key", key).retrieve().body(String.class);
        return parseNewsApi(objectMapper, body);
    }

    /** Finnhub answers a JSON array of articles: headline, source, url and datetime (seconds). */
    static List<AnalysisNewsItem> parseFinnhub(ObjectMapper mapper, String json) {
        return parseFinnhub(mapper, json, MAX_ITEMS);
    }

    static List<AnalysisNewsItem> parseFinnhub(ObjectMapper mapper, String json, int limit) {
        JsonNode root = read(mapper, json);
        List<AnalysisNewsItem> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (root != null && root.isArray()) {
            for (JsonNode node : root) {
                long seconds = node.path("datetime").asLong(0);
                add(items, seen, limit, seconds > 0 ? Instant.ofEpochSecond(seconds).atZone(ZoneOffset.UTC).toLocalDate().toString() : "",
                        node.path("headline").asText(""), node.path("source").asText(""), node.path("url").asText(""));
            }
        }
        return items;
    }

    /** NewsAPI answers {articles:[{title, url, publishedAt, source:{name}}]}. */
    static List<AnalysisNewsItem> parseNewsApi(ObjectMapper mapper, String json) {
        JsonNode articles = read(mapper, json) == null ? null : read(mapper, json).path("articles");
        List<AnalysisNewsItem> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (articles != null && articles.isArray()) {
            for (JsonNode node : articles) {
                String published = node.path("publishedAt").asText("");
                add(items, seen, MAX_ITEMS, published.length() >= 10 ? published.substring(0, 10) : "",
                        node.path("title").asText(""), node.path("source").path("name").asText(""),
                        node.path("url").asText(""));
            }
        }
        return items;
    }

    private static void add(List<AnalysisNewsItem> items, Set<String> seen, int limit, String date, String headline,
            String publisher, String url) {
        String title = headline.strip();
        if (items.size() < limit && !title.isEmpty() && url.startsWith("https://")
                && seen.add(title.toLowerCase())) {
            items.add(new AnalysisNewsItem(date, title, publisher.strip(), url.strip()));
        }
    }

    private static JsonNode read(ObjectMapper mapper, String json) {
        try {
            return json == null || json.isBlank() ? null : mapper.readTree(json);
        } catch (Exception exception) {
            return null;
        }
    }
}
