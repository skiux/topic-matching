package com.topicmatching.application;

import org.jspecify.annotations.Nullable;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

record SubmitRequest(@NotNull Long roundId, @NotNull Long topicId, @Nullable @Size(max = 500) String applyReason) {
}
