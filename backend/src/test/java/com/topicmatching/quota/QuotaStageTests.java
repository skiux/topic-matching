package com.topicmatching.quota;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/**
 * When quotas and limits may be changed (BR-02): a teacher with a quota of 5 and a topic for one major with a
 * capacity of 3 and an override of 2, in a batch with two dual selection rounds and an allocation round.
 */
@SpringBootTest
class QuotaStageTests {

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private TeacherQuotaService teacherQuotaService;

    @Autowired
    private ApplicationLimitService applicationLimitService;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long majorId;
    private long batchId;
    private long firstRound;
    private long secondRound;
    private long allocationRound;
    private long teacherId;
    private long topicId;
    private long admin;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        majorId = testData.major("计算机");
        batchId = testData.batch();
        testData.participants(batchId, majorId, 3);
        firstRound = testData.dualSelectionRound(batchId, 1);
        secondRound = testData.dualSelectionRound(batchId, 2);
        allocationRound = testData.allocationRound(batchId, 3);
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 5);
        topicId = testData.topic(batchId, teacherId, 3, majorId);
        admin = testData.admin("root-admin");
        jdbcTemplate.update("UPDATE topic_major_quota SET override_quota = 2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"FILLING", "PROCESSING_1", "CONFIRMING"})
    @DisplayName("AC-33 ③④ 轮次进行中：调减名额、容量或专业配额返回 STAGE_CLOSED，配置不变；调增成功")
    void onlyRaisesDuringARound(String stage) {
        testData.stage(firstRound, stage);

        assertRejected(ErrorCode.STAGE_CLOSED, () -> updateTeacherQuota(4));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> quotaService.updateTopicCapacity(topicId, 2, admin));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> override(1));

        updateTeacherQuota(6);
        quotaService.updateTopicCapacity(topicId, 4, admin);
        // Without the override the quota is the calculated one, which is higher
        override(null);
        assertThat(values()).containsExactly(6, 4, 4);
        assertRejected(ErrorCode.STAGE_CLOSED, () -> override(3));
    }

    @Test
    @DisplayName("BR-02 第一轮前、两轮之间和人工兜底阶段可以调减；调剂轮进行中不能")
    void lowersOutsideTheRounds() {
        updateTeacherQuota(20);
        lowerEverything();
        for (long roundId : List.of(firstRound, secondRound)) {
            testData.stage(roundId, "CLOSED");
            lowerEverything();
        }

        testData.stage(allocationRound, "PREF_CLOSED");
        assertRejected(ErrorCode.STAGE_CLOSED, () -> updateTeacherQuota(1));
        testData.stage(allocationRound, "COMMITTED");
        lowerEverything();
    }

    @Test
    @DisplayName("轮次进行中重复提交现值：成功，不写入；同时低于已占用时先报告 STAGE_CLOSED")
    void theStageIsCheckedAfterRepetitionsAndBeforeThePlaces() {
        testData.stage(firstRound, "PROCESSING_1");
        jdbcTemplate.update("UPDATE teacher_quota SET occupied = 2");
        jdbcTemplate.update("UPDATE topic SET occupied = 2");
        jdbcTemplate.update("UPDATE topic_major_quota SET occupied = 2");
        Object before = testData.businessRows();

        updateTeacherQuota(5);
        quotaService.updateTopicCapacity(topicId, 3, admin);
        override(2);
        assertThat(testData.businessRows()).isEqualTo(before);

        assertRejected(ErrorCode.STAGE_CLOSED, () -> updateTeacherQuota(1));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> quotaService.updateTopicCapacity(topicId, 1, admin));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> override(1));
    }

    @Test
    @DisplayName("待审核的题目：调整容量不生成也不改动专业配额；不能覆盖专业配额，INVALID_STATE_TRANSITION")
    void aTopicPendingReviewHasNoQuotas() {
        jdbcTemplate.update("UPDATE topic SET review_status = 'PENDING_REVIEW'");
        // Left over from an earlier approval; it must not get in the way
        jdbcTemplate.update("UPDATE topic_major_quota SET override_quota = 3, occupied = 3");
        List<?> quotas = testData.businessRows().get("topic_major_quota");
        quotaService.updateTopicCapacity(topicId, 1, admin);
        assertThat(testData.businessRows().get("topic_major_quota")).isEqualTo(quotas);
        assertThat(testData.operationLogs()).hasSize(1);

        jdbcTemplate.update("DELETE FROM topic_major_quota");
        quotaService.updateTopicCapacity(topicId, 2, admin);
        assertThat(testData.businessRows().get("topic_major_quota")).isEmpty();
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> override(1));
    }

    @Test
    @DisplayName("AC-33 ② 选报上限在该轮开始前可增可减并写入流水，开始后返回 STAGE_CLOSED；重复提交现值不写入")
    void limitsAreFrozenWhenTheirRoundStarts() {
        updateLimit(firstRound, 4);
        updateLimit(firstRound, 6);
        updateLimit(firstRound, 5);
        assertThat(testData.operationLogs()).hasSize(3).last().isEqualTo("UPDATE_APPLICATION_LIMIT APPLICATION_LIMIT "
                + topicId + " by root-admin {\"applicationLimit\": 6} -> {\"applicationLimit\": 5}");

        testData.stage(firstRound, "FILLING");
        Object before = testData.businessRows();
        updateLimit(firstRound, 5);
        assertThat(testData.businessRows()).isEqualTo(before);
        assertRejected(ErrorCode.STAGE_CLOSED, () -> updateLimit(firstRound, 4));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> updateLimit(firstRound, 6));

        updateLimit(secondRound, 9);
        testData.stage(firstRound, "CLOSED");
        assertRejected(ErrorCode.STAGE_CLOSED, () -> updateLimit(firstRound, 4));
        assertThat(limitOf(secondRound)).isEqualTo(9);
    }

    @Test
    @DisplayName("BR-10 第一轮的选报上限不超过 6；调剂轮没有默认值时也可以逐题设置")
    void theRangeOfALimit() {
        assertRejected(ErrorCode.VALIDATION_FAILED, () -> updateLimit(firstRound, 7));

        updateLimit(allocationRound, 30);
        assertThat(limitOf(allocationRound)).isEqualTo(30);
        assertThat(testData.operationLogs()).last().asString().endsWith("by root-admin -> {\"applicationLimit\": 30}");
    }

    @Test
    @DisplayName("选报上限只用于已通过的题目：INVALID_STATE_TRANSITION；其他批次的题目：NOT_FOUND")
    void onlyApprovedTopicsHaveALimit() {
        long otherBatch = testData.batch();
        testData.teacherQuota(otherBatch, teacherId, 1);
        long otherTopic = testData.topic(otherBatch, teacherId, 1, majorId);
        assertRejected(ErrorCode.NOT_FOUND, () -> applicationLimitService.updateLimits(firstRound,
                List.of(new TopicLimit(otherTopic, 1)), admin));
        assertRejected(ErrorCode.NOT_FOUND, () -> updateLimit(0, 1));

        jdbcTemplate.update("UPDATE topic SET review_status = 'PENDING_REVIEW'");
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> updateLimit(firstRound, 1));
    }

    @Test
    @DisplayName("批次已结束：重复提交现值的选报上限也返回 STAGE_CLOSED")
    void aClosedBatchKeepsItsLimits() {
        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");

        assertRejected(ErrorCode.STAGE_CLOSED, () -> updateLimit(firstRound, 6));
    }

    /** Lowers the teacher's quota, the quota of the major and the capacity of the topic by one each. */
    private void lowerEverything() {
        List<Integer> before = values();
        updateTeacherQuota(before.get(0) - 1);
        quotaService.updateTopicCapacity(topicId, 4, admin);
        override(4);
        override(3);
        quotaService.updateTopicCapacity(topicId, 3, admin);
        assertThat(values()).containsExactly(before.get(0) - 1, 3, 3);
    }

    /** The teacher's quota, the capacity of the topic and the effective quota of the major. */
    private List<Integer> values() {
        return jdbcTemplate.queryForList("""
                SELECT capacity FROM teacher_quota
                UNION ALL SELECT capacity FROM topic
                UNION ALL SELECT effective_quota FROM topic_major_quota
                """, Integer.class);
    }

    private Integer limitOf(long roundId) {
        return jdbcTemplate.queryForObject("SELECT application_limit FROM round_topic_limit WHERE round_id = ?",
                Integer.class, roundId);
    }

    private void updateTeacherQuota(int capacity) {
        teacherQuotaService.updateAll(batchId, List.of(new TeacherCapacity(teacherId, capacity)), admin);
    }

    private void override(Integer quota) {
        quotaService.updateOverrides(topicId, List.of(new MajorOverride(majorId, quota)), "原因", admin);
    }

    private void updateLimit(long roundId, int limit) {
        applicationLimitService.updateLimits(roundId, List.of(new TopicLimit(topicId, limit)), admin);
    }

    /** Also checks that the rejected request has changed nothing. */
    private void assertRejected(ErrorCode code, ThrowingCallable change) {
        Object before = testData.businessRows();
        assertThatThrownBy(change).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getCode()).isEqualTo(code));
        assertThat(testData.businessRows()).isEqualTo(before);
    }
}
