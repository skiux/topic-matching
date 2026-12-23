package com.topicmatching.batch;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * The complete settings of the rounds.
 *
 * @param stages the time windows of all stages; null to let the server derive them from the present ones
 */
record UpdateRoundsRequest(
        @NotNull @Size(min = 1, max = 3) List<@NotNull @Valid RoundSettings> dualSelectionRounds,
        @NotNull @Valid RoundSettings allocationRound,
        @Nullable List<@NotNull @Valid StageWindow> stages) {
}
