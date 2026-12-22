package com.topicmatching.batch;

import java.time.Instant;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** @param dualSelectionRoundCount null for the default */
record CreateBatchRequest(@NotBlank @Size(max = 100) String name,
        @Nullable @Min(1) @Max(3) Integer dualSelectionRoundCount, @NotNull Instant topicReviewStartAt) {
}
