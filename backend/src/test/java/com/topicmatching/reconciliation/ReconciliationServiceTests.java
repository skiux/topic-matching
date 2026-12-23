package com.topicmatching.reconciliation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.TestData;

/**
 * A batch in its second round: every state occurs and everything reconciles. Each case then breaks the
 * data with one or two statements. Students, topics and teachers are found by their number or title.
 */
@SpringBootTest
@Transactional
class ReconciliationServiceTests {

    @Autowired
    private ReconciliationService reconciliationService;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    private long batchId;
    private long majorId;

    @BeforeEach
    void createReconciledBatch() {
        databaseCleaner.clean();
        batchId = testData.batch();
        majorId = testData.major("计算机");
        long confirmed = participant("confirmed", "MATCHED");
        long admitted = participant("admitted", "MATCHED");
        long declined = participant("declined", "UNMATCHED");
        long waiting = participant("waiting", "UNMATCHED");
        long excluded = participant("excluded", "EXCLUDED");

        long first = testData.dualSelectionRound(batchId, 1);
        long second = testData.dualSelectionRound(batchId, 2);
        testData.allocationRound(batchId, 3);
        jdbcTemplate.update("UPDATE selection_round SET status = 'CLOSED', stage = 'CLOSED' WHERE round_no = 1");
        jdbcTemplate.update(
                "UPDATE selection_round SET status = 'IN_PROGRESS', stage = 'PROCESSING_2' WHERE round_no = 2");

        long teacherA = testData.teacher("T-A");
        long teacherB = testData.teacher("T-B");
        testData.teacherQuota(batchId, teacherA, 3);
        testData.teacherQuota(batchId, teacherB, 1);
        long topicA = topic(teacherA, 2, "A");
        long topicB = topic(teacherB, 1, "B");
        long topicC = topic(teacherA, 1, "C");
        long withdrawn = topic(teacherA, 3, "W");
        jdbcTemplate.update("UPDATE topic SET review_status = 'WITHDRAWN' WHERE title = 'W'");

        testData.admission(testData.application(first, confirmed, topicA, 1, "CONFIRMED", null), "EFFECTIVE");
        testData.admission(testData.application(first, declined, topicA, 1, "CANCELLED", "STUDENT_DECLINED"),
                "CANCELLED");
        testData.application(first, waiting, withdrawn, 1, "CANCELLED", "TOPIC_WITHDRAWN");
        testData.admission(testData.application(second, admitted, topicB, 1, "ADMITTED", null), "PENDING");
        testData.application(second, declined, topicB, 2, "SUBMITTED", null);
        testData.application(second, declined, topicC, 3, "SUBMITTED", null);
        testData.application(second, waiting, topicB, 1, "RETURNED", "TEACHER");
        testData.application(second, waiting, topicA, 2, "SUBMITTED", null);
        testData.application(second, excluded, topicB, 1, "CANCELLED", "STUDENT_EXCLUDED");

        jdbcTemplate.update("UPDATE teacher_quota SET occupied = 1");
        jdbcTemplate.update("UPDATE topic SET occupied = 1 WHERE title IN ('A', 'B')");
        jdbcTemplate.update("UPDATE topic_major_quota SET occupied = 1 WHERE topic_id IN (?, ?)", topicA, topicB);
        activeCount(first, topicA, 1);
        activeCount(second, topicA, 1);
        activeCount(second, topicB, 2);
        activeCount(second, topicC, 1);
    }

    @Test
    @DisplayName("一致的数据：没有违例")
    void consistentDataHasNoViolations() {
        assertThat(reconciliationService.listViolations(batchId)).isEmpty();
    }

    @ParameterizedTest(name = "{0}：{1}")
    @DisplayName("每项核对都能报出对应的违例")
    @CsvSource(delimiter = '|', textBlock = """
            C1          | UPDATE batch_student SET match_status = 'UNMATCHED' WHERE student_id = {confirmed}
            C1          | UPDATE batch_student SET match_status = 'MATCHED' WHERE student_id = {waiting}
            C1          | DELETE FROM batch_student WHERE student_id = {confirmed}
            C2          | UPDATE application SET status = 'CONFIRMED' WHERE status = 'ADMITTED'
            C2          | UPDATE admission SET status = 'EFFECTIVE' WHERE status = 'PENDING'
            C3          | UPDATE selection_round SET stage = 'FILLING' WHERE round_no = 2
            C3          | UPDATE selection_round SET round_type = 'ALLOCATION' WHERE round_no = 2
            C4          | UPDATE batch_student SET match_status = 'ALLOCATING' WHERE student_id = {waiting}
            C5          | UPDATE batch_student SET match_status = 'MANUAL' WHERE student_id = {waiting}
            C5 C5       | UPDATE selection_round SET status = 'CLOSED', stage = 'SKIPPED' WHERE round_no = 3
            C4 C5 C5    | UPDATE batch_student SET match_status = 'ALLOCATING' WHERE student_id = {waiting}; \
                          UPDATE selection_round SET status = 'CLOSED', stage = 'COMMITTED' WHERE round_no = 3
            C6          | UPDATE teacher_quota SET occupied = 0 WHERE capacity = 1
            C6          | UPDATE topic SET occupied = 2 WHERE title = 'A'
            C6          | UPDATE topic_major_quota SET occupied = 0 WHERE topic_id = {A}
            C6          | DELETE FROM topic_major_quota WHERE topic_id = {A}
            C7          | UPDATE round_topic_limit SET active_count = 0 WHERE topic_id = {C}
            C7          | DELETE FROM round_topic_limit WHERE topic_id = {C}
            C8          | UPDATE selection_round SET preference_limit = 1 WHERE round_no = 2
            C8          | UPDATE application SET student_id = {admitted} WHERE topic_id = {C}; \
                          UPDATE selection_round SET preference_limit = 1 WHERE round_no = 2
            C9 C9 C9    | UPDATE selection_round SET stage = 'CONFIRMING' WHERE round_no = 2
            C3 C9 C9 C9 C9 | UPDATE selection_round SET status = 'CLOSED', stage = 'CLOSED' WHERE round_no = 2
            C10         | UPDATE selection_round SET stage = 'FROZEN' WHERE round_no = 3
            C11 C11     | UPDATE topic SET review_status = 'WITHDRAWN' WHERE title = 'A'
            C11         | UPDATE topic SET review_status = 'WITHDRAWN' WHERE title = 'C'
            C12         | UPDATE batch_student SET match_status = 'EXCLUDED' WHERE student_id = {waiting}
            C1 C12      | UPDATE batch_student SET match_status = 'EXCLUDED' WHERE student_id = {confirmed}
            C13         | UPDATE application SET reason_code = NULL WHERE status = 'RETURNED'
            C13 C13 C13 | UPDATE application SET reason_code = 'TEACHER' WHERE status = 'CANCELLED'
            C14         | UPDATE teacher_quota SET capacity = 2 WHERE capacity = 3
            C14         | UPDATE topic SET review_status = 'PENDING_REVIEW' WHERE title = 'W'
            """)
    void reportsEachViolation(String checks, String statement) {
        for (String part : statement.split(";")) {
            assertThat(jdbcTemplate.update(withIds(part))).isPositive();
        }

        assertThat(reconciliationService.listViolations(batchId).stream().map(Violation::check)
                .collect(Collectors.joining(" "))).isEqualTo(checks);
    }

    @Test
    @DisplayName("违例给出相关的 ID 和数字；其他批次的数据不影响结果")
    void violationsNameTheRowsOfTheBatch() {
        jdbcTemplate.update("UPDATE topic SET occupied = 2 WHERE title = 'A'");

        assertThat(reconciliationService.listViolations(batchId)).singleElement().satisfies(violation ->
                assertThat(violation.details())
                        .containsEntry("topic_id", jdbcTemplate.queryForObject(
                                "SELECT id FROM topic WHERE title = 'A'", Long.class))
                        .hasEntrySatisfying("occupied", value -> assertThat(value).hasToString("2"))
                        .hasEntrySatisfying("active_admissions", value -> assertThat(value).hasToString("1"))
                        .hasSize(3));
        assertThat(reconciliationService.listViolations(testData.batch())).isEmpty();
    }

    private long participant(String studentNo, String matchStatus) {
        long studentId = testData.student(studentNo, majorId);
        testData.participant(batchId, studentId);
        jdbcTemplate.update("UPDATE batch_student SET match_status = ? WHERE student_id = ?", matchStatus, studentId);
        return studentId;
    }

    private long topic(long teacherId, int capacity, String title) {
        long topicId = testData.topic(batchId, teacherId, capacity, majorId);
        jdbcTemplate.update("UPDATE topic SET title = ? WHERE id = ?", title, topicId);
        return topicId;
    }

    private void activeCount(long roundId, long topicId, int count) {
        jdbcTemplate.update("UPDATE round_topic_limit SET active_count = ? WHERE round_id = ? AND topic_id = ?",
                count, roundId, topicId);
    }

    /** Replaces {waiting} by the id of that student and {A} by the id of that topic. */
    private String withIds(String statement) {
        return statement
                .replaceAll("\\{([a-z]+)}", "(SELECT id FROM student WHERE student_no = '$1')")
                .replaceAll("\\{([A-Z])}", "(SELECT id FROM topic WHERE title = '$1')");
    }
}
