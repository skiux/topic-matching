package com.topicmatching.allocation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.topicmatching.common.error.ErrorCode;

/** AC-32 for the allocation round and its runs: every operation in every stage (state-machines.md, sections 8, 9). */
class AllocationTransitionTests extends AllocationScenario {

    private static final String LATEST_RUN = "SELECT MAX(id) FROM allocation_run";

    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource({
            "NOT_STARTED, freeze, ALLOCATION_NOT_READY", "NOT_STARTED, commit, ALLOCATION_NOT_READY",
            "PREF_FILLING, freeze, ALLOCATION_NOT_READY", "PREF_FILLING, commit, ALLOCATION_NOT_READY",
            "PREF_CLOSED, freeze, FROZEN", "PREF_CLOSED, commit, ALLOCATION_NOT_READY",
            "FROZEN, freeze, FROZEN", "FROZEN, commit, COMMITTED", "FROZEN, void, PREF_CLOSED",
            "VOIDED, freeze, FROZEN", "VOIDED, commit, ALLOCATION_NOT_READY", "VOIDED, void, PREF_CLOSED",
            "COMMITTED, freeze, ALLOCATION_ALREADY_EXECUTED", "COMMITTED, commit, ALLOCATION_ALREADY_EXECUTED",
            "COMMITTED, void, INVALID_STATE_TRANSITION",
            "SKIPPED, freeze, ALLOCATION_NOT_READY", "SKIPPED, commit, ALLOCATION_NOT_READY"})
    @DisplayName("AC-32 AS-3 至 AS-5、RUN-1 至 RUN-3 各阶段中的冻结、提交和作废：迁移到下一阶段，或返回对应的错误码")
    void movesAsListed(String situation, String operation, String expected) {
        switch (situation) {
            case "NOT_STARTED" -> jdbcTemplate.update(
                    "UPDATE selection_round SET stage = NULL, status = 'NOT_STARTED' WHERE id = ?", roundId);
            case "FROZEN" -> freeze();
            case "VOIDED" -> allocationService.voidPlan(freeze().getId(), "原因", admin);
            case "COMMITTED" -> {
                freeze();
                allocationService.commit(roundId, admin);
            }
            default -> testData.stage(roundId, situation);
        }

        if (Arrays.stream(ErrorCode.values()).anyMatch(code -> code.name().equals(expected))) {
            assertRejected(ErrorCode.valueOf(expected), () -> perform(operation));
        } else {
            perform(operation);
            assertThat(stage()).startsWith(expected + " ");
            reconciliation.verify();
        }
    }

    private void perform(String operation) {
        switch (operation) {
            case "freeze" -> freeze();
            case "commit" -> allocationService.commit(roundId, admin);
            default -> allocationService.voidPlan(jdbcTemplate.queryForObject(LATEST_RUN, Long.class), "原因", admin);
        }
    }
}
