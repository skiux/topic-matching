package com.topicmatching.common.config;

import java.time.Clock;
import java.time.ZoneOffset;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AppProperties.class)
class TimeConfig {

    /**
     * The only source of the current time (ADR 0003). It ticks in milliseconds, the precision of the
     * DATETIME(3) columns, so a stored time equals the one the application used.
     */
    @Bean
    Clock clock() {
        return Clock.tickMillis(ZoneOffset.UTC);
    }
}
