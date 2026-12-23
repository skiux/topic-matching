package com.topicmatching.admission;

import org.jspecify.annotations.Nullable;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * @param exclusionConfirmed whether to go on although the teacher has returned the student's application for the
 *                           topic, or the student has declined it; false by default
 */
record AssignRequest(@NotNull Long studentId, @NotNull Long topicId, @NotBlank @Size(max = 500) String reason,
        @Nullable Boolean exclusionConfirmed) {
}
