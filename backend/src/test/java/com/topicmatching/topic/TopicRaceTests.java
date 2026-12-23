package com.topicmatching.topic;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.Race;
import com.topicmatching.support.Race.Outcome;

/** Requests about the same teacher or topic (NFR-02). All invariants are checked after every round. */
class TopicRaceTests extends TopicScenario {

    @ConcurrentTest
    @DisplayName("BR-07 同一教师的两道题目同时提交，容量合计只够一道：恰好一个成功")
    void twoTopicsForTheLastPlaces() throws Exception {
        long first = draft(2);
        long second = draft(2);

        List<Outcome<Object>> outcomes = Race.run(Stream.of(first, second)
                .<Callable<Object>>map(topicId -> () -> topicService.submit(teacher, topicId)).toList());

        assertThat(results(outcomes)).containsExactlyInAnyOrder("ok", "QUOTA_SUM_EXCEEDED");
        assertThat(List.of(statusOf(first), statusOf(second))).containsExactlyInAnyOrder("PENDING_REVIEW", "DRAFT");
    }

    /** {@code ok} or the error code of each request. */
    private static List<String> results(List<Outcome<Object>> outcomes) {
        return outcomes.stream().map(outcome -> outcome.succeeded() ? "ok" : codeOf(outcome.error())).toList();
    }

    private static String codeOf(Throwable error) {
        return error instanceof BusinessException exception ? exception.getCode().name() : error.toString();
    }
}
