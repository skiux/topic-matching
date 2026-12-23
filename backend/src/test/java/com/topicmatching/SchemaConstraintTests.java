package com.topicmatching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.util.List;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/** The constraints of docs/design/database.md, section 3: the last line of defence behind the services. */
@SpringBootTest
class SchemaConstraintTests {

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long majorId;
    private long studentId;
    private long batchId;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        majorId = testData.major("计算机");
        studentId = testData.student("S001", majorId);
        batchId = testData.batch();
    }

    @Test
    @DisplayName("同一批次的轮次序号唯一")
    void roundNumbersAreUniqueInABatch() {
        testData.dualSelectionRound(batchId, 1);

        assertDuplicate("uk_selection_round_no", () -> testData.dualSelectionRound(batchId, 1));
    }

    @Test
    @DisplayName("学生在同一批次只有一条参与记录")
    void aStudentJoinsABatchOnce() {
        testData.participant(batchId, studentId);

        assertDuplicate("batch_student.PRIMARY", () -> testData.participant(batchId, studentId));
    }

    @Test
    @DisplayName("每个批次每个专业只有一条冻结人数")
    void majorCountsAreUniqueInABatch() {
        String insert = """
                INSERT INTO batch_major_count (batch_id, major_id, participant_count, frozen_at)
                VALUES (?, ?, 1, NOW(3))
                """;
        jdbcTemplate.update(insert, batchId, majorId);

        assertDuplicate("batch_major_count.PRIMARY", () -> jdbcTemplate.update(insert, batchId, majorId));
    }

    @Test
    @DisplayName("已占用不能超过教师名额、题目容量和专业的有效配额，也不能小于 0")
    void occupiedStaysWithinTheCapacity() {
        long teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 1);
        testData.participant(batchId, studentId);
        testData.topic(batchId, teacherId, 1, majorId);

        for (String table : List.of("teacher_quota", "topic", "topic_major_quota")) {
            String update = "UPDATE " + table + " SET occupied = occupied + ?";
            jdbcTemplate.update(update, 1);
            assertCheckViolation("ck_" + table + "_occupied", () -> jdbcTemplate.update(update, 1));
            jdbcTemplate.update(update, -1);
            assertThatThrownBy(() -> jdbcTemplate.update(update, -1))
                    .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("out of range");
        }
    }

    @Test
    @DisplayName("有效志愿数不能超过选报上限")
    void activeApplicationsStayWithinTheLimit() {
        testData.dualSelectionRound(batchId, 1);
        testData.topic(batchId, testData.teacher("T001"), 1, majorId);

        jdbcTemplate.update("UPDATE round_topic_limit SET active_count = 6");
        assertCheckViolation("ck_round_topic_limit_active",
                () -> jdbcTemplate.update("UPDATE round_topic_limit SET active_count = 7"));
    }

    @Test
    @DisplayName("同一轮次、同一学生、同一题目只有一条志愿记录，与状态无关")
    void oneApplicationPerRoundStudentAndTopic() {
        String insert = """
                INSERT INTO application
                    (round_id, student_id, topic_id, preference_rank, status, submitted_at, updated_at)
                VALUES (1, ?, ?, 1, ?, NOW(3), NOW(3))
                """;
        jdbcTemplate.update(insert, studentId, 1, "WITHDRAWN");
        jdbcTemplate.update(insert, studentId, 2, "SUBMITTED");

        assertDuplicate("uk_application", () -> jdbcTemplate.update(insert, studentId, 1, "SUBMITTED"));
    }

    @Test
    @DisplayName("每名学生在批次内至多一条有效录取；已取消和已解除的不限条数")
    void oneActiveAdmissionPerStudentAndBatch() {
        String insert = """
                INSERT INTO admission
                    (batch_id, student_id, topic_id, teacher_id, major_id, source, status, created_at)
                VALUES (?, ?, 1, 1, ?, 'MANUAL', ?, NOW(3))
                """;
        for (String status : List.of("CANCELLED", "CANCELLED", "REVOKED", "REVOKED", "PENDING")) {
            jdbcTemplate.update(insert, batchId, studentId, majorId, status);
        }
        assertDuplicate("uk_admission_active",
                () -> jdbcTemplate.update(insert, batchId, studentId, majorId, "EFFECTIVE"));

        jdbcTemplate.update("UPDATE admission SET status = 'CANCELLED' WHERE status = 'PENDING'");
        jdbcTemplate.update(insert, batchId, studentId, majorId, "EFFECTIVE");
    }

    @Test
    @DisplayName("每个调剂轮至多一条 PLANNED、一条 COMMITTED 的运行记录；已作废的不限条数")
    void oneCurrentAllocationRunPerRound() {
        long roundId = testData.allocationRound(batchId, 1);
        String insert = """
                INSERT INTO allocation_run (batch_id, round_id, run_no, status, algorithm_version, seed, snapshot_json,
                                            input_sha256, snapshot_sha256, pool_size, preference_count, random_count,
                                            unassigned_count, triggered_by, started_at, finished_at)
                VALUES (?, ?, ?, ?, 'ALLOC-RSD-1', 1, '{}', '', '', 0, 0, 0, 0, 1, NOW(3), NOW(3))
                """;
        List<String> statuses = List.of("VOIDED", "VOIDED", "PLANNED", "COMMITTED");
        for (int runNo = 1; runNo <= statuses.size(); runNo++) {
            jdbcTemplate.update(insert, batchId, roundId, runNo, statuses.get(runNo - 1));
        }

        assertDuplicate("uk_allocation_run_planned", () -> jdbcTemplate.update(insert, batchId, roundId, 5, "PLANNED"));
        assertDuplicate("uk_allocation_run_committed",
                () -> jdbcTemplate.update(insert, batchId, roundId, 5, "COMMITTED"));
        assertDuplicate("uk_allocation_run_no", () -> jdbcTemplate.update(insert, batchId, roundId, 1, "VOIDED"));
    }

    private static void assertCheckViolation(String constraint, ThrowingCallable statement) {
        assertThatThrownBy(statement).isInstanceOf(DataAccessException.class).hasMessageContaining(constraint)
                .rootCause().isInstanceOfSatisfying(SQLException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(3819));
    }

    private static void assertDuplicate(String key, ThrowingCallable statement) {
        assertThatThrownBy(statement).isInstanceOf(DuplicateKeyException.class).hasMessageContaining(key);
    }
}
