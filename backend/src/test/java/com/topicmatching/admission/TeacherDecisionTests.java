package com.topicmatching.admission;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.topicmatching.application.Application;
import com.topicmatching.application.ApplicationStatus;
import com.topicmatching.common.error.ErrorCode;

/** When a teacher may admit or return, and what returning does (BR-16). */
class TeacherDecisionTests extends SelectionScenario {

    @Test
    @DisplayName("APP-5 退回：RETURNED（TEACHER），保存理由，释放选报名额，写入流水；重复退回返回当前数据；下一轮不能再报")
    void returnsAnApplication() {
        long topicId = topic();
        long applicationId = apply(topicId);
        testData.processingStage(applicationId);

        applicationService.returnToStudent(teacher, applicationId, "人数已满");

        assertThat(applications()).containsExactly("RETURNED TEACHER");
        assertThat(applicationService.get(applicationId).getReasonText()).isEqualTo("人数已满");
        assertThat(countersOf(topicId)).containsExactly(0, 0, 0, 0);
        assertThat(matchStatus()).isEqualTo("UNMATCHED");
        assertThat(testData.operationLogs()).last().isEqualTo("RETURN_APPLICATION APPLICATION " + applicationId
                + " by T001 {\"status\": \"SUBMITTED\"} -> {\"status\": \"RETURNED\"} TEACHER 人数已满");
        reconciliation.verify();

        Object returned = testData.businessRows();
        Application again = applicationService.returnToStudent(teacher, applicationId, "另一理由");
        assertThat(again.getReasonText()).isEqualTo("人数已满");
        assertThat(testData.businessRows()).isEqualTo(returned);

        testData.stage(roundId, "CLOSED");
        long nextRound = testData.dualSelectionRound(batchId, 2);
        testData.stage(nextRound, "FILLING");
        assertRejected(ErrorCode.REAPPLY_NOT_ALLOWED,
                () -> applicationService.save(student, nextRound, topicId, null));
    }

    @Test
    @DisplayName("AC-35 ① 录取或退回志愿序号不是本段的申请：NOT_CURRENT_PREFERENCE_STAGE，数据不变；到对应分段时可以处理")
    void decidesOnTheRankOfTheStageOnly() {
        apply(topic());
        long second = apply(topic());

        for (String stage : List.of("PROCESSING_1", "PROCESSING_3")) {
            testData.stage(roundId, stage);
            assertRejected(ErrorCode.NOT_CURRENT_PREFERENCE_STAGE, () -> admissionService.admit(teacher, second));
            assertRejected(ErrorCode.NOT_CURRENT_PREFERENCE_STAGE,
                    () -> applicationService.returnToStudent(teacher, second, null));
        }

        testData.stage(roundId, "PROCESSING_2");
        admissionService.admit(teacher, second);
        assertThat(applications()).containsExactly("CANCELLED STUDENT_ADMITTED", "ADMITTED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"FILLING", "CONFIRMING", "CLOSED"})
    @DisplayName("不在处理分段：录取和退回都返回 STAGE_CLOSED")
    void decidesInAProcessingStageOnly(String stage) {
        long applicationId = apply(topic());
        testData.stage(roundId, stage);

        assertStageClosed(applicationId);
    }

    @Test
    @DisplayName("AC-14 处理分段的时间窗已过、尚未推进：录取和退回都返回 STAGE_CLOSED")
    void decidesInTheTimeOfTheStageOnly() {
        long applicationId = apply(topic());
        testData.processingStage(applicationId);
        testData.endTime(roundId);

        assertStageClosed(applicationId);
    }

    @Test
    @DisplayName("校验次序：重放先于阶段，阶段先于志愿序号，志愿序号先于学生状态和志愿状态")
    void checksTheStageBetweenRepetitionAndStatus() {
        long first = apply(topic());
        long returned = apply(topic());
        long withdrawn = apply(topic());
        applicationService.withdraw(student, withdrawn);
        testData.processingStage(returned);
        applicationService.returnToStudent(teacher, returned, null);
        admit(first);

        testData.stage(roundId, "PROCESSING_2");
        assertRejected(ErrorCode.NOT_CURRENT_PREFERENCE_STAGE, () -> admissionService.admit(teacher, withdrawn));
        testData.stage(roundId, "CONFIRMING");
        assertRejected(ErrorCode.STAGE_CLOSED, () -> admissionService.admit(teacher, withdrawn));
        assertThat(admissionService.admit(teacher, first).getStatus()).isEqualTo(AdmissionStatus.PENDING);
        assertThat(applicationService.returnToStudent(teacher, returned, null).getStatus())
                .isEqualTo(ApplicationStatus.RETURNED);
    }

    @Test
    @DisplayName("AC-61 解除录取后名额在本段内可以再用：录取另一名学生；被解除的学生其余志愿不恢复")
    void usesAPlaceAgainInTheSameStage() {
        long topicId = topic();
        long other = testData.student("S002", majorId);
        testData.participant(batchId, other);
        long first = apply(topicId);
        apply(topic());
        long second = applicationService.save(testData.studentUser(other), roundId, topicId, null).getId();
        Admission admission = admit(first);
        assertRejected(ErrorCode.TOPIC_QUOTA_EXHAUSTED, () -> admissionService.admit(teacher, second));

        admissionService.revoke(admin, admission.getId(), "误操作");
        admissionService.admit(teacher, second);

        assertThat(applications())
                .containsExactly("CANCELLED ADMIN_REVOKED", "CANCELLED STUDENT_ADMITTED", "ADMITTED");
        assertThat(admissions()).containsExactly("REVOKED", "PENDING");
        assertThat(jdbcTemplate.queryForList("SELECT match_status FROM batch_student ORDER BY student_id",
                String.class)).containsExactly("UNMATCHED", "MATCHED");
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-22 只能处理本人题目上的申请；调剂志愿对教师不可见，同样返回 ACCESS_DENIED")
    void decidesOnTheOwnTopicsOnly() {
        long applicationId = apply(topic());
        testData.processingStage(applicationId);
        long otherTeacher = testData.teacherUser(testData.teacher("T002"));
        long allocationRound = testData.allocationRound(batchId, 9);
        long preference = testData.application(allocationRound, studentId, topic(), 1, "SUBMITTED", null);

        assertRejected(ErrorCode.ACCESS_DENIED,
                () -> applicationService.returnToStudent(otherTeacher, applicationId, null));
        assertRejected(ErrorCode.ACCESS_DENIED, () -> admissionService.admit(teacher, preference));
        assertRejected(ErrorCode.ACCESS_DENIED, () -> applicationService.returnToStudent(teacher, preference, null));
        assertRejected(ErrorCode.ACCESS_DENIED,
                () -> applicationService.returnToStudent(student, applicationId, null));
        assertRejected(ErrorCode.NOT_FOUND, () -> applicationService.returnToStudent(teacher, 0, null));
    }

    private void assertStageClosed(long applicationId) {
        for (ThrowingCallable decision : List.<ThrowingCallable>of(
                () -> admissionService.admit(teacher, applicationId),
                () -> applicationService.returnToStudent(teacher, applicationId, null))) {
            assertRejected(ErrorCode.STAGE_CLOSED, decision);
        }
    }
}
