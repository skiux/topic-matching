package com.topicmatching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.ReconciliationInvariant;
import com.topicmatching.support.TestData;

/** One student in the filling stage of the first round, with three applications per student. */
@SpringBootTest
class ApplicationServiceTests {

    @Autowired
    private ApplicationService applicationService;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private ReconciliationInvariant reconciliation;

    private long majorId;
    private long batchId;
    private long roundId;
    private long teacherId;
    private long studentId;
    private long user;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        majorId = testData.major("计算机");
        batchId = testData.batch();
        roundId = testData.dualSelectionRound(batchId, 1);
        testData.stage(roundId, "FILLING");
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 20);
        studentId = testData.student("S001", majorId);
        testData.participant(batchId, studentId);
        user = testData.studentUser(studentId);
    }

    @Test
    @DisplayName("提交志愿：状态为 SUBMITTED，排在最后，两个有效志愿数加 1，写入流水")
    void submitsAnApplication() {
        long first = topic();
        long second = topic();

        applicationService.save(user, roundId, first, "感兴趣");
        Application application = applicationService.save(user, roundId, second, null);

        assertThat(applications()).containsExactly("1 SUBMITTED 感兴趣", "2 SUBMITTED");
        assertThat(activeCount(first)).isEqualTo(1);
        assertThat(activeCount(second)).isEqualTo(1);
        assertThat(testData.operationLogs()).hasSize(2).last().isEqualTo(
                "SUBMIT_APPLICATION APPLICATION " + application.getId() + " by S001 -> {\"status\": \"SUBMITTED\"}");
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-06 重复提交同一题目：DUPLICATE_APPLICATION，只有一条志愿，计数只加 1")
    void rejectsADuplicate() {
        long topicId = topic();
        applicationService.save(user, roundId, topicId, null);

        assertRejected(ErrorCode.DUPLICATE_APPLICATION, () -> applicationService.save(user, roundId, topicId, null));

        assertThat(applications()).containsExactly("1 SUBMITTED");
        assertThat(activeCount(topicId)).isEqualTo(1);
        assertThat(testData.operationLogs()).hasSize(1);
    }

    @Test
    @DisplayName("AC-28 撤回后两个计数各减 1；重报同一题复用原记录；重复撤回返回当前数据，不写流水")
    void withdrawsAndSubmitsAgain() {
        long topicId = topic();
        Application application = applicationService.save(user, roundId, topicId, "理由一");
        applicationService.save(user, roundId, topic(), null);

        applicationService.withdraw(user, application.getId());
        assertThat(applicationService.withdraw(user, application.getId()).getStatus())
                .isEqualTo(ApplicationStatus.WITHDRAWN);
        assertThat(applications()).containsExactly("1 WITHDRAWN 理由一", "2 SUBMITTED");
        assertThat(activeCount(topicId)).isZero();
        reconciliation.verify();

        Application again = applicationService.save(user, roundId, topicId, "理由二");
        assertThat(again.getId()).isEqualTo(application.getId());
        assertThat(applications()).containsExactly("2 SUBMITTED", "3 SUBMITTED 理由二");
        assertThat(activeCount(topicId)).isEqualTo(1);
        String entity = "_APPLICATION APPLICATION " + application.getId() + " by S001 ";
        assertThat(testData.operationLogs()).hasSize(4).endsWith(
                "WITHDRAW" + entity + "{\"status\": \"SUBMITTED\"} -> {\"status\": \"WITHDRAWN\"}",
                "SUBMIT" + entity + "{\"status\": \"WITHDRAWN\"} -> {\"status\": \"SUBMITTED\"}");
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-58 ①② 志愿数达到 K：PREFERENCE_LIMIT_REACHED；撤回一个后可以再提交")
    void limitsTheApplicationsOfAStudent() {
        Application first = applicationService.save(user, roundId, topic(), null);
        applicationService.save(user, roundId, topic(), null);
        applicationService.save(user, roundId, topic(), null);
        long fourth = topic();

        assertRejected(ErrorCode.PREFERENCE_LIMIT_REACHED, () -> applicationService.save(user, roundId, fourth, null));
        assertThat(activeCount(fourth)).isZero();

        applicationService.withdraw(user, first.getId());
        applicationService.save(user, roundId, fourth, null);
        assertThat(activeCount(fourth)).isEqualTo(1);
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-59 一次保存顺序 B、A、C：序号为 1、2、3，写一条流水；顺序不变时不写")
    void savesTheOrder() {
        long a = applicationService.save(user, roundId, topic(), "A").getId();
        long b = applicationService.save(user, roundId, topic(), "B").getId();
        long c = applicationService.save(user, roundId, topic(), "C").getId();

        applicationService.updateOrder(user, roundId, List.of(b, a, c));
        applicationService.updateOrder(user, roundId, List.of(b, a, c));

        assertThat(applications()).containsExactly("1 SUBMITTED B", "2 SUBMITTED A", "3 SUBMITTED C");
        assertThat(testData.operationLogs()).hasSize(4).last().isEqualTo(
                "REORDER_APPLICATIONS ROUND " + roundId + " by S001 {\"order\": [" + a + ", " + b + ", " + c
                        + "]} -> {\"order\": [" + b + ", " + a + ", " + c + "]}");
    }

    @Test
    @DisplayName("保存顺序须恰好包含全部 SUBMITTED 的志愿：多、少为 INVALID_STATE_TRANSITION，重复为 VALIDATION_FAILED")
    void theOrderContainsAllSubmittedApplications() {
        long a = applicationService.save(user, roundId, topic(), null).getId();
        long b = applicationService.save(user, roundId, topic(), null).getId();
        long withdrawn = applicationService.save(user, roundId, topic(), null).getId();
        applicationService.withdraw(user, withdrawn);

        for (List<Long> order : List.of(List.of(b), List.of(b, a, withdrawn), List.<Long>of())) {
            assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                    () -> applicationService.updateOrder(user, roundId, order));
        }
        assertRejected(ErrorCode.VALIDATION_FAILED,
                () -> applicationService.updateOrder(user, roundId, List.of(b, a, b)));
        assertThat(applications()).containsExactly("1 SUBMITTED", "2 SUBMITTED", "3 WITHDRAWN");
    }

    @Test
    @DisplayName("AC-80 题目或本专业余量为 0：拒绝，志愿和计数不变")
    void needsPlacesLeft() {
        long full = topic();
        long majorFull = topic();
        jdbcTemplate.update("UPDATE topic SET occupied = capacity WHERE id = ?", full);
        jdbcTemplate.update("UPDATE topic_major_quota SET occupied = effective_quota WHERE topic_id = ?", majorFull);

        assertRejected(ErrorCode.TOPIC_QUOTA_EXHAUSTED, () -> applicationService.save(user, roundId, full, null));
        assertRejected(ErrorCode.MAJOR_QUOTA_EXHAUSTED, () -> applicationService.save(user, roundId, majorFull, null));

        assertThat(applications()).isEmpty();
        assertThat(activeCount(full)).isZero();
        assertThat(activeCount(majorFull)).isZero();
        assertThat(testData.operationLogs()).isEmpty();
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource({"RETURNED, TEACHER, false", "CANCELLED, STUDENT_DECLINED, false", "RETURNED, PHASE_TIMEOUT, true",
            "CANCELLED, CONFIRM_TIMEOUT, true", "CANCELLED, ADMIN_REVOKED, true", "WITHDRAWN, , true"})
    @DisplayName("AC-60、BR-17 上一轮被教师退回或拒绝过录取的题目不能再报，其他结果可以")
    void someTopicsCannotBeAppliedForAgain(String status, String reason, boolean allowed) {
        long nextRound = testData.dualSelectionRound(batchId, 2);
        long topicId = topic();
        testData.application(roundId, studentId, topicId, 1, status, reason);
        testData.stage(roundId, "CLOSED");
        testData.stage(nextRound, "FILLING");

        if (allowed) {
            applicationService.save(user, nextRound, topicId, null);
            assertThat(jdbcTemplate.queryForList("""
                    SELECT CONCAT_WS(' ', r.round_no, a.status, a.reason_code)
                    FROM application a JOIN selection_round r ON r.id = a.round_id ORDER BY r.round_no
                    """, String.class)).containsExactly("1 " + status + (reason == null ? "" : " " + reason),
                    "2 SUBMITTED");
            reconciliation.verify();
        } else {
            assertRejected(ErrorCode.REAPPLY_NOT_ALLOWED,
                    () -> applicationService.save(user, nextRound, topicId, null));
        }
    }

    @Test
    @DisplayName("同一轮中已取消的志愿是终态：再报同一题返回 INVALID_STATE_TRANSITION")
    void aCancelledApplicationCannotBeSubmittedAgain() {
        long topicId = topic();
        testData.application(roundId, studentId, topicId, 1, "CANCELLED", "STUDENT_EXCLUDED");

        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> applicationService.save(user, roundId, topicId, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROCESSING_1", "CONFIRMING", "CLOSED", "PREF_CLOSED", "FROZEN", "COMMITTED"})
    @DisplayName("不在填报阶段：提交、撤回和调整顺序都返回 STAGE_CLOSED")
    void onlyTheFillingStageAcceptsChanges(String stage) {
        long applicationId = applicationService.save(user, roundId, topic(), null).getId();
        long other = topic();
        testData.stage(roundId, stage);

        assertRejected(ErrorCode.STAGE_CLOSED, () -> applicationService.save(user, roundId, other, null));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> applicationService.withdraw(user, applicationId));
        assertRejected(ErrorCode.STAGE_CLOSED,
                () -> applicationService.updateOrder(user, roundId, List.of(applicationId)));
    }

    @Test
    @DisplayName("AC-14 填报的时间窗已过、尚未推进：提交、撤回和调整顺序都返回 STAGE_CLOSED")
    void theTimeOfTheFillingStageLimitsChanges() {
        long applicationId = applicationService.save(user, roundId, topic(), null).getId();
        long other = topic();
        testData.endTime(roundId);

        assertRejected(ErrorCode.STAGE_CLOSED, () -> applicationService.save(user, roundId, other, null));
        assertRejected(ErrorCode.STAGE_CLOSED, () -> applicationService.withdraw(user, applicationId));
        assertRejected(ErrorCode.STAGE_CLOSED,
                () -> applicationService.updateOrder(user, roundId, List.of(applicationId)));
    }

    @Test
    @DisplayName("撤回和保存顺序的校验次序：重放先于阶段，阶段先于学生状态和志愿状态")
    void checksTheStageBetweenRepetitionAndStatus() {
        long withdrawn = applicationService.save(user, roundId, topic(), null).getId();
        applicationService.withdraw(user, withdrawn);
        long admitted = testData.application(roundId, studentId, topic(), 1, "ADMITTED", null);
        jdbcTemplate.update("UPDATE batch_student SET match_status = 'MATCHED'");
        testData.stage(roundId, "PROCESSING_1");

        assertThat(applicationService.withdraw(user, withdrawn).getStatus()).isEqualTo(ApplicationStatus.WITHDRAWN);
        assertRejected(ErrorCode.STAGE_CLOSED, () -> applicationService.withdraw(user, admitted));
        assertRejected(ErrorCode.STAGE_CLOSED,
                () -> applicationService.updateOrder(user, roundId, List.of(admitted)));
    }

    @Test
    @DisplayName("只能操作本人的志愿：他人的 ACCESS_DENIED，不存在的 NOT_FOUND，教师账号 ACCESS_DENIED")
    void studentsChangeOnlyTheirOwnApplications() {
        long applicationId = applicationService.save(user, roundId, topic(), null).getId();
        long otherStudent = testData.student("S002", majorId);
        testData.participant(batchId, otherStudent);
        long otherUser = testData.studentUser(otherStudent);

        assertRejected(ErrorCode.ACCESS_DENIED, () -> applicationService.withdraw(otherUser, applicationId));
        assertRejected(ErrorCode.NOT_FOUND, () -> applicationService.withdraw(user, 0));
        assertRejected(ErrorCode.ACCESS_DENIED,
                () -> applicationService.updateOrder(otherUser, roundId, List.of(applicationId)));
        assertRejected(ErrorCode.NOT_FOUND, () -> applicationService.updateOrder(user, roundId, List.of(0L)));
        long outsider = testData.studentUser(testData.student("S003", majorId));
        assertRejected(ErrorCode.ACCESS_DENIED, () -> applicationService.updateOrder(outsider, roundId, List.of()));
        assertRejected(ErrorCode.ACCESS_DENIED,
                () -> applicationService.save(testData.admin("root-admin"), roundId, topic(), null));
    }

    @Test
    @DisplayName("同时违反多项规则：逐项排除后，按校验层次返回下一项的错误码，最后成功")
    void reportsTheFirstViolationInTheDocumentedOrder() {
        long otherMajor = testData.major("软件");
        long earlierRound = testData.dualSelectionRound(batchId, 2);
        long topicId = topic();
        testData.application(earlierRound, studentId, topicId, 1, "RETURNED", "TEACHER");
        testData.application(roundId, studentId, topicId, 1, "SUBMITTED", null);
        testData.application(roundId, studentId, topic(), 2, "SUBMITTED", null);
        for (String violation : List.of(
                "DELETE FROM batch_student",
                "UPDATE topic SET review_status = 'WITHDRAWN', occupied = capacity",
                "UPDATE topic_major_quota SET occupied = effective_quota",
                "UPDATE round_topic_limit SET active_count = application_limit",
                "UPDATE selection_batch SET status = 'CLOSED'",
                "UPDATE selection_round SET stage = 'PROCESSING_1', preference_limit = 1")) {
            jdbcTemplate.update(violation);
        }

        Map<String, ErrorCode> steps = new LinkedHashMap<>();
        steps.put("INSERT INTO batch_student (batch_id, student_id, major_id, match_status, joined_at) VALUES ("
                + batchId + ", " + studentId + ", " + otherMajor + ", 'EXCLUDED', NOW(3))", ErrorCode.ACCESS_DENIED);
        steps.put("UPDATE topic SET review_status = 'APPROVED'", ErrorCode.NOT_FOUND);
        steps.put("UPDATE selection_batch SET status = 'IN_PROGRESS'", ErrorCode.STAGE_CLOSED);
        steps.put("UPDATE selection_round SET stage = 'FILLING'", ErrorCode.STAGE_CLOSED);
        steps.put("UPDATE batch_student SET match_status = 'MATCHED'", ErrorCode.STUDENT_EXCLUDED_FROM_BATCH);
        steps.put("UPDATE batch_student SET match_status = 'UNMATCHED'", ErrorCode.STUDENT_ALREADY_ADMITTED);
        steps.put("UPDATE application SET status = 'WITHDRAWN' WHERE status = 'SUBMITTED' AND preference_rank = 1",
                ErrorCode.DUPLICATE_APPLICATION);
        steps.put("UPDATE batch_student SET major_id = " + majorId, ErrorCode.TOPIC_NOT_ELIGIBLE);
        steps.put("DELETE FROM application WHERE status = 'RETURNED'", ErrorCode.REAPPLY_NOT_ALLOWED);
        steps.put("UPDATE selection_round SET preference_limit = 2", ErrorCode.PREFERENCE_LIMIT_REACHED);
        steps.put("UPDATE round_topic_limit SET application_limit = application_limit + 1",
                ErrorCode.APPLICATION_LIMIT_REACHED);
        steps.put("UPDATE topic SET capacity = capacity + 1", ErrorCode.TOPIC_QUOTA_EXHAUSTED);
        steps.put("UPDATE topic_major_quota SET override_quota = effective_quota + 1",
                ErrorCode.MAJOR_QUOTA_EXHAUSTED);
        steps.forEach((remedy, code) -> {
            assertRejected(code, () -> applicationService.save(user, roundId, topicId, null));
            jdbcTemplate.update(remedy);
        });

        assertThat(applicationService.save(user, roundId, topicId, null).getStatus())
                .isEqualTo(ApplicationStatus.SUBMITTED);
    }

    private long topic() {
        return testData.topic(batchId, teacherId, 1, majorId);
    }

    /** The student's applications by rank, for example {@code 1 SUBMITTED} followed by the student's reason. */
    private List<String> applications() {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', preference_rank, status, apply_reason)
                FROM application WHERE student_id = ? ORDER BY preference_rank
                """, String.class, studentId);
    }

    private int activeCount(long topicId) {
        return jdbcTemplate.queryForObject("SELECT active_count FROM round_topic_limit WHERE topic_id = ?",
                Integer.class, topicId);
    }

    private static void assertRejected(ErrorCode code, ThrowingCallable request) {
        assertThatThrownBy(request).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getCode()).isEqualTo(code));
    }
}
