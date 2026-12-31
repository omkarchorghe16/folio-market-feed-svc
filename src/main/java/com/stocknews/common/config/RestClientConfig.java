package com.stocknews.common.config;

import com.stocknews.ai.AiUsageInterceptor;
import com.stocknews.ai.ResearchProperties;
import com.stocknews.common.logging.OutboundCallLoggingInterceptor;
import com.stocknews.marketdata.india.groww.GrowwProperties;
import com.stocknews.marketdata.india.nse.NseProperties;
import com.stocknews.marketdata.india.tapetide.TapetideProperties;
import com.stocknews.marketdata.us.nasdaq.NasdaqProperties;
import com.stocknews.marketdata.us.sec.SecProperties;
import com.stocknews.mutualfund.nav.MfApiProperties;
import com.stocknews.common.resilience.ProviderResilience;
import com.stocknews.common.resilience.ProviderResilienceInterceptor;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.observation.ObservationRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Configuration for Spring 6.1+ RestClient with timeout, circuit breaker per provider host and retry of a GET.
 */
@Configuration
@RequiredArgsConstructor
public class RestClientConfig {
    private final AppProperties appProperties;

    private final TapetideProperties tapetideProperties;

    private final NseProperties nseProperties;

    private final NasdaqProperties nasdaqProperties;

    private final ResearchProperties researchProperties;

    private final GrowwProperties growwProperties;

    private final MfApiProperties mfApiProperties;

    private final SecProperties secProperties;

    private final ObservationRegistry observationRegistry;

    private final ProviderResilience providerResilience;

    private final MeterRegistry meterRegistry;

    /**
     * Provider metrics are told apart by host ({@code client_name}) only. A request URL can hold a secret
     * (Slack webhook, Telegram bot token, API key in the query), so it must never become a metric tag.
     */
    @Bean
    static MeterFilter clientUriTagFilter() {
        return new MeterFilter() {
            @Override
            public Meter.Id map(Meter.Id id) {
                if (!id.getName().startsWith("http.client.requests")) {
                    return id;
                }
                Tags tags = Tags.empty();
                for (Tag tag : id.getTagsAsIterable()) {
                    if (!"uri".equals(tag.getKey())) {
                        tags = tags.and(tag);
                    }
                }
                return id.replaceTags(tags);
            }
        };
    }

    @Bean
    @Primary
    public RestClient restClient() {
        return withTimeout(appProperties.getApis().getTimeoutSeconds());
    }

    /** Tapetide tool calls (financial statements, profiles) can take longer than the default API timeout. */
    @Bean
    public RestClient tapetideRestClient() {
        return withTimeout(tapetideProperties.getTimeoutSeconds());
    }

    /** NSE symbol-list CSV downloads (a few hundred KB each). */
    @Bean
    public RestClient nseRestClient() {
        return withTimeout(nseProperties.getTimeoutSeconds());
    }

    /** Nasdaq Trader symbol-directory downloads (about 350 KB and 550 KB). */
    @Bean
    public RestClient nasdaqRestClient() {
        return withTimeout(nasdaqProperties.getTimeoutSeconds());
    }

    /** Gemini and Groq take far longer to write an analysis than other APIs take to answer. */
    @Bean
    public RestClient aiRestClient(AiUsageInterceptor usageInterceptor) {
        // Innermost, so that it counts what really leaves, not a call the circuit breaker stopped.
        return withTimeout(researchProperties.getTimeoutSeconds()).mutate().requestInterceptor(usageInterceptor).build();
    }

    /** Groww's internal mutual fund API; a fund's page data is about 270 KB. */
    @Bean
    public RestClient growwRestClient() {
        return withTimeout(growwProperties.getTimeoutSeconds());
    }

    /** mfapi.in, past NAVs; a plan's whole history is about 150 KB. */
    @Bean
    public RestClient mfApiRestClient() {
        return withTimeout(mfApiProperties.getTimeoutSeconds());
    }

    /** SEC EDGAR, fund portfolios; a report is a few hundred KB, up to some MB. */
    @Bean
    public RestClient secRestClient() {
        return withTimeout(secProperties.getTimeoutSeconds());
    }

    private RestClient withTimeout(int timeoutSeconds) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(timeoutSeconds));
        requestFactory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
        return RestClient.builder()
                .requestFactory(requestFactory)
                .observationRegistry(observationRegistry)
                .requestInterceptor(new OutboundCallLoggingInterceptor())
                // Last: a retry runs only what follows it, which is the request itself.
                .requestInterceptor(new ProviderResilienceInterceptor(providerResilience, meterRegistry))
                .build();
    }
}
