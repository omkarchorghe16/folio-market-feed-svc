package com.stocknews.ai;

import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Gives {@link AiMetrics} the application's meter registry (Spring calls every {@link MeterBinder} with it). */
@Configuration
class AiMetricsConfig {

    @Bean
    MeterBinder aiMetricsBinder() {
        return AiMetrics::use;
    }
}
