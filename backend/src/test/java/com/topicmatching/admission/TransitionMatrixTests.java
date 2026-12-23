package com.topicmatching.admission;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.topicmatching.application.ApplicationStatus;
import com.topicmatching.common.error.ErrorCode;

/**
 * AC-32 for applications and admissions: every status with every operation that exists so far. The maps
 * list the transitions of docs/design/state-machines.md and the exceptions; everything else must be
 * refused with INVALID_STATE_TRANSITION. Each operation runs in a stage that allows it.
 */
class TransitionMatrixTests extends SelectionScenario {

    private static final String UNCHANGED = "unchanged";
    private static final Set<String> ERROR_CODES =
            Arrays.stream(ErrorCode.values()).map(ErrorCode::name).collect(Collectors.toSet());

    private static final Map<String, String> APPLICATIONS = Map.ofEntries(
            entry("SUBMITTED withdraw", "WITHDRAWN"), // APP-2
            entry("WITHDRAWN submit", "SUBMITTED"), // APP-3
            entry("SUBMITTED admit", "ADMITTED"), // APP-4
            entry("SUBMITTED return", "RETURNED TEACHER"), // APP-5
            // Repeated requests
            entry("WITHDRAWN withdraw", UNCHANGED),
            entry("ADMITTED admit", UNCHANGED),
            entry("SUBMITTED reorder", UNCHANGED),
            // More specific codes; with these statuses the student has an admission
            entry("SUBMITTED submit", "DUPLICATE_APPLICATION"),
            entry("ADMITTED submit", "STUDENT_ALREADY_ADMITTED"),
            entry("ADMITTED reorder", "STUDENT_ALREADY_ADMITTED"),
            entry("CONFIRMED submit", "STUDENT_ALREADY_ADMITTED"),
            entry("CONFIRMED reorder", "STUDENT_ALREADY_ADMITTED"),
            entry("CONFIRMED admit", "STUDENT_ALREADY_ADMITTED"));

    /** Status of the admission, status and reason of its application, status of the student. */
    private static final Map<String, String> ADMISSIONS = Map.ofEntries(
            entry("PENDING confirm", "EFFECTIVE CONFIRMED MATCHED"), // ADM-6, APP-12
            entry("PENDING decline", "CANCELLED CANCELLED STUDENT_DECLINED UNMATCHED"), // ADM-7, APP-13, MS-4
            entry("PENDING revoke", "REVOKED CANCELLED ADMIN_REVOKED UNMATCHED"), // ADM-8, APP-15, MS-4
            entry("EFFECTIVE revoke", "REVOKED CONFIRMED UNMATCHED"), // ADM-9, MS-4
            // Repeated requests
            entry("EFFECTIVE confirm", UNCHANGED),
            entry("CANCELLED decline", UNCHANGED),
            entry("REVOKED revoke", UNCHANGED));

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @MethodSource("applicationCases")
    @DisplayName("AC-32 志愿的每个状态与每项操作")
    void applicationTransitions(ApplicationStatus status, String operation, String expected) {
        long topicId = topic();
        long applicationId = applicationWith(status, topicId);
        testData.stage(roundId, List.of("admit", "return").contains(operation) ? "PROCESSING_1" : "FILLING");

        verify(expected, () -> applications().get(0), () -> {
            switch (operation) {
                case "submit" -> applicationService.save(student, roundId, topicId, null);
                case "withdraw" -> applicationService.withdraw(student, applicationId);
                case "reorder" -> applicationService.updateOrder(student, roundId, List.of(applicationId));
                case "return" -> applicationService.returnToStudent(teacher, applicationId, null);
                default -> admissionService.admit(teacher, applicationId);
            }
        });
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @MethodSource("admissionCases")
    @DisplayName("AC-32 录取关系的每个状态与每项操作")
    void admissionTransitions(AdmissionStatus status, String operation, String expected) {
        long admissionId = admissionWith(status);
        testData.stage(roundId, "CONFIRMING");

        verify(expected, () -> admissions().get(0) + " " + applications().get(0) + " " + matchStatus(), () -> {
            switch (operation) {
                case "confirm" -> admissionService.confirm(student, admissionId);
                case "decline" -> admissionService.decline(student, admissionId);
                default -> admissionService.revoke(admin, admissionId, "原因");
            }
        });
    }

    static Stream<Arguments> applicationCases() {
        return cases(ApplicationStatus.values(),
                List.of("submit", "withdraw", "reorder", "admit", "return"), APPLICATIONS);
    }

    static Stream<Arguments> admissionCases() {
        return cases(AdmissionStatus.values(), List.of("confirm", "decline", "revoke"), ADMISSIONS);
    }

    private static Stream<Arguments> cases(Object[] states, List<String> operations, Map<String, String> outcomes) {
        return Arrays.stream(states).flatMap(state -> operations.stream().map(operation -> Arguments.of(state,
                operation, outcomes.getOrDefault(state + " " + operation, "INVALID_STATE_TRANSITION"))));
    }

    private void verify(String expected, Supplier<String> state, Runnable operation) {
        if (ERROR_CODES.contains(expected)) {
            assertRejected(ErrorCode.valueOf(expected), operation::run);
            return;
        }
        Object before = testData.businessRows();
        int entries = testData.operationLogs().size();

        operation.run();

        if (expected.equals(UNCHANGED)) {
            assertThat(testData.businessRows()).isEqualTo(before);
        } else {
            assertThat(state.get()).isEqualTo(expected);
            assertThat(testData.operationLogs()).hasSize(entries + 1);
        }
        reconciliation.verify();
    }

    private long applicationWith(ApplicationStatus status, long topicId) {
        long applicationId = apply(topicId);
        switch (status) {
            case SUBMITTED -> { }
            case WITHDRAWN -> applicationService.withdraw(student, applicationId);
            case RETURNED -> {
                jdbcTemplate.update("UPDATE application SET status = 'RETURNED', reason_code = 'PHASE_TIMEOUT'");
                jdbcTemplate.update("UPDATE round_topic_limit SET active_count = 0");
            }
            case ADMITTED -> admit(applicationId);
            case CONFIRMED -> confirm(admit(applicationId).getId());
            case CANCELLED -> admissionService.revoke(admin, admit(applicationId).getId(), "原因");
        }
        return applicationId;
    }

    private long admissionWith(AdmissionStatus status) {
        long admissionId = admit(apply(topic())).getId();
        testData.stage(roundId, "CONFIRMING");
        switch (status) {
            case PENDING -> { }
            case EFFECTIVE -> admissionService.confirm(student, admissionId);
            case CANCELLED -> admissionService.decline(student, admissionId);
            case REVOKED -> admissionService.revoke(admin, admissionId, "原因");
        }
        return admissionId;
    }
}
