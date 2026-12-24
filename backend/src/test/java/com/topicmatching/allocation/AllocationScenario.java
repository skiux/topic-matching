package com.topicmatching.allocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.ReconciliationInvariant;
import com.topicmatching.support.TestData;

/**
 * An allocation round whose filling stage is over. Whatever the seed is, the plan contains every kind of result:
 *
 * <ul>
 * <li>S1 and S2 (computer science) both want topic A and then topic B, which have one place each;
 * <li>S3 (software) has no preferences. The topics D, E and F are open to software, but the teacher of F has
 * returned an application of S3;
 * <li>S4 (mathematics) has no preferences either, and the only topic for mathematics, G, is taken by S5;
 * <li>S6 (software) is excluded.
 * </ul>
 */
@SpringBootTest
abstract class AllocationScenario {

    @Autowired
    protected AllocationService allocationService;

    @Autowired
    protected TestData testData;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected DatabaseCleaner databaseCleaner;

    @Autowired
    protected ReconciliationInvariant reconciliation;

    protected long admin;
    protected long batchId;
    protected long dualSelectionRound;
    protected long roundId;
    protected final Map<String, Long> students = new HashMap<>();
    protected final Map<String, Long> topics = new HashMap<>();

    @BeforeEach
    void endTheFillingStage() {
        databaseCleaner.clean();
        admin = testData.admin("root-admin");
        batchId = testData.batch();
        dualSelectionRound = testData.dualSelectionRound(batchId, 1);
        roundId = testData.allocationRound(batchId, 2);
        jdbcTemplate.update("UPDATE selection_round SET default_application_limit = 6");

        long computing = testData.major("计算机");
        long software = testData.major("软件");
        long mathematics = testData.major("数学");
        student("S1", computing);
        student("S2", computing);
        student("S3", software);
        student("S4", mathematics);
        student("S5", mathematics);
        student("S6", software);
        long teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 20);
        List.of("A", "B").forEach(title -> topic(title, teacherId, computing));
        List.of("D", "E", "F").forEach(title -> topic(title, teacherId, software));
        topic("G", teacherId, mathematics);

        testData.exclude("S6");
        testData.application(dualSelectionRound, students.get("S3"), topics.get("F"), 1, "RETURNED", "TEACHER");
        testData.admission(apply(dualSelectionRound, "S5", "G", 1), "EFFECTIVE");
        jdbcTemplate.update("UPDATE application SET status = 'CONFIRMED' WHERE student_id = ?", students.get("S5"));
        jdbcTemplate.update("UPDATE batch_student SET match_status = 'MATCHED' WHERE student_id = ?",
                students.get("S5"));
        jdbcTemplate.update("UPDATE teacher_quota SET occupied = 1");
        jdbcTemplate.update("UPDATE topic SET occupied = 1 WHERE id = ?", topics.get("G"));
        jdbcTemplate.update("UPDATE topic_major_quota SET occupied = 1 WHERE topic_id = ?", topics.get("G"));
        testData.stage(dualSelectionRound, "CLOSED");
        for (String student : List.of("S1", "S2")) {
            apply(roundId, student, "A", 1);
            apply(roundId, student, "B", 2);
        }
        testData.stage(roundId, "PREF_CLOSED");
        reconciliation.verify();
    }

    protected void student(String number, long majorId) {
        long studentId = testData.student(number, majorId);
        testData.participant(batchId, studentId);
        students.put(number, studentId);
    }

    private void topic(String title, long teacherId, long majorId) {
        long topicId = testData.topic(batchId, teacherId, 1, majorId);
        jdbcTemplate.update("UPDATE topic SET title = ? WHERE id = ?", title, topicId);
        topics.put(title, topicId);
    }

    /** Returns the id of the submitted application. */
    protected long apply(long round, String student, String topic, int rank) {
        jdbcTemplate.update("""
                UPDATE round_topic_limit SET active_count = active_count + 1 WHERE round_id = ? AND topic_id = ?
                """, round, topics.get(topic));
        return testData.application(round, students.get(student), topics.get(topic), rank, "SUBMITTED", null);
    }

    /** Commits the latest plan. */
    protected AllocationRun commit() {
        Long run = jdbcTemplate.queryForObject("SELECT COALESCE(MAX(id), 0) FROM allocation_run", Long.class);
        return allocationService.commit(roundId, run, admin);
    }

    /** Confirms that there is no place for S4. */
    protected AllocationRun freeze() {
        return allocationService.freeze(roundId, "人工兜底", admin);
    }

    /** In the order of processing, for example {@code S1 ALLOCATION_PREFERENCE B 2 1:TOPIC_FULL}. */
    protected List<String> details(AllocationRun run) {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', s.student_no, d.match_type, t.title, d.preference_rank, d.candidate_count,
                                 d.drawn_index, NULLIF(d.preference_misses, ''), d.unmatched_reason_code)
                FROM allocation_detail d
                JOIN student s ON s.id = d.student_id
                LEFT JOIN topic t ON t.id = d.topic_id
                WHERE d.run_id = ?
                ORDER BY d.sequence_no
                """, String.class, run.getId());
    }

    /** For example {@code S1 MATCHED}. */
    protected List<String> matchStatuses() {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT(s.student_no, ' ', bs.match_status)
                FROM batch_student bs
                JOIN student s ON s.id = bs.student_id
                ORDER BY s.student_no
                """, String.class);
    }

    protected String stage() {
        return jdbcTemplate.queryForObject("SELECT CONCAT(stage, ' ', status) FROM selection_round WHERE id = ?",
                String.class, roundId);
    }

    /** Also checks that the rejected request has changed nothing. */
    protected void assertRejected(ErrorCode code, ThrowingCallable request, String... reasons) {
        Object before = testData.businessRows();
        assertThatThrownBy(request).isInstanceOfSatisfying(BusinessException.class, exception -> {
            assertThat(exception.getCode()).isEqualTo(code);
            assertThat(exception.getErrors()).extracting(ErrorItem::reason).containsExactly(reasons);
        });
        assertThat(testData.businessRows()).isEqualTo(before);
    }
}
