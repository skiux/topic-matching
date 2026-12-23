package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.admission.AdmissionService;
import com.topicmatching.allocation.AllocationService;
import com.topicmatching.application.ApplicationService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.person.ParticipantService;
import com.topicmatching.publication.PublicationService;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.support.BusinessLogCheck;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.ReconciliationInvariant;
import com.topicmatching.support.TestData;
import com.topicmatching.topic.TopicService;

/**
 * Everybody does something at random, possible or not, from the first round until nothing is left to do. Whatever
 * happens, the data stay consistent, and the batch can be brought to its end.
 */
@SpringBootTest
class RandomOperationsTests {

    private static final int STEPS = 250;

    @Autowired
    private BatchService batchService;

    @Autowired
    private AdvanceService advanceService;

    @Autowired
    private CloseService closeService;

    @Autowired
    private AllocationService allocationService;

    @Autowired
    private ApplicationService applicationService;

    @Autowired
    private AdmissionService admissionService;

    @Autowired
    private ParticipantService participantService;

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private TopicService topicService;

    @Autowired
    private PublicationService publicationService;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private ReconciliationInvariant reconciliation;

    @Autowired
    private BusinessLogCheck businessLog;

    @Autowired
    private Clock clock;

    private Random random;
    private long admin;
    private long batchId;
    private List<Round> rounds;

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3, 4})
    @DisplayName("§10.3、BR-14 随机的操作序列：每一步之后不变量都成立，流水首尾相接；任何时候都可以继续到批次结束")
    void keepsTheInvariants(long seed) {
        random = new Random(seed);
        createBatch();
        for (int step = 0; step < STEPS; step++) {
            try {
                operation().run();
            } catch (BusinessException e) {
                // A request that is refused, as many of them are
            }
            reconciliation.verify();
        }
        businessLog.verify();

        while (rounds().get(rounds.size() - 1).getStatus() != RoundStatus.CLOSED) {
            goOn();
        }
        ids("SELECT student_id FROM batch_student WHERE match_status = 'MANUAL'")
                .forEach(student -> participantService.exclude(batchId, student, "没有题目", admin));
        publicationService.saveFinal(batchId, admin);
        assertThat(closeService.close(batchId, admin).batch().getStatus()).isEqualTo(BatchStatus.CLOSED);
        businessLog.verify();
    }

    /** Eight students of two majors in the first filling stage; one of them has got a topic in advance. */
    private void createBatch() {
        databaseCleaner.clean();
        admin = testData.admin("root-admin");
        BatchDetails batch = batchService.save("2027 届", 2, clock.instant().minus(Duration.ofDays(1)), admin);
        batchId = batch.batch().getId();
        rounds = batch.schedule().rounds();
        batchService.start(batchId, admin);
        long computing = testData.major("计算机");
        long software = testData.major("软件");
        testData.participants(batchId, computing, 4);
        testData.participants(batchId, software, 4);
        for (String teacherNo : List.of("T1", "T2")) {
            long teacherId = testData.teacher(teacherNo);
            testData.teacherQuota(batchId, teacherId, 30);
            testData.topic(batchId, teacherId, 1, computing);
            testData.topic(batchId, teacherId, 1, software);
            testData.topic(batchId, teacherId, 1 + random.nextInt(2), computing, software);
            testData.topic(batchId, teacherId, 1 + random.nextInt(2), computing, software);
        }
        long forEverybody =
                anyId("SELECT topic_id FROM topic_eligible_major GROUP BY topic_id HAVING COUNT(*) = 2");
        admissionService.assign(admin, batchId, anyId("SELECT student_id FROM batch_student"), forEverybody, "竞赛预选",
                false);
        goOn();
    }

    /** Goes to the next stage of the batch, whatever the numbers say. */
    private void goOn() {
        BatchDetails batch = batchService.get(batchId);
        StageRef present = batch.currentStage();
        StageRef next = batch.schedule().next(present);
        long allocationRound = rounds.get(rounds.size() - 1).getId();
        if (next != null) {
            advanceService.advance(rounds.get(next.roundNo() - 1).getId(), present, "名额不足", admin);
        } else if (present.stage() == Stage.FROZEN) {
            allocationService.commit(allocationRound, anyId("SELECT MAX(id) FROM allocation_run"), admin);
        } else if (present.stage() == Stage.PREF_CLOSED) {
            allocationService.freeze(allocationRound, "名额不足", admin);
        }
    }

    /** With an application, an admission and so on that exist, but not always one that fits. */
    private Runnable operation() {
        Stage stage = batchService.get(batchId).currentStage().stage();
        long studentId = anyId("SELECT student_id FROM batch_student");
        long topicId = anyId("SELECT id FROM topic");
        long application = anyId("SELECT id FROM application ORDER BY status = 'SUBMITTED' DESC, id DESC LIMIT 12");
        long admission = anyId("SELECT id FROM admission ORDER BY active_flag DESC, id DESC LIMIT 6");
        int dice = random.nextInt(100);
        if (dice < 7) {
            return this::goOn;
        }
        if (dice < 25) {
            int capacity = 1 + random.nextInt(3);
            return switch (dice) {
                case 7 -> () -> topicService.withdrawAsAdmin(admin, topicId);
                case 8, 9, 10 -> () -> quotaService.updateTopicCapacity(topicId, capacity, admin);
                case 11, 12 -> () -> participantService.exclude(batchId, studentId, "休学", admin);
                case 13, 14, 15 -> () -> participantService.readmit(batchId, studentId, "复学", admin);
                case 16, 17, 18 -> () -> admissionService.revoke(admin, admission, "录错");
                case 19, 20 -> () -> participantService.updateMajor(batchId, studentId,
                        anyId("SELECT id FROM major"), "录错", admin);
                case 21 -> () -> testData.endTime(roundInProgress());
                default -> () -> admissionService.assign(admin, batchId, studentId, topicId, "协商", dice == 24);
            };
        }
        return switch (stage) {
            case FILLING, PREF_FILLING -> fill(studentId, topicId, application);
            case PROCESSING_1, PROCESSING_2, PROCESSING_3 -> dice < 70
                    ? () -> admissionService.admit(teacherOf(application), application)
                    : () -> applicationService.returnToStudent(teacherOf(application), application, "方向不符");
            case CONFIRMING -> dice < 60
                    ? () -> admissionService.confirm(studentOf(admission), admission)
                    : () -> admissionService.decline(studentOf(admission), admission);
            case PREF_CLOSED, FROZEN -> dice < 30 ? this::goOn
                    : () -> allocationService.voidPlan(anyId("SELECT id FROM allocation_run"), "调整名额", admin);
            default -> () -> admissionService.assign(admin, batchId, studentId, topicId, "协商", true);
        };
    }

    private Runnable fill(long studentId, long topicId, long application) {
        long user = testData.studentUser(studentId);
        long roundId = roundInProgress();
        List<Long> own = new ArrayList<>(ids("""
                SELECT id FROM application WHERE round_id = ? AND student_id = ? AND status = 'SUBMITTED'
                """, roundId, studentId));
        Collections.shuffle(own, random);
        return switch (random.nextInt(8)) {
            case 0 -> () -> applicationService.withdraw(userOf(application), application);
            case 1 -> () -> applicationService.updateOrder(user, roundId, own);
            default -> () -> applicationService.save(user, roundId, topicId, null);
        };
    }

    private List<Round> rounds() {
        return batchService.get(batchId).schedule().rounds();
    }

    private long roundInProgress() {
        return anyId("SELECT id FROM selection_round WHERE status = 'IN_PROGRESS'");
    }

    private long teacherOf(long application) {
        return anyId("""
                SELECT p.user_id
                FROM application a
                JOIN topic t ON t.id = a.topic_id
                JOIN teacher p ON p.id = t.teacher_id
                WHERE a.id = ?
                """, application);
    }

    private long userOf(long application) {
        return anyId("SELECT s.user_id FROM application a JOIN student s ON s.id = a.student_id WHERE a.id = ?",
                application);
    }

    private long studentOf(long admission) {
        return anyId("SELECT s.user_id FROM admission a JOIN student s ON s.id = a.student_id WHERE a.id = ?",
                admission);
    }

    /** One of the ids; 0, which does not exist, if there is none. */
    private long anyId(String sql, Object... parameters) {
        List<Long> ids = ids(sql, parameters);
        return ids.isEmpty() ? 0 : ids.get(random.nextInt(ids.size()));
    }

    private List<Long> ids(String sql, Object... parameters) {
        return jdbcTemplate.queryForList(sql, Long.class, parameters);
    }
}
