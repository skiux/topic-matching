package com.topicmatching.admission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.application.ApplicationService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.ReconciliationInvariant;
import com.topicmatching.support.TestData;

/** A batch with one student and one teacher in its first round, driven through the services. */
@SpringBootTest
abstract class SelectionScenario {

    @Autowired
    protected AdmissionService admissionService;

    @Autowired
    protected ApplicationService applicationService;

    @Autowired
    protected TestData testData;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected ReconciliationInvariant reconciliation;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    protected long majorId;
    protected long batchId;
    protected long roundId;
    protected long teacherId;
    protected long studentId;
    protected long admin;
    protected long teacher;
    protected long student;

    @BeforeEach
    void createScenario() {
        databaseCleaner.clean();
        majorId = testData.major("计算机");
        batchId = testData.batch();
        roundId = testData.dualSelectionRound(batchId, 1);
        studentId = testData.student("S001", majorId);
        testData.participant(batchId, studentId);
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 5);
        admin = testData.admin("root-admin");
        teacher = testData.teacherUser(teacherId);
        student = testData.studentUser(studentId);
    }

    protected long topic() {
        return testData.topic(batchId, teacherId, 1, majorId);
    }

    protected long apply(long topicId) {
        testData.stage(roundId, "FILLING");
        return applicationService.save(student, roundId, topicId, null).getId();
    }

    protected Admission admit(long applicationId) {
        testData.stage(roundId, "PROCESSING_1");
        return admissionService.admit(teacher, applicationId);
    }

    protected Admission confirm(long admissionId) {
        testData.stage(roundId, "CONFIRMING");
        return admissionService.confirm(student, admissionId);
    }

    /** The student is left over after the allocation. */
    protected void leaveToTheAdministrator() {
        testData.stage(roundId, "CLOSED");
        testData.stage(testData.allocationRound(batchId, 9), "COMMITTED");
        jdbcTemplate.update("UPDATE batch_student SET match_status = 'MANUAL' WHERE match_status = 'UNMATCHED'");
    }

    /** The student's applications in the order they were made, for example {@code CANCELLED STUDENT_DECLINED}. */
    protected List<String> applications() {
        return jdbcTemplate.queryForList("SELECT CONCAT_WS(' ', status, reason_code) FROM application ORDER BY id",
                String.class);
    }

    protected List<String> admissions() {
        return jdbcTemplate.queryForList("SELECT status FROM admission ORDER BY id", String.class);
    }

    protected String matchStatus() {
        return jdbcTemplate.queryForObject("SELECT match_status FROM batch_student", String.class);
    }

    /** Occupied places of the teacher, the topic and the major in the topic, then the active applications. */
    protected List<Integer> countersOf(long topicId) {
        return jdbcTemplate.queryForList("""
                SELECT occupied FROM teacher_quota
                UNION ALL SELECT occupied FROM topic WHERE id = ?
                UNION ALL SELECT occupied FROM topic_major_quota WHERE topic_id = ?
                UNION ALL SELECT active_count FROM round_topic_limit WHERE topic_id = ?
                """, Integer.class, topicId, topicId, topicId);
    }

    /** Also checks that the rejected request has changed nothing. */
    protected void assertRejected(ErrorCode code, ThrowingCallable request) {
        Object before = testData.businessRows();
        assertThatThrownBy(request).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getCode()).isEqualTo(code));
        assertThat(testData.businessRows()).isEqualTo(before);
    }
}
