package com.topicmatching.admission;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.person.ParticipantService;

/** The administrator takes a student out of the batch and lets the student take part again (MS-11 to MS-14). */
class ExclusionTests extends SelectionScenario {

    @Autowired
    private ParticipantService participantService;

    @Test
    @DisplayName("AC-71 ① 标记 EXCLUDED：SUBMITTED 的志愿全部取消并释放有效志愿数，由 SYSTEM 触发；已撤回的不变")
    void cancelsWhatHasBeenSubmitted() {
        long withdrawn = topic();
        long first = topic();
        long second = topic();
        applicationService.withdraw(student, apply(withdrawn));
        apply(first);
        long application = apply(second);
        int entries = testData.operationLogs().size();

        participantService.exclude(batchId, studentId, "休学", admin);

        assertThat(matchStatus()).isEqualTo("EXCLUDED");
        assertThat(applications()).containsExactly("WITHDRAWN", "CANCELLED STUDENT_EXCLUDED",
                "CANCELLED STUDENT_EXCLUDED");
        assertThat(countersOf(first)).containsExactly(0, 0, 0, 0);
        List<String> logs = testData.operationLogs();
        assertThat(logs.subList(entries, logs.size())).hasSize(3).contains("CANCEL_APPLICATION APPLICATION "
                + application + " by SYSTEM {\"status\": \"SUBMITTED\"} -> {\"status\": \"CANCELLED\"}"
                + " STUDENT_EXCLUDED")
                .last().isEqualTo("EXCLUDE_PARTICIPANT PARTICIPANT " + studentId + " by root-admin"
                        + " {\"status\": \"UNMATCHED\"} -> {\"status\": \"EXCLUDED\"} 休学");
        reconciliation.verify();
    }

    @Test
    @DisplayName("AC-71 ② EXCLUDED 的学生提交、重报、调整志愿，或为其录取：STUDENT_EXCLUDED_FROM_BATCH")
    void anExcludedStudentTakesNoPart() {
        long topicId = topic();
        long other = topic();
        applicationService.withdraw(student, apply(topicId));
        long application = apply(other);
        participantService.exclude(batchId, studentId, "休学", admin);

        assertRejected(ErrorCode.STUDENT_EXCLUDED_FROM_BATCH, () -> apply(topicId));
        assertRejected(ErrorCode.STUDENT_EXCLUDED_FROM_BATCH,
                () -> applicationService.updateOrder(student, roundId, List.of(application)));
        testData.processingStage(application);
        assertRejected(ErrorCode.STUDENT_EXCLUDED_FROM_BATCH, () -> admissionService.admit(teacher, application));
        testData.stage(roundId, "CLOSED");
        testData.stage(testData.allocationRound(batchId, 2), "COMMITTED");
        assertRejected(ErrorCode.STUDENT_EXCLUDED_FROM_BATCH,
                () -> admissionService.assign(admin, batchId, studentId, topicId, "原因", false));
    }

    @Test
    @DisplayName("AC-71 ④ 取消排除：调剂轮关闭前回到 UNMATCHED，被取消的志愿不恢复，同一轮不能再报这道题")
    void readmitsAStudent() {
        long topicId = topic();
        long other = topic();
        apply(topicId);
        participantService.exclude(batchId, studentId, "休学", admin);

        participantService.readmit(batchId, studentId, "复学", admin);

        assertThat(matchStatus()).isEqualTo("UNMATCHED");
        assertThat(testData.operationLogs()).last().isEqualTo("READMIT_PARTICIPANT PARTICIPANT " + studentId
                + " by root-admin {\"status\": \"EXCLUDED\"} -> {\"status\": \"UNMATCHED\"} 复学");
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> apply(topicId));
        apply(other);
        reconciliation.verify();
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource({"UNMATCHED, exclude, EXCLUDED", "MANUAL, exclude, EXCLUDED",
            "MATCHED, exclude, INVALID_STATE_TRANSITION", "ALLOCATING, exclude, INVALID_STATE_TRANSITION",
            "EXCLUDED, exclude, INVALID_STATE_TRANSITION", "EXCLUDED, readmit, MANUAL",
            "UNMATCHED, readmit, INVALID_STATE_TRANSITION", "MANUAL, readmit, INVALID_STATE_TRANSITION",
            "MATCHED, readmit, INVALID_STATE_TRANSITION", "ALLOCATING, readmit, INVALID_STATE_TRANSITION"})
    @DisplayName("AC-32、AC-71 ③④ 匹配状态的迁移：只能从 UNMATCHED、MANUAL 标记，只能从 EXCLUDED 取消；调剂轮关闭后为 MANUAL")
    void changesTheStatusAsListed(String status, String operation, String expected) {
        leaveToTheAdministrator();
        jdbcTemplate.update("UPDATE batch_student SET match_status = ?", status);

        if (expected.equals("INVALID_STATE_TRANSITION")) {
            assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> change(operation, admin));
            return;
        }
        change(operation, admin);
        assertThat(matchStatus()).isEqualTo(expected);
        Object changed = testData.businessRows();
        change(operation, admin);
        assertThat(testData.businessRows()).isEqualTo(changed);
        long otherAdmin = testData.admin("other-admin");
        assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> change(operation, otherAdmin));
    }

    private void change(String operation, long actorId) {
        if (operation.equals("exclude")) {
            participantService.exclude(batchId, studentId, "原因", actorId);
        } else {
            participantService.readmit(batchId, studentId, "原因", actorId);
        }
    }
}
