package com.topicmatching.admission;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.quota.MajorOverride;
import com.topicmatching.quota.QuotaService;
import com.topicmatching.quota.TeacherCapacity;
import com.topicmatching.quota.TeacherQuotaService;

class AdmissionDecisionTests extends SelectionScenario {

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private TeacherQuotaService teacherQuotaService;

    @Test
    @DisplayName("AC-13 确认录取：录取 EFFECTIVE、申请 CONFIRMED，已占用不变，学生仍为 MATCHED；下一轮不能再报")
    void confirmsAnAdmission() {
        long topicId = topic();
        Admission admission = admit(apply(topicId));

        confirm(admission.getId());

        assertThat(admissions()).containsExactly("EFFECTIVE");
        assertThat(applications()).containsExactly("CONFIRMED");
        assertThat(matchStatus()).isEqualTo("MATCHED");
        assertThat(countersOf(topicId)).containsExactly(1, 1, 1, 1);
        assertThat(testData.operationLogs()).last().isEqualTo("CONFIRM_ADMISSION ADMISSION " + admission.getId()
                + " by S001 {\"status\": \"PENDING\", \"application\": \"ADMITTED\"}"
                + " -> {\"status\": \"EFFECTIVE\", \"application\": \"CONFIRMED\"}");
        reconciliation.verify();

        long otherTopic = topic();
        startNextRound();
        assertRejected(ErrorCode.STUDENT_ALREADY_ADMITTED,
                () -> applicationService.save(student, roundId, otherTopic, null));
    }

    @Test
    @DisplayName("AC-62 拒绝录取：录取和申请取消，释放三层名额，学生 UNMATCHED；该题以后不能再报，其他题可以")
    void declinesAnAdmission() {
        long topicId = topic();
        Admission admission = admit(apply(topicId));
        testData.stage(roundId, "CONFIRMING");

        admissionService.decline(student, admission.getId());

        assertThat(admissions()).containsExactly("CANCELLED");
        assertThat(applications()).containsExactly("CANCELLED STUDENT_DECLINED");
        assertThat(matchStatus()).isEqualTo("UNMATCHED");
        assertThat(countersOf(topicId)).containsExactly(0, 0, 0, 0);
        assertThat(testData.operationLogs()).last().isEqualTo("DECLINE_ADMISSION ADMISSION " + admission.getId()
                + " by S001 {\"status\": \"PENDING\", \"student\": \"MATCHED\", \"application\": \"ADMITTED\"} -> "
                + "{\"status\": \"CANCELLED\", \"student\": \"UNMATCHED\", \"application\": \"CANCELLED\"}"
                + " STUDENT_DECLINED");
        reconciliation.verify();

        long otherTopic = topic();
        startNextRound();
        assertRejected(ErrorCode.REAPPLY_NOT_ALLOWED,
                () -> applicationService.save(student, roundId, topicId, null));
        applicationService.save(student, roundId, otherTopic, null);
    }

    @Test
    @DisplayName("AC-70 ① 解除 PENDING 的录取：按录取行保存的专业释放名额，其余志愿不恢复，该题以后可以再报")
    void revokesAPendingAdmission() {
        long topicId = topic();
        apply(topic());
        Admission admission = admit(apply(topicId));
        long otherMajor = testData.major("软件");
        jdbcTemplate.update("UPDATE batch_student SET major_id = ?", otherMajor);

        admissionService.revoke(admin, admission.getId(), "误操作");

        assertThat(admissions()).containsExactly("REVOKED");
        assertThat(applications()).containsExactly("CANCELLED STUDENT_ADMITTED", "CANCELLED ADMIN_REVOKED");
        assertThat(matchStatus()).isEqualTo("UNMATCHED");
        assertThat(countersOf(topicId)).containsExactly(0, 0, 0, 0);
        assertThat(testData.operationLogs()).last().asString()
                .startsWith("REVOKE_ADMISSION ADMISSION " + admission.getId() + " by root-admin ")
                .endsWith(" ADMIN_REVOKED 误操作");
        reconciliation.verify();

        jdbcTemplate.update("UPDATE batch_student SET major_id = ?", majorId);
        startNextRound();
        applicationService.save(student, roundId, topicId, null);
    }

    @Test
    @DisplayName("AC-70 ② 调剂轮关闭后解除 EFFECTIVE 的录取：申请保持 CONFIRMED，其余志愿不恢复，学生为 MANUAL；可以再指派同一题")
    void revokesAnEffectiveAdmissionAfterTheAllocation() {
        long topicId = topic();
        apply(topic());
        Admission admission = confirm(admit(apply(topicId)).getId());
        leaveToTheAdministrator();

        admissionService.revoke(admin, admission.getId(), "学生换题");

        assertThat(admissions()).containsExactly("REVOKED");
        assertThat(applications()).containsExactly("CANCELLED STUDENT_ADMITTED", "CONFIRMED");
        assertThat(matchStatus()).isEqualTo("MANUAL");
        assertThat(countersOf(topicId)).containsExactly(0, 0, 0, 1);
        assertThat(testData.operationLogs()).last().isEqualTo("REVOKE_ADMISSION ADMISSION " + admission.getId()
                + " by root-admin {\"status\": \"EFFECTIVE\", \"student\": \"MATCHED\"}"
                + " -> {\"status\": \"REVOKED\", \"student\": \"MANUAL\"} ADMIN_REVOKED 学生换题");
        reconciliation.verify();

        admissionService.assign(admin, batchId, studentId, topicId, "恢复", false);
        assertThat(admissions()).containsExactly("REVOKED", "EFFECTIVE");
    }

    @Test
    @DisplayName("AC-74 ③ 解除后学生再确认：INVALID_STATE_TRANSITION；另一名管理员再解除同样被拒绝")
    void nobodyElseCanDecideAgain() {
        Admission admission = admit(apply(topic()));
        admissionService.revoke(admin, admission.getId(), "原因");
        testData.stage(roundId, "CONFIRMING");
        long otherAdmin = testData.admin("other-admin");

        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> admissionService.confirm(student, admission.getId()));
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> admissionService.revoke(otherAdmin, admission.getId(), "原因"));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"PROCESSING_1, STAGE_CLOSED", "PROCESSING_3, STAGE_CLOSED", "CLOSED, CONFIRM_EXPIRED"})
    @DisplayName("AC-62 确认阶段开始前确认或拒绝：STAGE_CLOSED；关闭后：CONFIRM_EXPIRED")
    void answersInTheConfirmationStageOnly(String stage, ErrorCode code) {
        long admissionId = admit(apply(topic())).getId();
        testData.stage(roundId, stage);

        assertRejected(code, () -> admissionService.confirm(student, admissionId));
        assertRejected(code, () -> admissionService.decline(student, admissionId));
    }

    @Test
    @DisplayName("AC-14 确认的时间窗已过、尚未推进：确认和拒绝都返回 CONFIRM_EXPIRED，已经作出的决定仍可以重复")
    void answersInTheTimeOfTheStageOnly() {
        long admissionId = admit(apply(topic())).getId();
        testData.stage(roundId, "CONFIRMING");
        testData.endTime(roundId);
        assertRejected(ErrorCode.CONFIRM_EXPIRED, () -> admissionService.confirm(student, admissionId));
        assertRejected(ErrorCode.CONFIRM_EXPIRED, () -> admissionService.decline(student, admissionId));

        jdbcTemplate.update("UPDATE round_stage SET end_at = NOW(3) + INTERVAL 1 HOUR");
        admissionService.confirm(student, admissionId);
        testData.endTime(roundId);
        assertThat(admissionService.confirm(student, admissionId).getStatus()).isEqualTo(AdmissionStatus.EFFECTIVE);
        assertRejected(ErrorCode.CONFIRM_EXPIRED, () -> admissionService.decline(student, admissionId));
    }

    @Test
    @DisplayName("AC-29 ① 结算时被取消（CONFIRM_TIMEOUT）的录取，关闭后再确认：CONFIRM_EXPIRED")
    void theSettlementIsFinal() {
        long admissionId = admit(apply(topic())).getId();
        testData.stage(roundId, "CLOSED");
        jdbcTemplate.update("UPDATE admission SET status = 'CANCELLED'");
        jdbcTemplate.update("UPDATE application SET status = 'CANCELLED', reason_code = 'CONFIRM_TIMEOUT'");

        assertRejected(ErrorCode.CONFIRM_EXPIRED, () -> admissionService.confirm(student, admissionId));
        assertRejected(ErrorCode.CONFIRM_EXPIRED, () -> admissionService.decline(student, admissionId));
    }

    @Test
    @DisplayName("只能确认和拒绝本人的录取：他人的 ACCESS_DENIED，不存在的 NOT_FOUND")
    void studentsDecideOnTheirOwnAdmissionsOnly() {
        long admissionId = admit(apply(topic())).getId();
        long otherStudent = testData.studentUser(testData.student("S002", majorId));

        assertRejected(ErrorCode.ACCESS_DENIED, () -> admissionService.confirm(otherStudent, admissionId));
        assertRejected(ErrorCode.ACCESS_DENIED, () -> admissionService.decline(otherStudent, admissionId));
        assertRejected(ErrorCode.ACCESS_DENIED, () -> admissionService.confirm(teacher, admissionId));
        assertRejected(ErrorCode.NOT_FOUND, () -> admissionService.confirm(student, 0));
        assertRejected(ErrorCode.NOT_FOUND, () -> admissionService.revoke(admin, 0, "原因"));
    }

    @Test
    @DisplayName("人工指派：MANUAL 的学生直接得到 EFFECTIVE 的录取，占用三层名额；学生不能确认或拒绝")
    void assignsAStudentByHand() {
        long topicId = topic();
        leaveToTheAdministrator();

        Admission admission = admissionService.assign(admin, batchId, studentId, topicId, "调剂未分到题目", false);

        assertThat(admissions()).containsExactly("EFFECTIVE");
        assertThat(admission.getSource()).isEqualTo(AdmissionSource.MANUAL);
        assertThat(matchStatus()).isEqualTo("MATCHED");
        assertThat(countersOf(topicId)).containsExactly(1, 1, 1, 0);
        assertThat(testData.operationLogs()).containsExactly("ASSIGN_MANUALLY ADMISSION " + admission.getId()
                + " by root-admin {\"student\": \"MANUAL\"} -> {\"status\": \"EFFECTIVE\", \"student\": \"MATCHED\"}"
                + " 调剂未分到题目");
        reconciliation.verify();

        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> admissionService.confirm(student, admission.getId()));
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION,
                () -> admissionService.decline(student, admission.getId()));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', textBlock = """
            UPDATE batch_student SET match_status = 'EXCLUDED'              | STUDENT_EXCLUDED_FROM_BATCH
            UPDATE batch_student SET match_status = 'MATCHED'               | STUDENT_ALREADY_ADMITTED
            UPDATE batch_student SET match_status = 'UNMATCHED'             | INVALID_STATE_TRANSITION
            UPDATE topic SET review_status = 'WITHDRAWN'                    | INVALID_STATE_TRANSITION
            DELETE FROM topic_major_quota                                   | TOPIC_NOT_ELIGIBLE
            UPDATE topic SET occupied = capacity                            | TOPIC_QUOTA_EXHAUSTED
            UPDATE topic_major_quota SET occupied = effective_quota         | MAJOR_QUOTA_EXHAUSTED
            UPDATE teacher_quota SET occupied = capacity                    | TEACHER_QUOTA_EXHAUSTED
            DELETE FROM batch_student                                       | NOT_FOUND
            """)
    @DisplayName("人工指派的条件不满足：返回对应的错误码，数据不变")
    void assignsOnlyWhereThereIsAPlace(String obstacle, ErrorCode code) {
        long topicId = topic();
        leaveToTheAdministrator();
        jdbcTemplate.update(obstacle);

        assertRejected(code, () -> admissionService.assign(admin, batchId, studentId, topicId, "原因", false));
    }

    @Test
    @DisplayName("AC-69 ②、ADM-4 只能在调剂轮关闭后指派：双选轮和调剂轮进行中返回 STAGE_CLOSED")
    void assignsAfterTheAllocationOnly() {
        long topicId = topic();
        for (String stage : List.of("FILLING", "PROCESSING_1", "CONFIRMING", "CLOSED")) {
            testData.stage(roundId, stage);
            assertRejected(ErrorCode.STAGE_CLOSED,
                    () -> admissionService.assign(admin, batchId, studentId, topicId, "原因", false));
        }
        long allocationRound = testData.allocationRound(batchId, 2);
        for (String stage : List.of("PREF_FILLING", "PREF_CLOSED")) {
            testData.stage(allocationRound, stage);
            assertRejected(ErrorCode.STAGE_CLOSED,
                    () -> admissionService.assign(admin, batchId, studentId, topicId, "原因", false));
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"RETURNED, TEACHER", "CANCELLED, STUDENT_DECLINED"})
    @DisplayName("AC-69 ⑤ 被教师退回或学生拒绝过的题目：确认后才能指派，流水记录已确认；名额已满时不要求确认")
    void warnsOfARuledOutTopic(String status, String reasonCode) {
        long topicId = topic();
        testData.application(roundId, studentId, topicId, 1, status, reasonCode);
        leaveToTheAdministrator();

        assertRejected(ErrorCode.CONFIRMATION_REQUIRED,
                () -> admissionService.assign(admin, batchId, studentId, topicId, "原因", false));
        jdbcTemplate.update("UPDATE topic SET occupied = capacity");
        assertRejected(ErrorCode.TOPIC_QUOTA_EXHAUSTED,
                () -> admissionService.assign(admin, batchId, studentId, topicId, "原因", false));
        jdbcTemplate.update("UPDATE topic SET occupied = 0");

        admissionService.assign(admin, batchId, studentId, topicId, "双方协商一致", true);
        assertThat(testData.operationLogs()).last().asString().endsWith(" 双方协商一致")
                .contains("\"exclusionConfirmed\": true");
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-77 预分配：第一轮前直接生效，来源 PRE_ASSIGNED；解除后可以再分配；该生不能在第一轮提交志愿")
    void assignsInAdvance() {
        testData.topicReview(batchId);
        long topicId = topic();

        Admission first = admissionService.assign(admin, batchId, studentId, topicId, "竞赛预选", false);

        assertThat(first.getSource()).isEqualTo(AdmissionSource.PRE_ASSIGNED);
        assertThat(first.getStatus()).isEqualTo(AdmissionStatus.EFFECTIVE);
        assertThat(countersOf(topicId)).containsExactly(1, 1, 1, 0);
        assertThat(matchStatus()).isEqualTo("MATCHED");
        assertThat(testData.operationLogs()).last().asString().startsWith("ASSIGN_MANUALLY ADMISSION " + first.getId()
                + " by root-admin {\"student\": \"UNMATCHED\"} -> ").endsWith(" 竞赛预选");
        assertRejected(ErrorCode.STUDENT_ALREADY_ADMITTED,
                () -> admissionService.assign(admin, batchId, studentId, topicId, "原因", false));

        admissionService.revoke(admin, first.getId(), "学生放弃");
        assertThat(matchStatus()).isEqualTo("UNMATCHED");
        admissionService.assign(admin, batchId, studentId, topicId, "竞赛预选", false);
        testData.stage(roundId, "FILLING");
        assertRejected(ErrorCode.STUDENT_ALREADY_ADMITTED,
                () -> applicationService.save(student, roundId, topicId, null));
        reconciliation.verify();
    }

    @Test
    @DisplayName("BR-02 批次已结束：所有写操作返回 STAGE_CLOSED，重复请求也是；资源不存在和参数不合法仍先返回")
    void aClosedBatchRefusesEveryWrite() {
        long topicId = topic();
        long applicationId = apply(topicId);
        long admissionId = admit(applicationId).getId();
        jdbcTemplate.update("UPDATE selection_batch SET status = 'CLOSED'");

        for (ThrowingCallable write : List.<ThrowingCallable>of(
                () -> applicationService.save(student, roundId, topicId, null),
                () -> applicationService.withdraw(student, applicationId),
                () -> applicationService.updateOrder(student, roundId, List.of(applicationId)),
                () -> admissionService.admit(teacher, applicationId),
                () -> admissionService.confirm(student, admissionId),
                () -> admissionService.decline(student, admissionId),
                () -> admissionService.revoke(admin, admissionId, "原因"),
                () -> admissionService.assign(admin, batchId, studentId, topicId, "原因", false),
                () -> updateTeacherQuota(teacherId, 6),
                () -> quotaService.updateTopicCapacity(topicId, 2, admin),
                () -> updateMajorQuota(topicId, 0))) {
            assertRejected(ErrorCode.STAGE_CLOSED, write);
        }

        assertRejected(ErrorCode.NOT_FOUND, () -> admissionService.assign(admin, batchId, studentId, 0, "原因", false));
        assertRejected(ErrorCode.NOT_FOUND, () -> admissionService.assign(admin, batchId, 0, topicId, "原因", false));
        assertRejected(ErrorCode.NOT_FOUND, () -> updateTeacherQuota(0, 6));
        assertRejected(ErrorCode.VALIDATION_FAILED, () -> updateMajorQuota(topicId, 9));
    }

    @Test
    @DisplayName("BR-01 同一教师和学生在两个批次中：一个批次的操作不影响另一个，也不能选另一批次的题目")
    void batchesDoNotAffectEachOther() {
        long otherBatch = testData.batch();
        testData.participant(otherBatch, studentId);
        testData.teacherQuota(otherBatch, teacherId, 1);
        long otherTopic = testData.topic(otherBatch, teacherId, 1, majorId);
        testData.stage(testData.allocationRound(otherBatch, 1), "COMMITTED");
        jdbcTemplate.update("UPDATE batch_student SET match_status = 'MANUAL' WHERE batch_id = ?", otherBatch);
        Object before = rowsOf(otherBatch);
        long topicId = topic();
        testData.stage(roundId, "FILLING");

        assertRejected(ErrorCode.NOT_FOUND, () -> applicationService.save(student, roundId, otherTopic, null));
        Admission admission = admit(apply(topicId));
        testData.stage(roundId, "CONFIRMING");
        updateTeacherQuota(teacherId, 6);
        admissionService.decline(student, admission.getId());

        assertThat(rowsOf(otherBatch)).isEqualTo(before);
        assertThat(jdbcTemplate.queryForObject("SELECT match_status FROM batch_student WHERE batch_id = ?",
                String.class, batchId)).isEqualTo("UNMATCHED");
        reconciliation.verify();
    }

    private void updateTeacherQuota(long teacher, int capacity) {
        teacherQuotaService.updateAll(batchId, List.of(new TeacherCapacity(teacher, capacity)), admin);
    }

    private void updateMajorQuota(long topicId, int override) {
        quotaService.updateOverrides(topicId, List.of(new MajorOverride(majorId, override)), "原因", admin);
    }

    private List<Map<String, Object>> rowsOf(long batch) {
        return Stream.of("batch_student", "teacher_quota", "topic", "admission", "operation_log")
                .flatMap(table -> jdbcTemplate.queryForList(
                        "SELECT * FROM " + table + " WHERE batch_id = ?", batch).stream()).toList();
    }

    private void startNextRound() {
        testData.stage(roundId, "CLOSED");
        roundId = testData.dualSelectionRound(batchId, 2);
        jdbcTemplate.update("""
                INSERT INTO round_topic_limit (round_id, topic_id, application_limit) SELECT ?, id, 6 FROM topic
                """, roundId);
        testData.stage(roundId, "FILLING");
    }
}
