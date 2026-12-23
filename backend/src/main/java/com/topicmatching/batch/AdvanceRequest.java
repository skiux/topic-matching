package com.topicmatching.batch;

import org.jspecify.annotations.Nullable;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param currentStage       the stage that the administrator sees, so that a repeated click does not advance twice
 * @param confirmationReason why to go on in spite of the warnings; null as long as they have not been confirmed
 */
record AdvanceRequest(@NotNull @Valid StageRef currentStage,
        @Nullable @Size(max = 500) @Pattern(regexp = "(?s).*\\S.*", message = "须填写原因") String confirmationReason) {
}
