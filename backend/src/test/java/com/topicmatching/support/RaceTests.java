package com.topicmatching.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RaceTests {

    @Test
    @DisplayName("所有任务同时在运行，而不是一个接一个")
    void tasksOverlap() throws Exception {
        CountDownLatch allRunning = new CountDownLatch(8);
        Callable<Boolean> task = () -> {
            allRunning.countDown();
            return allRunning.await(5, TimeUnit.SECONDS);
        };

        assertThat(Race.run(Collections.nCopies(8, task))).hasSize(8).allMatch(Race.Outcome::value);
    }

    @Test
    @DisplayName("按任务顺序返回结果，异常不影响其他任务")
    void reportsValuesAndErrorsInTaskOrder() throws Exception {
        IllegalStateException failure = new IllegalStateException("expected");

        List<Race.Outcome<String>> outcomes = Race.run(List.<Callable<String>>of(
                () -> "first",
                () -> {
                    throw failure;
                },
                () -> "third"));

        assertThat(outcomes).containsExactly(new Race.Outcome<>("first", null), new Race.Outcome<>(null, failure),
                new Race.Outcome<>("third", null));
    }
}
