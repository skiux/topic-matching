package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.admission.AdmissionService;
import com.topicmatching.application.ApplicationService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.ReconciliationInvariant;
import com.topicmatching.support.TestData;

/**
 * A batch with two dual selection rounds in the filling stage of the first one. There are four students and four
 * topics with one place each, all of the teacher T001.
 */
@SpringBootTest
abstract class RoundScenario {

    @Autowired
    protected AdvanceService advanceService;

    @Autowired
    protected BatchService batchService;

    @Autowired
    protected ApplicationService applicationService;

    @Autowired
    protected AdmissionService admissionService;

    @Autowired
    protected TestData testData;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected DatabaseCleaner databaseCleaner;

    @Autowired
    protected ReconciliationInvariant reconciliation;

    @Autowired
    protected Clock clock;

    protected long admin;
    protected long teacher;
    protected long batchId;
    protected List<Round> rounds;
    protected long firstRound;
    protected long secondRound;
    protected List<Long> students;
    protected final List<Long> topics = new ArrayList<>();

    @BeforeEach
    void beginTheFirstRound() {
        databaseCleaner.clean();
        admin = testData.admin("root-admin");
        BatchDetails batch = batchService.save("2027 届", 2, clock.instant().minus(Duration.ofDays(1)), admin);
        batchId = batch.batch().getId();
        rounds = batch.schedule().rounds();
        firstRound = rounds.get(0).getId();
        secondRound = rounds.get(1).getId();
        batchService.start(batchId, admin);
        long majorId = testData.major("计算机");
        students = testData.participants(batchId, majorId, 4).stream().map(testData::studentUser).toList();
        long teacherId = testData.teacher("T001");
        teacher = testData.teacherUser(teacherId);
        testData.teacherQuota(batchId, teacherId, 20);
        Stream.generate(() -> testData.topic(batchId, teacherId, 1, majorId)).limit(4).forEach(topics::add);
        advance();
    }

    protected void beginTheSecondRound() {
        advanceTo(Stage.CLOSED);
        advance();
    }

    protected void advanceTo(Stage stage) {
        while (batchService.get(batchId).currentStage().stage() != stage) {
            advance();
        }
    }

    /**
     * In the filling stage: each of the first students applies for a topic of its own. The teacher admits all of
     * them in the first processing stage.
     *
     * @return the ids of the admissions
     */
    protected List<Long> admitStudents(long roundId, int count) {
        List<Long> requested = IntStream.range(0, count).mapToObj(index -> applicationService
                .save(students.get(index), roundId, topics.get(index), null).getId()).toList();
        advance();
        return requested.stream().map(application -> admissionService.admit(teacher, application).getId()).toList();
    }

    /** Goes on to the next stage of the batch. */
    protected BatchDetails advance() {
        BatchDetails batch = batchService.get(batchId);
        StageRef next = batch.schedule().next(batch.currentStage());
        return advanceService.advance(rounds.get(next.roundNo() - 1).getId(), batch.currentStage(), null, admin);
    }

    /** Returns the id of the application. */
    protected long apply(int student, int topic) {
        return applicationService.save(students.get(student), firstRound, topics.get(topic), null).getId();
    }

    /** For example {@code 7 RETURNED TEACHER}. */
    protected List<String> applications() {
        return jdbcTemplate.queryForList(
                "SELECT CONCAT_WS(' ', id, status, reason_code) FROM application ORDER BY id", String.class);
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
