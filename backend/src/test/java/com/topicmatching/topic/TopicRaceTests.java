package com.topicmatching.topic;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;

import com.topicmatching.admission.AdmissionService;
import com.topicmatching.application.ApplicationService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.Race;
import com.topicmatching.support.Race.Outcome;

/** Requests about the same teacher or topic (NFR-02). All invariants are checked after every round. */
class TopicRaceTests extends TopicScenario {

    @Autowired
    private ApplicationService applicationService;

    @Autowired
    private AdmissionService admissionService;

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

    @ConcurrentTest
    @DisplayName("TOP-9 学生提交志愿，同时管理员撤下题目：撤下的题目上没有 SUBMITTED 的志愿，计数为 0")
    void applyingMeetsTheWithdrawal() throws Exception {
        List<Long> students = testData.participants(batchId, testData.major("网络"), 6);
        long topicId = approvedTopic(1);
        testData.stage(roundId, "FILLING");
        List<Callable<Object>> requests = new ArrayList<>();
        students.stream().map(testData::studentUser).forEach(student ->
                requests.add(() -> {
                    pauseBriefly();
                    return applicationService.save(student, roundId, topicId, null);
                }));
        requests.add(() -> {
            pauseBriefly();
            return topicService.withdrawAsAdmin(admin, topicId);
        });

        List<String> results = results(Race.run(requests));

        assertThat(results).last().isEqualTo("ok");
        assertThat(results).isSubsetOf("ok", "NOT_FOUND");
        assertThat(jdbcTemplate.queryForList("SELECT CONCAT(status, ' ', reason_code) FROM application", String.class))
                .hasSize(Collections.frequency(results, "ok") - 1)
                .allMatch("CANCELLED TOPIC_WITHDRAWN"::equals);
        assertThat(jdbcTemplate.queryForList("SELECT active_count FROM round_topic_limit", Integer.class))
                .containsExactly(0);
    }

    @ConcurrentTest
    @DisplayName("AC-77 预分配与教师修改已通过的题目同时到达：恰好一个成功，待审核的题目上没有录取")
    void assigningInAdvanceMeetsAChangeOfTheTopic() throws Exception {
        long topicId = approvedTopic(1);
        long studentId = jdbcTemplate.queryForObject(
                "SELECT MIN(student_id) FROM batch_student WHERE major_id = ?", Long.class, computing);

        List<Outcome<Object>> outcomes = Race.run(List.<Callable<Object>>of(
                () -> admissionService.assign(admin, batchId, studentId, topicId, "竞赛预选", false),
                () -> topicService.update(teacher, topicId, request("新名称", 1))));

        assertThat(results(outcomes)).containsExactlyInAnyOrder("ok", "INVALID_STATE_TRANSITION");
        assertThat(jdbcTemplate.queryForObject("SELECT CONCAT(review_status, ' ', occupied) FROM topic", String.class))
                .isIn("APPROVED 1", "PENDING_REVIEW 0");
    }

    /** Lets the withdrawal come before, between or after the applications. */
    private static void pauseBriefly() throws InterruptedException {
        Thread.sleep(ThreadLocalRandom.current().nextInt(8));
    }

    /** {@code ok} or the error code of each request. */
    private static List<String> results(List<Outcome<Object>> outcomes) {
        return outcomes.stream().map(outcome -> outcome.succeeded() ? "ok" : codeOf(outcome.error())).toList();
    }

    private static String codeOf(Throwable error) {
        return error instanceof BusinessException exception ? exception.getCode().name() : error.toString();
    }
}
