package com.topicmatching.batch;

import java.time.Instant;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * @param stage the stage that the administrator sees; only the present one can be extended
 * @param endAt later than its present end and than now
 */
record ExtendStageRequest(@NotNull @Valid StageRef stage, @NotNull Instant endAt,
        @NotBlank @Size(max = 500) String reason) {
}
