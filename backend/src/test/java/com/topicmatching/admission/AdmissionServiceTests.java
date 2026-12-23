package com.topicmatching.admission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

import java.util.List;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;

import com.topicmatching.application.ApplicationService;
import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;
import com.topicmatching.support.DatabaseCleaner;
import com.topicmatching.support.ReconciliationInvariant;
import com.topicmatching.support.TestData;

/** A batch with 12, 6 and 2 participants of three majors, the proportions of AC-34 and AC-53. */
@SpringBootTest
class AdmissionServiceTests {

    @Autowired
    private AdmissionService admissionService;

    @Autowired
    private ApplicationService applicationService;

    @MockitoSpyBean
    private OperationLogService operationLogService;

    @Autowired
    private TestData testData;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private ReconciliationInvariant reconciliation;

    private long computing;
    private long software;
    private long network;
    private List<Long> computingStudents;
    private List<Long> softwareStudents;
    private List<Long> networkStudents;
    private long batchId;
    private long roundId;
    private long teacherId;
    private long teacher;

    @BeforeEach
    void createData() {
        databaseCleaner.clean();
        computing = testData.major("计算机");
        software = testData.major("软件");
        network = testData.major("网络");
        batchId = testData.batch();
        roundId = testData.dualSelectionRound(batchId, 1);
        computingStudents = testData.participants(batchId, computing, 12);
        softwareStudents = testData.participants(batchId, software, 6);
        networkStudents = testData.participants(batchId, network, 2);
        teacherId = testData.teacher("T001");
        testData.teacherQuota(batchId, teacherId, 10);
        teacher = testData.teacherUser(teacherId);
    }

    @Test
    @DisplayName("AC-12 教师录取：录取 PENDING、申请 ADMITTED、学生 MATCHED，三层已占用各加 1；其余志愿取消并释放选报计数")
    void admitsAStudent() {
        long student = computingStudents.get(0);
        long topicId = topic(2);
        long otherTopic = topic(1);
        long otherApplication = apply(student, otherTopic);
        long applicationId = apply(student, topicId);

        Admission admission = admit(applicationId);

        assertThat(applicationsOf(student))
                .containsExactly("CANCELLED STUDENT_ADMITTED", "ADMITTED");
        assertThat(admissionsOf(student)).containsExactly(
                "PENDING DUAL_SELECTION " + String.join(" ", List.of("" + topicId, "" + teacherId, "" + computing,
                        "" + applicationId, "" + roundId)));
        assertThat(matchStatus(student)).isEqualTo("MATCHED");
        assertThat(occupied(topicId, computing)).containsExactly(1, 1, 1);
        assertThat(activeCount(topicId)).isEqualTo(1);
        assertThat(activeCount(otherTopic)).isZero();
        assertThat(testData.operationLogs()).hasSize(4).endsWith(
                "CANCEL_APPLICATION APPLICATION " + otherApplication
                        + " by SYSTEM {\"status\": \"SUBMITTED\"} -> {\"status\": \"CANCELLED\"} STUDENT_ADMITTED",
                "ADMIT ADMISSION " + admission.getId()
                        + " by T001 {\"student\": \"UNMATCHED\", \"application\": \"SUBMITTED\"}"
                        + " -> {\"status\": \"PENDING\", \"student\": \"MATCHED\", \"application\": \"ADMITTED\"}");
        reconciliation.verify();

        testData.processingStage(otherApplication);
        assertRejected(ErrorCode.STUDENT_ALREADY_ADMITTED, () -> admissionService.admit(teacher, otherApplication));
    }

    @Test
    @DisplayName("AC-74 ① 同一教师重复录取：返回当前数据，状态和计数不变，不写流水")
    void repeatedAdmissionChangesNothing() {
        long applicationId = apply(computingStudents.get(0), topic(2));
        Admission first = admit(applicationId);
        Object before = testData.businessRows();

        Admission second = admissionService.admit(teacher, applicationId);

        assertThat(second).usingRecursiveComparison().isEqualTo(first);
        assertThat(testData.businessRows()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-07 题目和教师有余量而专业已满：MAJOR_QUOTA_EXHAUSTED，数据不变")
    void theMajorCanBeFull() {
        long topicId = topic(2);
        long first = apply(softwareStudents.get(0), topicId);
        long second = apply(softwareStudents.get(1), topicId);
        admit(first);

        assertRejected(ErrorCode.MAJOR_QUOTA_EXHAUSTED, () -> admissionService.admit(teacher, second));
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-08 夹具：教师已满而题目和专业有余量：TEACHER_QUOTA_EXHAUSTED，数据不变")
    void theTeacherCanBeFull() {
        long applicationId = apply(computingStudents.get(0), topic(2));
        testData.stage(roundId, "PROCESSING_1");
        jdbcTemplate.update("UPDATE teacher_quota SET occupied = capacity");

        assertRejected(ErrorCode.TEACHER_QUOTA_EXHAUSTED, () -> admissionService.admit(teacher, applicationId));
    }

    @Test
    @DisplayName("BR-09 多层都已满：按题目、专业、教师的顺序报告")
    void reportsTheFullLevelInTheDocumentedOrder() {
        long applicationId = apply(computingStudents.get(0), topic(2));
        testData.stage(roundId, "PROCESSING_1");
        jdbcTemplate.update("UPDATE teacher_quota SET occupied = capacity");
        jdbcTemplate.update("UPDATE topic_major_quota SET occupied = effective_quota");
        assertRejected(ErrorCode.MAJOR_QUOTA_EXHAUSTED, () -> admissionService.admit(teacher, applicationId));

        jdbcTemplate.update("UPDATE topic SET occupied = capacity");
        assertRejected(ErrorCode.TOPIC_QUOTA_EXHAUSTED, () -> admissionService.admit(teacher, applicationId));
    }

    @Test
    @DisplayName("BR-14 流水记录批次、轮次、学生和题目，可以据此查询")
    void theLogNamesTheStudentAndTheTopic() {
        long student = computingStudents.get(0);
        long topicId = topic(2);
        admit(apply(student, topicId));

        assertThat(jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', action, batch_id, round_id, student_id, topic_id) FROM operation_log ORDER BY id
                """, String.class)).containsExactly(
                        String.join(" ", "SUBMIT_APPLICATION", "" + batchId, "" + roundId, "" + student, "" + topicId),
                        String.join(" ", "ADMIT", "" + batchId, "" + roundId, "" + student, "" + topicId));
    }

    @Test
    @DisplayName("AC-34 ① 网络专业的学生可以被录取到容量为 1、2、3 的题目中的任一道")
    void aSmallMajorHasAPlaceInEveryTopic() {
        List<Long> topics = List.of(topic(1), topic(2), topic(3));
        List<Long> students = List.of(networkStudents.get(0), networkStudents.get(1), testData.student("N3", network));
        testData.participant(batchId, students.get(2));

        for (int index = 0; index < 3; index++) {
            admit(apply(students.get(index), topics.get(index)));
        }
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-53 ① 容量为 2 的题目录取 2 名计算机学生后，再录取软件学生：TOPIC_QUOTA_EXHAUSTED")
    void majorQuotasAreLimitsNotShares() {
        long topicId = topic(2);
        long first = apply(computingStudents.get(0), topicId);
        long second = apply(computingStudents.get(1), topicId);
        long third = apply(softwareStudents.get(0), topicId);
        admit(first);
        admit(second);

        assertRejected(ErrorCode.TOPIC_QUOTA_EXHAUSTED, () -> admissionService.admit(teacher, third));
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-11 写流水时抛出异常：全部回滚")
    void nothingRemainsOfAFailedAdmission() {
        long student = computingStudents.get(0);
        apply(student, topic(1));
        long applicationId = apply(student, topic(2));
        testData.processingStage(applicationId);
        Object before = testData.businessRows();
        doThrow(new IllegalStateException("log failed"))
                .when(AopTestUtils.<OperationLogService>getTargetObject(operationLogService)).save(argThat(log -> log.action() == OperationType.ADMIT));

        assertThatThrownBy(() -> admissionService.admit(teacher, applicationId)).hasMessage("log failed");

        assertThat(testData.businessRows()).isEqualTo(before);
    }

    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource({"EXCLUDED, SUBMITTED, STUDENT_EXCLUDED_FROM_BATCH", "MATCHED, SUBMITTED, STUDENT_ALREADY_ADMITTED",
            "ALLOCATING, SUBMITTED, INVALID_STATE_TRANSITION", "MANUAL, SUBMITTED, INVALID_STATE_TRANSITION",
            "EXCLUDED, WITHDRAWN, STUDENT_EXCLUDED_FROM_BATCH", "UNMATCHED, WITHDRAWN, INVALID_STATE_TRANSITION",
            "UNMATCHED, RETURNED, INVALID_STATE_TRANSITION", "UNMATCHED, CANCELLED, INVALID_STATE_TRANSITION"})
    @DisplayName("先校验学生状态，再校验志愿状态，都先于余量")
    void checksTheStudentBeforeTheApplication(String matchStatus, String applicationStatus, ErrorCode code) {
        long student = computingStudents.get(0);
        long topicId = topic(1);
        long applicationId = testData.application(roundId, student, topicId, 1, applicationStatus, null);
        testData.processingStage(applicationId);
        jdbcTemplate.update("UPDATE batch_student SET match_status = ? WHERE student_id = ?", matchStatus, student);
        jdbcTemplate.update("UPDATE topic SET occupied = capacity WHERE id = ?", topicId);

        assertRejected(code, () -> admissionService.admit(teacher, applicationId));
    }

    @Test
    @DisplayName("只能录取本人题目的申请：他人的 ACCESS_DENIED，不存在的 NOT_FOUND")
    void teachersAdmitToTheirOwnTopicsOnly() {
        long applicationId = apply(computingStudents.get(0), topic(2));
        long otherTeacher = testData.teacherUser(testData.teacher("T002"));

        assertRejected(ErrorCode.ACCESS_DENIED, () -> admissionService.admit(otherTeacher, applicationId));
        assertRejected(ErrorCode.ACCESS_DENIED,
                () -> admissionService.admit(testData.studentUser(computingStudents.get(0)), applicationId));
        assertRejected(ErrorCode.NOT_FOUND, () -> admissionService.admit(teacher, 0));
    }

    private long topic(int capacity) {
        return testData.topic(batchId, teacherId, capacity, computing, software, network);
    }

    private long apply(long studentId, long topicId) {
        testData.stage(roundId, "FILLING");
        return applicationService.save(testData.studentUser(studentId), roundId, topicId, null).getId();
    }

    private Admission admit(long applicationId) {
        testData.processingStage(applicationId);
        return admissionService.admit(teacher, applicationId);
    }

    /** Also checks that the rejected request has changed nothing. */
    private void assertRejected(ErrorCode code, ThrowingCallable request) {
        Object before = testData.businessRows();
        assertThatThrownBy(request).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getCode()).isEqualTo(code));
        assertThat(testData.businessRows()).isEqualTo(before);
    }

    private List<String> applicationsOf(long studentId) {
        return jdbcTemplate.queryForList(
                "SELECT CONCAT_WS(' ', status, reason_code) FROM application WHERE student_id = ? ORDER BY id",
                String.class, studentId);
    }

    private List<String> admissionsOf(long studentId) {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT_WS(' ', status, source, topic_id, teacher_id, major_id, application_id, round_id)
                FROM admission WHERE student_id = ? ORDER BY id
                """, String.class, studentId);
    }

    private String matchStatus(long studentId) {
        return jdbcTemplate.queryForObject("SELECT match_status FROM batch_student WHERE student_id = ?",
                String.class, studentId);
    }

    /** The occupied places of the teacher, the topic and the major in the topic. */
    private List<Integer> occupied(long topicId, long majorId) {
        return jdbcTemplate.queryForList("""
                SELECT occupied FROM teacher_quota WHERE teacher_id = (SELECT teacher_id FROM topic WHERE id = ?)
                UNION ALL SELECT occupied FROM topic WHERE id = ?
                UNION ALL SELECT occupied FROM topic_major_quota WHERE topic_id = ? AND major_id = ?
                """, Integer.class, topicId, topicId, topicId, majorId);
    }

    private int activeCount(long topicId) {
        return jdbcTemplate.queryForObject("SELECT active_count FROM round_topic_limit WHERE topic_id = ?",
                Integer.class, topicId);
    }
}
