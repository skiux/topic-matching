package com.topicmatching.quota;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/** A batch with 12, 6 and 2 participants of three majors. */
@SpringBootTest
class QuotaAdjustmentTests {

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long computing;
    private long software;
    private long network;
    private long batchId;
    private long teacherId;
    private long admin;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        computing = testData.major("计算机");
        software = testData.major("软件");
        network = testData.major("网络");
        batchId = testData.batch();
        testData.participants(batchId, computing, 12);
        testData.participants(batchId, software, 6);
        testData.participants(batchId, network, 2);
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 5);
        admin = testData.admin("root-admin");
    }

    @Test
    @DisplayName("AC-33 ① 名额、容量、配额覆盖值调到低于已占用：CAPACITY_BELOW_OCCUPIED，配置不变，不写流水")
    void nothingFallsBelowTheOccupiedPlaces() {
        long topicId = topic(3);
        occupy(topicId, computing, 1);
        occupy(topicId, software, 1);

        assertRejected(ErrorCode.CAPACITY_BELOW_OCCUPIED,
                () -> quotaService.updateTeacherQuota(batchId, teacherId, 1, admin));
        // With a capacity of 1 each major would still have a quota of 1, so only the topic is too full
        assertRejected(ErrorCode.CAPACITY_BELOW_OCCUPIED, () -> quotaService.updateTopicCapacity(topicId, 1, admin));
        assertRejected(ErrorCode.CAPACITY_BELOW_OCCUPIED,
                () -> quotaService.updateMajorQuotaOverride(topicId, computing, 0, "原因", admin));

        assertThat(teacherCapacity()).isEqualTo(5);
        assertThat(topicCapacity(topicId)).isEqualTo(3);
        assertThat(quotasOf(topicId)).containsExactly("2", "1", "1");
        assertThat(testData.operationLogs()).isEmpty();
    }

    @Test
    @DisplayName("AC-33 ④、AC-53 ③ 调增题目容量：没有覆盖的专业配额按新容量重算，覆盖值不变，写入流水")
    void aLargerCapacityRaisesTheCalculatedQuotas() {
        long topicId = topic(2);
        assertThat(quotasOf(topicId)).containsExactly("2", "1", "1");
        quotaService.updateMajorQuotaOverride(topicId, network, 0, "该方向不适合", admin);

        quotaService.updateTopicCapacity(topicId, 4, admin);

        assertThat(topicCapacity(topicId)).isEqualTo(4);
        assertThat(quotasOf(topicId)).containsExactly("3", "2", "1 -> 0");
        assertThat(testData.operationLogs()).containsExactly(
                "OVERRIDE_MAJOR_QUOTA MAJOR_QUOTA " + network + " by root-admin"
                        + " {\"calculated\": 1} -> {\"override\": 0, \"calculated\": 1} 该方向不适合",
                "UPDATE_TOPIC_CAPACITY TOPIC " + topicId + " by root-admin {\"capacity\": 2} -> {\"capacity\": 4}");
    }

    @Test
    @DisplayName("AC-33 ⑤ 容量从 3 调为 2：高于新容量的覆盖值截断为 2 并记入流水，其余配额重算")
    void aSmallerCapacityLowersTheOverrides() {
        long topicId = topic(3);
        occupy(topicId, software, 1);
        quotaService.updateMajorQuotaOverride(topicId, software, 3, "原因", admin);

        quotaService.updateTopicCapacity(topicId, 2, admin);

        assertThat(quotasOf(topicId)).containsExactly("2", "1 -> 2", "1");
        assertThat(testData.operationLogs()).last().asString().isEqualTo(
                "UPDATE_TOPIC_CAPACITY TOPIC " + topicId + " by root-admin {\"capacity\": 3} -> {\"capacity\": 2}");
        assertThat(testData.operationLogs()).contains(
                "OVERRIDE_MAJOR_QUOTA MAJOR_QUOTA " + software + " by SYSTEM"
                        + " {\"override\": 3, \"calculated\": 1} -> {\"override\": 2, \"calculated\": 1}");
    }

    @Test
    @DisplayName("按新容量重算的专业配额低于该专业已占用：CAPACITY_BELOW_OCCUPIED，配置不变")
    void theRecalculatedQuotaMustCoverTheOccupiedPlaces() {
        long topicId = topic(4);
        occupy(topicId, computing, 3);

        assertRejected(ErrorCode.CAPACITY_BELOW_OCCUPIED, () -> quotaService.updateTopicCapacity(topicId, 3, admin));

        assertThat(topicCapacity(topicId)).isEqualTo(4);
        assertThat(quotasOf(topicId)).containsExactly("3", "2", "1");
        assertThat(testData.operationLogs()).isEmpty();
    }

    @Test
    @DisplayName("AC-02 ② 教师名额低于名下有效题目的容量之和：QUOTA_SUM_EXCEEDED；草稿和已撤下的题目不计入")
    void theTeacherQuotaCoversTheValidTopics() {
        topic(2);
        setReviewStatus(topic(1), "PENDING_REVIEW");
        setReviewStatus(topic(1), "DRAFT");
        setReviewStatus(topic(1), "WITHDRAWN");

        assertRejected(ErrorCode.QUOTA_SUM_EXCEEDED,
                () -> quotaService.updateTeacherQuota(batchId, teacherId, 2, admin));
        assertThat(teacherCapacity()).isEqualTo(5);

        quotaService.updateTeacherQuota(batchId, teacherId, 3, admin);
        assertThat(teacherCapacity()).isEqualTo(3);
        assertThat(testData.operationLogs()).containsExactly("UPDATE_TEACHER_QUOTA TEACHER_QUOTA " + teacherId
                + " by root-admin {\"capacity\": 5} -> {\"capacity\": 3}");
    }

    @Test
    @DisplayName("BR-07 调增题目容量使容量之和超过教师名额：QUOTA_SUM_EXCEEDED，配置不变")
    void theSumOfTheCapacitiesStaysWithinTheTeacherQuota() {
        topic(2);
        long topicId = topic(2);

        assertRejected(ErrorCode.QUOTA_SUM_EXCEEDED, () -> quotaService.updateTopicCapacity(topicId, 4, admin));
        assertThat(topicCapacity(topicId)).isEqualTo(2);
        assertThat(quotasOf(topicId)).containsExactly("2", "1", "1");

        quotaService.updateTopicCapacity(topicId, 3, admin);
        assertThat(topicCapacity(topicId)).isEqualTo(3);
    }

    @Test
    @DisplayName("教师名额同时低于已占用和容量之和：CAPACITY_BELOW_OCCUPIED")
    void occupiedPlacesAreReportedFirst() {
        occupy(topic(3), computing, 2);

        assertRejected(ErrorCode.CAPACITY_BELOW_OCCUPIED,
                () -> quotaService.updateTeacherQuota(batchId, teacherId, 1, admin));
    }

    @Test
    @DisplayName("BR-08 人数冻结之后，容量变化按冻结的人数重算")
    void usesTheFrozenParticipantCounts() {
        long topicId = topic(2);
        jdbcTemplate.update("""
                INSERT INTO batch_major_count (batch_id, major_id, participant_count, frozen_at)
                VALUES (?, ?, 1, NOW(3)), (?, ?, 1, NOW(3))
                """, batchId, computing, batchId, network);

        quotaService.updateTopicCapacity(topicId, 4, admin);

        assertThat(quotasOf(topicId)).containsExactly("2", "0", "2");
    }

    @Test
    @DisplayName("BR-08 覆盖值高于题目容量：VALIDATION_FAILED；取消覆盖后回到计算值")
    void overridesStayWithinTheCapacity() {
        long topicId = topic(3);

        assertRejected(ErrorCode.VALIDATION_FAILED,
                () -> quotaService.updateMajorQuotaOverride(topicId, computing, 4, "原因", admin));
        quotaService.updateMajorQuotaOverride(topicId, computing, 3, "原因", admin);
        assertThat(quotasOf(topicId)).containsExactly("2 -> 3", "1", "1");

        occupy(topicId, computing, 3);
        assertRejected(ErrorCode.CAPACITY_BELOW_OCCUPIED,
                () -> quotaService.updateMajorQuotaOverride(topicId, computing, null, "原因", admin));
        occupy(topicId, computing, -1);
        quotaService.updateMajorQuotaOverride(topicId, computing, null, "原因", admin);
        assertThat(quotasOf(topicId)).containsExactly("2", "1", "1");
        assertThat(jdbcTemplate.queryForList("""
                SELECT override_by FROM topic_major_quota
                WHERE override_by IS NOT NULL OR override_at IS NOT NULL OR override_reason IS NOT NULL
                """)).isEmpty();
    }

    @Test
    @DisplayName("值没有变化：不写流水；对象不存在：NOT_FOUND；题目已撤下：INVALID_STATE_TRANSITION")
    void unchangedValuesAndUnsuitableObjects() {
        long topicId = topic(2);

        quotaService.updateTeacherQuota(batchId, teacherId, 5, admin);
        quotaService.updateTopicCapacity(topicId, 2, admin);
        quotaService.updateMajorQuotaOverride(topicId, computing, null, "原因", admin);
        assertRejected(ErrorCode.NOT_FOUND, () -> quotaService.updateTeacherQuota(batchId, 0, 5, admin));
        assertRejected(ErrorCode.NOT_FOUND, () -> quotaService.updateTopicCapacity(0, 5, admin));
        assertRejected(ErrorCode.NOT_FOUND,
                () -> quotaService.updateMajorQuotaOverride(topicId, 0, 1, "原因", admin));
        setReviewStatus(topicId, "WITHDRAWN");
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> quotaService.updateTopicCapacity(topicId, 3, admin));

        assertThat(testData.operationLogs()).isEmpty();
    }

    private long topic(int capacity) {
        return testData.topic(batchId, teacherId, capacity, computing, software, network);
    }

    /** Changes the counters as if admissions existed. */
    private void occupy(long topicId, long majorId, int count) {
        jdbcTemplate.update("UPDATE teacher_quota SET occupied = occupied + ? WHERE teacher_id = ?", count, teacherId);
        jdbcTemplate.update("UPDATE topic SET occupied = occupied + ? WHERE id = ?", count, topicId);
        jdbcTemplate.update("UPDATE topic_major_quota SET occupied = occupied + ? WHERE topic_id = ? AND major_id = ?",
                count, topicId, majorId);
    }

    private void setReviewStatus(long topicId, String status) {
        jdbcTemplate.update("UPDATE topic SET review_status = ? WHERE id = ?", status, topicId);
    }

    private int teacherCapacity() {
        return jdbcTemplate.queryForObject("SELECT capacity FROM teacher_quota", Integer.class);
    }

    private int topicCapacity(long topicId) {
        return jdbcTemplate.queryForObject("SELECT capacity FROM topic WHERE id = ?", Integer.class, topicId);
    }

    /** The calculated quotas of computing, software and network, followed by the override if there is one. */
    private List<String> quotasOf(long topicId) {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' -> ', calculated_quota, override_quota)
                FROM topic_major_quota WHERE topic_id = ? ORDER BY major_id
                """, String.class, topicId);
    }

    private static void assertRejected(ErrorCode code, ThrowingCallable change) {
        assertThatThrownBy(change).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getCode()).isEqualTo(code));
    }
}
