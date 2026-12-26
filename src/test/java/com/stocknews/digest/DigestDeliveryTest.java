package com.stocknews.digest;

import com.stocknews.digest.news.FinnhubNewsClient;
import com.stocknews.digest.news.NewsApiClient;
import com.stocknews.digest.news.NewsItem;
import com.stocknews.digest.notification.SlackNotifier;
import com.stocknews.digest.notification.TelegramNotifier;
import com.stocknews.digest.notification.WhatsAppNotifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** News counts as sent only once a channel accepted it. */
class DigestDeliveryTest {
    private final FinnhubNewsClient finnhub = mock();
    private final NewsApiClient newsApi = mock();
    private final SlackNotifier slack = mock();
    private final TelegramNotifier telegram = mock();
    private final WhatsAppNotifier whatsApp = mock();
    private final DigestFormatter formatter = mock();
    private final SentArticleRepository sent = mock();
    private final DigestService service = new DigestService(finnhub, newsApi, slack, telegram, whatsApp, formatter, sent);

    @BeforeEach
    void oneStoryFromTwoSources() {
        NewsItem story = mock(NewsItem.class, RETURNS_DEEP_STUBS);
        when(story.url()).thenReturn("https://example.com/story");
        when(finnhub.fetchGeneralMarketNews("US")).thenReturn(List.of(story));
        when(newsApi.fetchGeneralMarketNews("US")).thenReturn(List.of(story));
        when(sent.findByArticleUrlHash(anyString())).thenReturn(Optional.empty());
    }

    @Test
    void aFailedDigestKeepsItsNewsForTheNextOne() {
        assertThatThrownBy(service::sendDailyDigest).isInstanceOf(IllegalStateException.class).hasMessageContaining("either market");
        verify(sent, never()).save(any());
    }

    @Test
    void oneChannelIsEnoughAndAStoryIsMarkedOnce() {
        when(slack.send(any(), any())).thenReturn(true);
        service.sendDailyDigest();
        verify(sent, times(1)).save(any());
        verify(telegram, times(2)).send(any(), any());
    }
}
