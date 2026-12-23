package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.quota.ApplicationLimitService;
import com.topicmatching.quota.TopicLimit;

/** The filling stage of the allocation round. The first student has a topic, the other three are left. */
class AllocationPreferenceTests extends RoundScenario {

    @Autowired
    private ApplicationLimitService applicationLimitService;

    private long allocationRound;

    @BeforeEach
    void leaveThreeStudents() {
        long majorId = jdbcTemplate.queryForObject("SELECT id FROM major", Long.class);
        long teacherId = jdbcTemplate.queryForObject("SELECT id FROM teacher", Long.class);
        topics.add(testData.topic(batchId, teacherId, 1, majorId));
        long admission = admitStudents(firstRound, 1).get(0);
        advanceTo(Stage.CONFIRMING);
        admissionService.confirm(students.get(0), admission);
        beginTheSecondRound();
        advanceTo(Stage.CLOSED);
        allocationRound = rounds.get(2).getId();
    }

    @Test
    @DisplayName("AS-1、BR-10 调剂志愿填报开始：没有选报上限的题目取参与学生人数，逐题设置的保留；流水记录默认值")
    void fixesTheLimits() {
        applicationLimitService.updateLimits(allocationRound, List.of(new TopicLimit(topics.get(1), 2)), admin);

        BatchDetails batch = advance();

        assertThat(batch.currentStage()).isEqualTo(new StageRef(3, Stage.PREF_FILLING));
        assertThat(batch.schedule().rounds()).extracting(Round::getStatus)
                .containsExactly(RoundStatus.CLOSED, RoundStatus.CLOSED, RoundStatus.IN_PROGRESS);
        assertThat(limits()).containsExactly(4, 2, 4, 4, 4);
        assertThat(testData.operationLogs()).last().asString().contains("\"applicationLimit\": 4");
        assertRejected(ErrorCode.STAGE_CLOSED, () -> applicationLimitService.updateLimits(allocationRound,
                List.of(new TopicLimit(topics.get(1), 3)), admin));
    }

    @Test
    @DisplayName("BR-10 调剂轮设置了默认上限时，全部题目取该值")
    void keepsTheConfiguredLimit() {
        BatchSchedule schedule = batchService.get(batchId).schedule();
        batchService.updateRounds(batchId, schedule.rounds().stream().limit(2).map(Round::settings).toList(),
                new RoundSettings(2, 1), null, admin);

        advance();

        assertThat(limits()).containsOnly(1);
        applyFor(1, 1);
        assertRejected(ErrorCode.APPLICATION_LIMIT_REACHED, () -> applyFor(2, 1));
        applyFor(1, 2);
        assertRejected(ErrorCode.PREFERENCE_LIMIT_REACHED, () -> applyFor(1, 3));
    }

    @Test
    @DisplayName("AC-64 ②③⑥ 第 4 个调剂志愿和已匹配学生的提交被拒绝；排序、撤回后推进，序号规范化，之后不能再修改")
    void collectsThePreferences() {
        advance();
        long a = applyFor(1, 1);
        long b = applyFor(1, 2);
        long c = applyFor(1, 3);
        assertRejected(ErrorCode.PREFERENCE_LIMIT_REACHED, () -> applyFor(1, 4));
        assertRejected(ErrorCode.STUDENT_ALREADY_ADMITTED, () -> applyFor(0, 1));
        applicationService.updateOrder(students.get(1), allocationRound, List.of(c, a, b));
        applicationService.withdraw(students.get(1), a);
        assertThat(rankOf(c)).isEqualTo(1);
        assertThat(rankOf(b)).isEqualTo(3);

        BatchDetails batch = advance();

        assertThat(batch.currentStage()).isEqualTo(new StageRef(3, Stage.PREF_CLOSED));
        assertThat(batch.stageEndAt()).isNull();
        assertThat(batch.schedule().rounds().get(2).getStatus()).isEqualTo(RoundStatus.IN_PROGRESS);
        assertThat(rankOf(c)).isEqualTo(1);
        assertThat(rankOf(b)).isEqualTo(2);
        assertThat(testData.operationLogs()).last().asString().contains("\"renumberedApplications\": 1");
        assertRejected(ErrorCode.STAGE_CLOSED, () -> applicationService.withdraw(students.get(1), b));
        assertRejected(ErrorCode.STAGE_CLOSED,
                () -> applicationService.updateOrder(students.get(1), allocationRound, List.of(b, c)));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> applyFor(2, 1));
        reconciliation.verify();
    }

    private long applyFor(int student, int topic) {
        return applicationService.save(students.get(student), allocationRound, topics.get(topic), null).getId();
    }

    private int rankOf(long applicationId) {
        return applicationService.get(applicationId).getPreferenceRank();
    }

    private List<Integer> limits() {
        return jdbcTemplate.queryForList("""
                SELECT application_limit FROM round_topic_limit WHERE round_id = ? ORDER BY topic_id
                """, Integer.class, allocationRound);
    }
}
