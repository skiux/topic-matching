package com.topicmatching.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@SpringJUnitConfig(ConcurrentTestTests.Config.class)
class ConcurrentTestTests {

    private static final AtomicInteger ROUNDS = new AtomicInteger();
    private static final AtomicInteger CHECKS = new AtomicInteger();

    @ConcurrentTest
    @DisplayName("每轮结束后执行不变量检查")
    void everyRoundIsFollowedByTheInvariantChecks() {
        ROUNDS.incrementAndGet();
    }

    @AfterEach
    void checksHaveRun() {
        assertThat(CHECKS).hasValue(ROUNDS.get());
    }

    @Configuration(proxyBeanMethods = false)
    static class Config {

        @Bean
        InvariantCheck countingCheck() {
            return CHECKS::incrementAndGet;
        }
    }
}
