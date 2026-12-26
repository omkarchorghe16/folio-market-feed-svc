package com.stocknews.digest;

import com.stocknews.common.logging.ExceptionLog;
import com.stocknews.digest.news.FinnhubNewsClient;
import com.stocknews.digest.news.NewsApiClient;
import com.stocknews.digest.news.NewsItem;
import com.stocknews.digest.notification.SlackNotifier;
import com.stocknews.digest.notification.TelegramNotifier;
import com.stocknews.digest.notification.WhatsAppNotifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/**
 * DigestService orchestrates the complete digest workflow:
 * 1. Fetch news from multiple sources (US and India markets separately)
 * 2. Deduplicate against previously sent articles (3-day window)
 * 3. Format into channel-appropriate messages
 * 4. Send to configured notification channels, then mark the news as sent
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DigestService {
    private static final int DEDUP_DAYS = 3;

    private final FinnhubNewsClient finnhubNewsClient;
    private final NewsApiClient newsApiClient;
    private final SlackNotifier slackNotifier;
    private final TelegramNotifier telegramNotifier;
    private final WhatsAppNotifier whatsAppNotifier;
    private final DigestFormatter digestFormatter;
    private final SentArticleRepository sentArticleRepository;

    /**
     * Execute the full daily digest: fetch, deduplicate, format, and send.
     */
    public void sendDailyDigest() {
        log.info("Starting daily digest job");

        // Fetch US market news
        log.info("Fetching US market news...");
        List<NewsItem> usNews = new ArrayList<>();
        usNews.addAll(finnhubNewsClient.fetchGeneralMarketNews("US"));
        usNews.addAll(newsApiClient.fetchGeneralMarketNews("US"));
        log.info("Fetched {} US news items", usNews.size());

        // Fetch India market news
        log.info("Fetching India market news...");
        List<NewsItem> indiaNews = new ArrayList<>();
        indiaNews.addAll(finnhubNewsClient.fetchGeneralMarketNews("INDIA"));
        indiaNews.addAll(newsApiClient.fetchGeneralMarketNews("INDIA"));
        log.info("Fetched {} India news items", indiaNews.size());

        // A story may come back once it is older than the window.
        sentArticleRepository.deleteAllBySentAtBefore(LocalDateTime.now().minusDays(DEDUP_DAYS));
        boolean usDelivered = deliver("US", withoutSent(usNews));
        boolean indiaDelivered = deliver("India", withoutSent(indiaNews));
        if (!usDelivered || !indiaDelivered) {
            throw new IllegalStateException("No channel accepted the digest of "
                    + (usDelivered ? "India" : indiaDelivered ? "the US" : "either market") + "; its news stays unsent");
        }
        log.info("Daily digest job completed");
    }

    /**
     * Sends one market's news to every channel, and only then marks it as sent: news that no channel accepted is tried
     * again the next time.
     */
    private boolean deliver(String market, List<NewsItem> news) {
        log.info("Sending the {} digest: items={}", market, news.size());
        boolean telegram = telegramNotifier.send("default", digestFormatter.formatForTelegram(news, market));
        boolean slack = slackNotifier.send("default", digestFormatter.formatForSlack(news, market));
        boolean whatsApp = whatsAppNotifier.send("default", digestFormatter.formatForWhatsApp(news, market));
        boolean delivered = telegram || slack || whatsApp;
        if (delivered) {
            news.forEach(this::markArticleAsSent);
        }
        return delivered;
    }

    /** Leaves out what was sent in the last DEDUP_DAYS, and a story that two sources both have. */
    private List<NewsItem> withoutSent(List<NewsItem> items) {
        Set<String> seen = new HashSet<>();
        return items.stream()
                .filter(item -> seen.add(hashUrl(item.url())))
                .filter(item -> !isArticleSent(item))
                .toList();
    }

    private boolean isArticleSent(NewsItem item) {
        return sentArticleRepository.findByArticleUrlHash(hashUrl(item.url())).isPresent();
    }

    private void markArticleAsSent(NewsItem item) {
        sentArticleRepository.save(new SentArticle(null, hashUrl(item.url()), LocalDateTime.now()));
    }

    private String hashUrl(String url) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(url.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            log.error("SHA-256 algorithm not available:\n{}", ExceptionLog.stackTrace(e));
            return url; // Fallback: use URL as-is
        }
    }
}
