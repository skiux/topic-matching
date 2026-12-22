package com.topicmatching.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class TimeConfigTests {

    @Autowired
    private Clock clock;

    @Autowired
    private AppProperties appProperties;

    @Test
    @DisplayName("时钟为 UTC，精度为毫秒，与 DATETIME(3) 一致")
    void clockTicksInUtcMilliseconds() {
        assertThat(clock.getZone()).isEqualTo(ZoneOffset.UTC);
        Instant now = clock.instant();
        assertThat(now).isEqualTo(now.truncatedTo(ChronoUnit.MILLIS));
        assertThat(now).isCloseTo(Instant.now(), within(1, ChronoUnit.MINUTES));
    }

    @Test
    @DisplayName("业务时区为 Asia/Shanghai")
    void businessZone() {
        assertThat(appProperties.businessZone()).isEqualTo(ZoneId.of("Asia/Shanghai"));
    }
}
