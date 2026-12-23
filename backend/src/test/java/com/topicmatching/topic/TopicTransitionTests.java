package com.topicmatching.topic;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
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
            entry("RETURNED submit", "PENDING_REVIEW"), // TOP-5
            entry("APPROVED update", "PENDING_REVIEW"), // TOP-6
            entry("DRAFT withdraw", "WITHDRAWN"), // TOP-7
            entry("PENDING_REVIEW withdraw", "WITHDRAWN"),
            entry("RETURNED withdraw", "WITHDRAWN"),
            entry("APPROVED withdraw", "WITHDRAWN"),
            // The content changes, the state does not
            entry("DRAFT update", "DRAFT"),
            entry("PENDING_REVIEW update", "PENDING_REVIEW"),
            entry("RETURNED update", "RETURNED"),
            // Repeated requests
            entry("PENDING_REVIEW submit", UNCHANGED),
            entry("WITHDRAWN withdraw", UNCHANGED));

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @MethodSource("cases")
    @DisplayName("AC-32 题目的每个状态与每项操作（TOP-1、TOP-2、TOP-5、TOP-6、TOP-7）")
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
            default -> topicService.withdraw(teacher, topicId);
        }
    }

    static Stream<Arguments> cases() {
        return Arrays.stream(ReviewStatus.values()).flatMap(status -> Stream.of("update", "submit", "withdraw")
                .map(operation -> Arguments.of(status, operation,
                        TOPICS.getOrDefault(status + " " + operation, "INVALID_STATE_TRANSITION"))));
    }
}
