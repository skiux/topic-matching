package com.topicmatching.topic;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.topicmatching.common.error.ErrorCode;

/**
 * AC-32 for topics: every state with every operation, during the topic review. The map lists the transitions of
 * docs/design/state-machines.md and the exceptions; everything else must be refused with INVALID_STATE_TRANSITION.
 */
class TopicTransitionTests extends TopicScenario {

    private static final String UNCHANGED = "unchanged";

    private static final Map<String, String> TOPICS = Map.ofEntries(
            entry("DRAFT submit", "PENDING_REVIEW"), // TOP-2
            entry("PENDING_REVIEW approve", "APPROVED"), // TOP-3
            entry("PENDING_REVIEW return", "RETURNED"), // TOP-4
            entry("RETURNED submit", "PENDING_REVIEW"), // TOP-5
            entry("APPROVED update", "PENDING_REVIEW"), // TOP-6
            entry("DRAFT withdraw", "WITHDRAWN"), // TOP-7
            entry("PENDING_REVIEW withdraw", "WITHDRAWN"),
            entry("RETURNED withdraw", "WITHDRAWN"),
            entry("APPROVED withdraw", "WITHDRAWN"),
            entry("DRAFT withdrawAsAdmin", "WITHDRAWN"),
            entry("PENDING_REVIEW withdrawAsAdmin", "WITHDRAWN"),
            entry("RETURNED withdrawAsAdmin", "WITHDRAWN"),
            entry("APPROVED withdrawAsAdmin", "WITHDRAWN"),
            // The content changes, the state does not
            entry("DRAFT update", "DRAFT"),
            entry("PENDING_REVIEW update", "PENDING_REVIEW"),
            entry("RETURNED update", "RETURNED"),
            // Repeated requests; the teacher has withdrawn the topic, so for the administrator it is a conflict
            entry("PENDING_REVIEW submit", UNCHANGED),
            entry("APPROVED approve", UNCHANGED),
            entry("RETURNED return", UNCHANGED),
            entry("WITHDRAWN withdraw", UNCHANGED));

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @MethodSource("cases")
    @DisplayName("AC-32 题目的每个状态与每项操作（TOP-1 至 TOP-7）")
    void topicTransitions(ReviewStatus status, String operation, String expected) {
        long topicId = topicWith(status, 1);
        if (expected.equals("INVALID_STATE_TRANSITION")) {
            assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> run(operation, topicId));
            return;
        }
        Object before = testData.businessRows();
        int entries = testData.operationLogs().size();

        run(operation, topicId);

        if (expected.equals(UNCHANGED)) {
            assertThat(testData.businessRows()).isEqualTo(before);
        } else {
            assertThat(statusOf(topicId)).isEqualTo(expected);
            assertThat(testData.operationLogs()).hasSize(entries + (expected.equals(status.name()) ? 0 : 1));
        }
        reconciliation.verify();
    }

    private void run(String operation, long topicId) {
        switch (operation) {
            case "update" -> topicService.update(teacher, topicId, request("新名称", 1));
            case "submit" -> topicService.submit(teacher, topicId);
            case "approve" -> topicService.review(admin, topicId, ReviewDecision.APPROVE, null);
            case "return" -> topicService.review(admin, topicId, ReviewDecision.RETURN, "意见");
            case "withdraw" -> topicService.withdraw(teacher, topicId);
            default -> topicService.withdrawAsAdmin(admin, topicId);
        }
    }

    static Stream<Arguments> cases() {
        List<String> operations = List.of("update", "submit", "approve", "return", "withdraw", "withdrawAsAdmin");
        return Arrays.stream(ReviewStatus.values()).flatMap(status -> operations.stream()
                .map(operation -> Arguments.of(status, operation,
                        TOPICS.getOrDefault(status + " " + operation, "INVALID_STATE_TRANSITION"))));
    }
}
