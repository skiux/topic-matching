package com.topicmatching.admission;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import com.topicmatching.batch.BatchGuard;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.support.ConcurrentTest;
import com.topicmatching.support.Race;
import com.topicmatching.support.Race.Outcome;

/** Requests that compete for the same places (NFR-02). All invariants are checked after every round. */
class SelectionRaceTests extends SelectionScenario {

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private BatchGuard batchGuard;

    @Autowired
    private TransactionTemplate transaction;

    @ConcurrentTest
    @DisplayName("AC-05 两名学生同时提交某题的第 6 个选报名额：恰好一人成功")
    void theLastApplicationOfATopic() throws Exception {
        long topicId = topic();
        testData.stage(roundId, "FILLING");
        List<Long> students = otherStudents(7);
        students.subList(0, 5).forEach(user -> applicationService.save(user, roundId, topicId, null));

        List<Outcome<Object>> outcomes = Race.run(List.of(
                () -> applicationService.save(students.get(5), roundId, topicId, null),
                () -> applicationService.save(students.get(6), roundId, topicId, null)));

        assertThat(results(outcomes)).containsExactlyInAnyOrder("ok", "APPLICATION_LIMIT_REACHED");
        assertThat(countersOf(topicId)).endsWith(6);
    }

    @ConcurrentTest
    @DisplayName("AC-38 学生已有 K − 1 个有效志愿时同时提交两题：恰好一个成功")
    void theLastApplicationOfAStudent() throws Exception {
        apply(topic());
        apply(topic());
        long third = topic();
        long fourth = topic();

        List<Outcome<Object>> outcomes = Race.run(List.of(
                () -> applicationService.save(student, roundId, third, null),
                () -> applicationService.save(student, roundId, fourth, null)));

        assertThat(results(outcomes)).containsExactlyInAnyOrder("ok", "PREFERENCE_LIMIT_REACHED");
        assertThat(applications()).hasSize(3);
    }

    @ConcurrentTest
    @DisplayName("AC-09 八个线程争抢题目的最后一个名额：恰好一个成功，其余的申请仍为 SUBMITTED")
    void theLastPlaceOfATopic() throws Exception {
        long topicId = topic();
        testData.stage(roundId, "FILLING");
        jdbcTemplate.update("UPDATE round_topic_limit SET application_limit = 8");
        List<Long> requested = otherStudents(8).stream()
                .map(user -> applicationService.save(user, roundId, topicId, null).getId()).toList();
        testData.stage(roundId, "PROCESSING_1");
        int entries = testData.operationLogs().size();

        List<Outcome<Object>> outcomes = Race.run(requested.stream()
                .<Callable<Object>>map(applicationId -> () -> admissionService.admit(teacher, applicationId)).toList());

        assertThat(results(outcomes)).containsOnlyOnce("ok").hasSize(8)
                .filteredOn(result -> !result.equals("ok")).containsOnly("TOPIC_QUOTA_EXHAUSTED");
        assertThat(countersOf(topicId)).containsExactly(1, 1, 1, 8);
        assertThat(admissions()).containsExactly("PENDING");
        assertThat(applications()).containsOnlyOnce("ADMITTED").filteredOn("SUBMITTED"::equals).hasSize(7);
        assertThat(testData.operationLogs()).hasSize(entries + 1);
    }

    @ConcurrentTest
    @DisplayName("AC-10 同一学生的两条申请被两名教师同时录取：恰好一个成功，另一条申请取消")
    void twoTeachersWantTheSameStudent() throws Exception {
        long otherTeacherId = testData.teacher("T002");
        testData.teacherQuota(batchId, otherTeacherId, 5);
        long otherTeacher = testData.teacherUser(otherTeacherId);
        long otherTopic = testData.topic(batchId, otherTeacherId, 1, majorId);
        long first = apply(topic());
        long second = apply(otherTopic);
        // The stages keep this from happening; the service has to be safe without them
        jdbcTemplate.update("UPDATE application SET preference_rank = 1");
        testData.stage(roundId, "PROCESSING_1");

        List<Outcome<Object>> outcomes = Race.run(List.of(
                () -> admissionService.admit(teacher, first),
                () -> admissionService.admit(otherTeacher, second)));

        assertThat(results(outcomes)).containsExactlyInAnyOrder("ok", "STUDENT_ALREADY_ADMITTED");
        assertThat(admissions()).containsExactly("PENDING");
        assertThat(applications()).containsExactlyInAnyOrder("ADMITTED", "CANCELLED STUDENT_ADMITTED");
    }

    @ConcurrentTest
    @DisplayName("教师同时录取和退回同一申请：恰好一个成功，另一个 INVALID_STATE_TRANSITION")
    void admittingMeetsReturning() throws Exception {
        long topicId = topic();
        long applicationId = apply(topicId);
        testData.processingStage(applicationId);

        List<Outcome<Object>> outcomes = Race.run(List.of(
                () -> admissionService.admit(teacher, applicationId),
                () -> applicationService.returnToStudent(teacher, applicationId, null)));

        if (outcomes.get(0).succeeded()) {
            assertThat(results(outcomes)).containsExactly("ok", "INVALID_STATE_TRANSITION");
            assertThat(applications()).containsExactly("ADMITTED");
            assertThat(countersOf(topicId)).containsExactly(1, 1, 1, 1);
        } else {
            assertThat(results(outcomes)).containsExactly("INVALID_STATE_TRANSITION", "ok");
            assertThat(applications()).containsExactly("RETURNED TEACHER");
            assertThat(countersOf(topicId)).containsExactly(0, 0, 0, 0);
        }
    }

    @ConcurrentTest
    @DisplayName("AC-37 学生撤回，同时推进到 PROCESSING_1 并录取同一申请：先完成的一方决定结果")
    void withdrawingMeetsTheEndOfTheStage() throws Exception {
        long topicId = topic();
        long applicationId = apply(topicId);

        AtomicReference<String> seenWhenAdvancing = new AtomicReference<>();
        List<Outcome<Object>> outcomes = Race.run(List.of(
                () -> applicationService.withdraw(student, applicationId),
                () -> {
                    pauseBriefly();
                    seenWhenAdvancing.set(advanceToProcessing());
                    return admissionService.admit(teacher, applicationId);
                }));

        // What the stage change finds is final: nothing that began before it may still be under way
        assertThat(seenWhenAdvancing.get()).isEqualTo(outcomes.get(0).succeeded() ? "WITHDRAWN" : "SUBMITTED");
        if (outcomes.get(0).succeeded()) {
            assertThat(results(outcomes)).containsExactly("ok", "INVALID_STATE_TRANSITION");
            assertThat(applications()).containsExactly("WITHDRAWN");
            assertThat(admissions()).isEmpty();
            assertThat(countersOf(topicId)).containsExactly(0, 0, 0, 0);
        } else {
            assertThat(results(outcomes)).containsExactly("STAGE_CLOSED", "ok");
            assertThat(applications()).containsExactly("ADMITTED");
            assertThat(admissions()).containsExactly("PENDING");
            assertThat(countersOf(topicId)).containsExactly(1, 1, 1, 1);
        }
    }

    @ConcurrentTest
    @DisplayName("AC-40 人工兜底阶段调低容量，同时指派学生到最后一个名额：先完成的一方决定结果")
    void loweringTheCapacityMeetsAnAssignment() throws Exception {
        long topicId = testData.topic(batchId, teacherId, 2, majorId);
        long admitted = testData.student("S002", majorId);
        testData.participant(batchId, admitted);
        leaveToTheAdministrator();
        admissionService.assign(admin, batchId, admitted, topicId, "原因", false);

        List<Outcome<Object>> outcomes = Race.run(List.of(
                () -> admissionService.assign(admin, batchId, studentId, topicId, "原因", false),
                () -> {
                    pauseBriefly();
                    quotaService.updateTopicCapacity(topicId, 1, admin);
                    return null;
                }));

        Integer capacity = jdbcTemplate.queryForObject("SELECT capacity FROM topic", Integer.class);
        if (outcomes.get(0).succeeded()) {
            assertThat(results(outcomes)).containsExactly("ok", "CAPACITY_BELOW_OCCUPIED");
            assertThat(capacity).isEqualTo(2);
            assertThat(countersOf(topicId)).startsWith(2, 2, 2);
        } else {
            assertThat(results(outcomes)).containsExactly("TOPIC_QUOTA_EXHAUSTED", "ok");
            assertThat(capacity).isEqualTo(1);
            assertThat(countersOf(topicId)).startsWith(1, 1, 1);
        }
    }

    @ConcurrentTest
    @DisplayName("BR-07 同时调增同一教师的两道题目，容量之和只够其中一道：恰好一个成功")
    void theCapacitiesOfATeacherGrowTogether() throws Exception {
        long first = topic();
        long second = topic();
        jdbcTemplate.update("UPDATE teacher_quota SET capacity = 3");

        List<Outcome<Object>> outcomes = Race.run(Stream.of(first, second).<Callable<Object>>map(topicId -> () -> {
            quotaService.updateTopicCapacity(topicId, 2, admin);
            return null;
        }).toList());

        assertThat(results(outcomes)).containsExactlyInAnyOrder("ok", "QUOTA_SUM_EXCEEDED");
    }

    @ConcurrentTest
    @DisplayName("提交在等待选报计数时题目容量调增：按提交时的余量判断，提交成功")
    void theCapacityGrowsWhileASubmissionWaits() throws Exception {
        long topicId = topic();
        testData.stage(roundId, "FILLING");
        jdbcTemplate.update("UPDATE teacher_quota SET occupied = 1");
        jdbcTemplate.update("UPDATE topic SET occupied = 1");
        jdbcTemplate.update("UPDATE topic_major_quota SET occupied = 1");

        List<Outcome<Object>> outcomes = Race.run(List.of(
                () -> {
                    Thread.sleep(50);
                    return applicationService.save(student, roundId, topicId, null);
                },
                () -> transaction.execute(status -> {
                    jdbcTemplate.update("UPDATE round_topic_limit SET active_count = active_count");
                    sleep(150);
                    jdbcTemplate.update("UPDATE topic SET capacity = 2");
                    jdbcTemplate.update("UPDATE topic_major_quota SET calculated_quota = 2");
                    return null;
                })));
        jdbcTemplate.update("UPDATE teacher_quota SET occupied = 0");
        jdbcTemplate.update("UPDATE topic SET occupied = 0");
        jdbcTemplate.update("UPDATE topic_major_quota SET occupied = 0");

        assertThat(results(outcomes)).containsExactly("ok", "ok");
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Lets either request be the first one; otherwise it is always the one with fewer queries before its lock. */
    private static void pauseBriefly() throws InterruptedException {
        Thread.sleep(ThreadLocalRandom.current().nextInt(4));
    }

    /** The accounts of new participants. */
    private List<Long> otherStudents(int count) {
        List<Long> users = new ArrayList<>();
        testData.participants(batchId, majorId, count).forEach(id -> users.add(testData.studentUser(id)));
        return users;
    }

    /**
     * Only what decides the race: the stage changes under the exclusive lock on the batch.
     *
     * @return the status of the application at that moment
     */
    private String advanceToProcessing() {
        return transaction.execute(status -> {
            batchGuard.lockExclusive(batchId);
            testData.stage(roundId, "PROCESSING_1");
            return applications().get(0);
        });
    }

    /** {@code ok} or the error code of each request. */
    private static List<String> results(List<Outcome<Object>> outcomes) {
        return outcomes.stream().map(outcome -> outcome.succeeded() ? "ok" : codeOf(outcome.error())).toList();
    }

    private static String codeOf(Throwable error) {
        return error instanceof BusinessException exception ? exception.getCode().name() : error.toString();
    }
}
